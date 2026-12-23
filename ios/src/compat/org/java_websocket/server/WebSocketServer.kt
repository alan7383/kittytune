package org.java_websocket.server

import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.Volatile
import okio.ByteString.Companion.encodeUtf8
import org.java_websocket.WebSocket
import org.java_websocket.drafts.Draft_6455
import org.java_websocket.handshake.ClientHandshake

/** A thread per connection: at most a handful of paired devices ever join. */
abstract class WebSocketServer(private val address: InetSocketAddress, workers: Int, private val drafts: List<Draft_6455>) {
    @Volatile private var server: ServerSocket? = null
    private val open = CopyOnWriteArrayList<WebSocket>()
    val connections: Collection<WebSocket> get() = open
    var isReuseAddr = false
    var connectionLostTimeout = 60

    abstract fun onOpen(conn: WebSocket, handshake: ClientHandshake)
    abstract fun onMessage(conn: WebSocket, message: String)
    abstract fun onClose(conn: WebSocket, code: Int, reason: String, remote: Boolean)
    abstract fun onError(conn: WebSocket?, ex: Exception)
    abstract fun onStart()

    fun start() = Thread({
        try {
            val listener = ServerSocket().also { server = it }
            listener.reuseAddress = isReuseAddr
            listener.bind(address)
            onStart()
            while (true) { val client = listener.accept(); Thread({ serve(client) }).start() }
        } catch (e: Exception) { if (server?.isClosed != true) onError(null, e) }
    }).start()

    private fun serve(client: Socket) {
        try {
            client.soTimeout = 10_000
            val input = client.getInputStream(); val text = StringBuilder()
            while (!text.endsWith("\r\n\r\n")) { val b = input.read(); if (b < 0 || text.length > 16_384) return client.close(); text.append(b.toChar()) }
            val lines = text.lines(); val request = lines[0].split(' ')
            val headers = lines.drop(1).filter { ':' in it }.associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
            val key = headers["sec-websocket-key"]
            if (request.size < 2 || request[0] != "GET" || key == null || !headers["upgrade"].equals("websocket", true)) {
                client.getOutputStream().write("HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n".encodeToByteArray()); return client.close()
            }
            val accept = (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encodeUtf8().sha1().base64()
            client.getOutputStream().write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n".encodeToByteArray())
            talk(WebSocket(client, drafts.first().maxFrame), ClientHandshake(request[1]))
        } catch (e: Exception) { client.close() }
    }

    private fun talk(conn: WebSocket, handshake: ClientHandshake) {
        open.add(conn)
        try {
            conn.socket.soTimeout = 0
            // A write to a peer that vanished fails after a while, which ends the read below.
            Thread({ while (conn.isOpen) { Thread.sleep(connectionLostTimeout * 1000L); if (conn.isOpen && runCatching { conn.ping() }.isFailure) conn.socket.close() } }).start()
            onOpen(conn, handshake)
            while (true) onMessage(conn, conn.receive() ?: break)
        } catch (e: SocketTimeoutException) { onError(conn, e)
        } catch (e: Exception) { if (conn.isOpen) onError(conn, e) }
        conn.socket.close(); open.remove(conn)
        onClose(conn, conn.code, conn.reason, true)
    }

    fun stop(timeout: Int) { server?.close(); open.toList().forEach { it.close(1001, "") } }
}
