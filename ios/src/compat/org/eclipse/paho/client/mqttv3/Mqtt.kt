package org.eclipse.paho.client.mqttv3

import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.Buffer
import okio.ByteString

class MqttException(message: String, cause: Throwable? = null) : Exception(message, cause)

class MqttMessage(val payload: ByteArray) {
    var qos = 1
    var isRetained = false
}

class MqttConnectOptions {
    var isAutomaticReconnect = false
    var isCleanSession = true
    var connectionTimeout = 30
    var keepAliveInterval = 60
    var maxInflight = 10
    internal var lastWill: Pair<String, MqttMessage>? = null
    fun setWill(topic: String, payload: ByteArray, qos: Int, retained: Boolean) { lastWill = topic to MqttMessage(payload).also { it.qos = qos; it.isRetained = retained } }
}

interface IMqttToken { fun waitForCompletion(timeout: Long) }
interface IMqttDeliveryToken : IMqttToken

interface MqttCallback {
    fun connectionLost(cause: Throwable?)
    fun messageArrived(topic: String, message: MqttMessage)
    fun deliveryComplete(token: IMqttDeliveryToken?)
}

/**
 * MQTT 3.1.1 over secure WebSockets, at the QoS the app uses (0 and 1). The brokers' raw TLS port is
 * refused at once, so callers fall to the WebSocket route they already list for each broker.
 */
class MqttAsyncClient(private val uri: String, private val clientId: String, persistence: Any?) {
    private class Token : IMqttDeliveryToken {
        val done = CompletableDeferred<Unit>()
        override fun waitForCompletion(timeout: Long) = runBlocking { withTimeoutOrNull(timeout) { done.await() } ?: throw MqttException("Timed out waiting for the broker") }
    }

    private val lock = SynchronizedObject()
    private val waiting = HashMap<Int, Token>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val connecting = Token()
    private val incoming = Buffer()
    private var nextId = 0
    @Volatile private var callback: MqttCallback? = null
    @Volatile private var socket: WebSocket? = null
    @Volatile private var live = false
    @Volatile private var over = false
    @Volatile private var heard = 0L

    val isConnected get() = live
    fun setCallback(value: MqttCallback) { callback = value }

