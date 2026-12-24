package org.java_websocket

import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Buffer
import platform.darwin.dispatch_async
import platform.darwin.dispatch_queue_create

/** One accepted connection, RFC 6455 from the server's side. As in the Java library, whoever sends or closes never waits for the network: the screen does both. */
class WebSocket internal constructor(internal val socket: Socket, private val limit: Int) {
    private val lock = SynchronizedObject()
    private val writer = dispatch_queue_create("kittytune.websocket", null)
    init { socket.sendTimeout(10_000) }
    @Volatile private var closing = false
    internal var code = 1006
    internal var reason = ""
    val remoteSocketAddress: InetSocketAddress? = socket.remoteSocketAddress
    val isOpen get() = !closing && !socket.isClosed

    fun send(text: String) { if (!isOpen) throw IllegalStateException("The connection is closed"); frame(1, text.encodeToByteArray()) }
    internal fun ping() = frame(9, ByteArray(0))

    fun close(code: Int, reason: String = "") {
        synchronized(lock) { if (closing) return; closing = true }
        this.code = code; this.reason = reason
        frame(8, Buffer().writeShort(code).writeUtf8(reason).readByteArray())
        end()
    }
    /** Lets go of the connection once what was to be said is said. */
    internal fun end() = dispatch_async(writer) { socket.close() }

    private fun frame(kind: Int, body: ByteArray) {
        val out = Buffer().writeByte(0x80 or kind)
        when { body.size < 126 -> out.writeByte(body.size); body.size < 65536 -> out.writeByte(126).writeShort(body.size); else -> out.writeByte(127).writeLong(body.size.toLong()) }
        val bytes = out.write(body).readByteArray()
        dispatch_async(writer) { if (!socket.isClosed) runCatching { socket.getOutputStream().write(bytes) }.onFailure { socket.close() } }
    }

    /** The next text message, or null when the other side is gone. */
    internal fun receive(): String? {
        val input = socket.getInputStream(); val whole = Buffer()
        fun bytes(n: Int) = ByteArray(n).also { b -> var at = 0; while (at < n) { val got = input.read(b, at, n - at); if (got < 0) return@also closeQuietly(); at += got } }
        while (true) {
            val head = bytes(2); if (socket.isClosed) return null
            val kind = head[0].toInt() and 15; val short = head[1].toInt() and 127
            val size = when (short) { 126 -> Buffer().write(bytes(2)).readShort().toLong() and 0xffff; 127 -> Buffer().write(bytes(8)).readLong(); else -> short.toLong() }
            // A client must mask what it sends.
            if (head[1].toInt() and 128 == 0) { close(1002, "Unmasked"); return null }
            if (size < 0 || size + whole.size > limit) { close(1009, "Too big"); return null }
            val mask = bytes(4); val body = bytes(size.toInt()); if (socket.isClosed) return null
            for (i in body.indices) body[i] = (body[i].toInt() xor mask[i % 4].toInt()).toByte()
            when (kind) {
                0, 1, 2 -> { whole.write(body); if (head[0].toInt() and 128 != 0) return whole.readUtf8() }
                8 -> { if (body.size >= 2) { code = Buffer().write(body).readShort().toInt() and 0xffff; reason = body.decodeToString(2) } else code = 1005; val c = code; val r = reason; close(1000); code = c; reason = r; return null }
                9 -> frame(10, body)
            }
        }
    }
    private fun closeQuietly() { closing = true; socket.close() }
}
