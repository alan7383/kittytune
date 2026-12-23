package androidx.media3.exoplayer

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import androidx.media3.exoplayer.source.all
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/** Hands a downloaded stream to the system's player, which only takes HLS from an address. On this device only. */
internal object Relay {
    private val lock = Any()
    private var server: ServerSocket? = null
    private val sources = LinkedHashMap<String, Pair<DataSource.Factory, MutableList<String>>>()

    fun open(playlist: String, factory: DataSource.Factory): Pair<String, String> = synchronized(lock) {
        val id = java.util.UUID.randomUUID().toString()
        sources[id] = factory to mutableListOf(playlist)
        // The system closes sockets of an app that slept, so each stream checks the door.
        val port = server?.takeIf { !it.isClosed && answers(it.localPort) }?.localPort ?: start()
        id to "http://127.0.0.1:$port/$id/0.m3u8"
    }
    fun close(id: String) { synchronized(lock) { sources.remove(id) } }

    private fun answers(port: Int) = runCatching { Socket().use { it.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 200) } }.isSuccess
    private fun start(): Int {
        server?.let { runCatching { it.close() } }
        val made = ServerSocket(); made.bind(InetSocketAddress(InetAddress.getLoopbackAddress(), 0)); server = made
        Thread({ while (!made.isClosed) { val client = try { made.accept() } catch (_: Exception) { break }; Thread({ runCatching { client.use(::serve) } }, "relay").start() } }, "relay").start()
        return made.localPort
    }
    private fun serve(client: Socket) {
        val input = client.getInputStream(); val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) { val c = input.read(); if (c < 0 || head.length > 16384) return; head.append(c.toChar()) }
        val out = client.getOutputStream(); val path = head.lines().first().split(' ').getOrElse(1) { "" }.trim('/').split('/')
        val source = synchronized(lock) { sources[path[0]] }; val url = path.getOrNull(1)?.substringBefore('.')?.toIntOrNull()?.let { i -> source?.let { synchronized(lock) { it.second.getOrNull(i) } } }
        fun answer(status: String, type: String, body: ByteArray, extra: String = "") { out.write("HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nAccept-Ranges: bytes\r\n${extra}Connection: close\r\n\r\n".encodeToByteArray()); out.write(body) }
        if (source == null || url == null) return answer("404 Not Found", "text/plain", ByteArray(0))
        val bytes = try { source.first.all(Uri.parse(url)) } catch (_: Exception) { return answer("502 Bad Gateway", "text/plain", ByteArray(0)) }
        if (path[1].endsWith("m3u8")) {
            fun link(address: String): String = synchronized(lock) { source.second.let { list -> list += HlsPlaylistParser.resolve(url, address); "${list.size - 1}.mp4" } }
            val text = bytes.decodeToString().lines().joinToString("\n") { line -> when {
                line.isBlank() || line.startsWith("#EXT-X-KEY") -> line
                line.startsWith("#") -> Regex("URI=\"([^\"]+)\"").replace(line) { "URI=\"${link(it.groupValues[1])}\"" }
                else -> link(line.trim())
            } }
            return answer("200 OK", "application/vnd.apple.mpegurl", text.encodeToByteArray())
        }
        val range = Regex("(?i)\r\nRange: *bytes=(\\d+)-(\\d*)").find(head) ?: return answer("200 OK", "video/mp4", bytes)
        val from = range.groupValues[1].toInt(); val to = (range.groupValues[2].toIntOrNull() ?: Int.MAX_VALUE).coerceAtMost(bytes.size - 1)
        if (from > to) return answer("416 Range Not Satisfiable", "text/plain", ByteArray(0))
        answer("206 Partial Content", "video/mp4", bytes.copyOfRange(from, to + 1), "Content-Range: bytes $from-$to/${bytes.size}\r\n")
    }
}