    fun connect(options: MqttConnectOptions): IMqttToken {
        if (!uri.startsWith("wss://") && !uri.startsWith("ws://")) { connecting.done.completeExceptionally(MqttException("Only WebSocket routes on iOS")); return connecting }
        val request = Request.Builder().url(uri).header("Sec-WebSocket-Protocol", "mqtt").build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val body = Buffer().text("MQTT").writeByte(4)
                val will = options.lastWill
                body.writeByte((if (options.isCleanSession) 2 else 0) or (if (will != null) 4 or (will.second.qos shl 3) or (if (will.second.isRetained) 32 else 0) else 0))
                body.writeShort(options.keepAliveInterval).text(clientId)
                will?.let { (topic, message) -> body.text(topic).writeShort(message.payload.size).write(message.payload) }
                packet(0x10, body)
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) { try { receive(bytes, options.keepAliveInterval) } catch (e: Throwable) { fail(e) } }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = fail(MqttException("Closed: $code $reason"))
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = fail(t)
        })
        return connecting
    }

    private fun Buffer.text(s: String) = apply { val b = s.encodeToByteArray(); writeShort(b.size); write(b) }

    private fun packet(head: Int, body: Buffer): Boolean {
        val out = Buffer().writeByte(head)
        var left = body.size
        do { val b = (left % 128).toInt(); left /= 128; out.writeByte(if (left > 0) b or 128 else b) } while (left > 0)
        out.write(body, body.size)
        return socket?.send(out.readByteString()) == true
    }

    /** One WebSocket message may hold several packets, or part of one. */
    private fun receive(bytes: ByteString, keepAlive: Int) {
        heard = System.currentTimeMillis()
        incoming.write(bytes)
        while (true) {
            var size = 0L; var shift = 0; var at = 1L
            while (true) {
                if (incoming.size <= at) return
                val b = incoming[at++].toInt()
                size = size or ((b and 127).toLong() shl shift); shift += 7
                if (b and 128 == 0) break
                if (shift > 21) throw MqttException("Malformed length")
            }
            if (incoming.size < at + size) return
            val head = incoming[0].toInt() and 0xff
            incoming.skip(at)
            handle(head, Buffer().also { it.write(incoming, size) }, keepAlive)
        }
    }

    private fun handle(head: Int, body: Buffer, keepAlive: Int) {
        when (head shr 4) {
            2 -> {
                body.readByte(); val code = body.readByte().toInt()
                if (code != 0) return fail(MqttException("Refused by the broker: $code"))
                live = true; connecting.done.complete(Unit)
                if (keepAlive > 0) scope.launch {
                    while (live) {
                        delay(keepAlive * 500L)
                        if (System.currentTimeMillis() - heard > keepAlive * 1500L) { fail(MqttException("The broker went silent")); break }
                        packet(0xC0, Buffer())
                    }
                }
            }
            3 -> {
                val topic = body.readUtf8((body.readShort().toInt() and 0xffff).toLong())
                val qos = head shr 1 and 3
                val id = if (qos > 0) body.readShort().toInt() else 0
                val message = MqttMessage(body.readByteArray()).also { it.qos = qos; it.isRetained = head and 1 == 1 }
                callback?.messageArrived(topic, message)
                if (qos == 1) packet(0x40, Buffer().writeShort(id))
            }
            4, 9, 11 -> {
                val token = synchronized(lock) { waiting.remove(body.readShort().toInt() and 0xffff) } ?: return
                if (head shr 4 == 9 && body.readByteArray().any { it == 0x80.toByte() }) token.done.completeExceptionally(MqttException("Subscription refused"))
                else { token.done.complete(Unit); if (head shr 4 == 4) callback?.deliveryComplete(token) }
            }
        }
    }

    private fun send(head: Int, write: Buffer.(Int) -> Unit): Token {
        if (!live) throw MqttException("Not connected")
        val token = Token()
        val id = synchronized(lock) { do { nextId = nextId % 65535 + 1 } while (nextId in waiting); waiting[nextId] = token; nextId }
        if (!packet(head, Buffer().apply { write(id) })) { synchronized(lock) { waiting.remove(id) }; throw MqttException("Not connected") }
        return token
    }

    fun subscribe(topics: Array<String>, qos: IntArray): IMqttToken = send(0x82) { id -> writeShort(id); topics.forEachIndexed { i, t -> text(t).writeByte(qos[i]) } }
    fun unsubscribe(topics: Array<String>): IMqttToken = send(0xA2) { id -> writeShort(id); topics.forEach { text(it) } }
    fun publish(topic: String, message: MqttMessage): IMqttDeliveryToken {
        val flags = if (message.isRetained) 1 else 0
        if (message.qos > 0) return send(0x32 or flags) { id -> text(topic).writeShort(id).write(message.payload) }
        if (!live || !packet(0x30 or flags, Buffer().text(topic).write(message.payload))) throw MqttException("Not connected")
        return Token().also { it.done.complete(Unit) }
    }

    /** The goodbye tells the broker to drop the will. */
    fun disconnect(): IMqttToken { val token = Token(); if (live) packet(0xE0, Buffer()); end(null); token.done.complete(Unit); return token }
    fun disconnectForcibly(quiesce: Long, timeout: Long) = end(null)
    fun close() = end(null)

    private fun fail(cause: Throwable) { if (end(cause)) callback?.connectionLost(cause) }

    /** True when it was connected and nobody had ended it yet. */
    private fun end(cause: Throwable?): Boolean {
        val lost = synchronized(lock) { if (over) return false; over = true; live.also { live = false } }
        val error = cause ?: MqttException("Closed")
        connecting.done.completeExceptionally(error)
        synchronized(lock) { waiting.values.toList().also { waiting.clear() } }.forEach { it.done.completeExceptionally(error) }
        if (cause == null) socket?.close(1000, null) else socket?.cancel()
        scope.cancel()
        return lost
    }

    private companion object { val client by lazy { OkHttpClient() } }
}
