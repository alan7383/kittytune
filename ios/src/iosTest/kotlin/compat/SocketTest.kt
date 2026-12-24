import java.io.File
import java.io.RandomAccessFile
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.java_websocket.drafts.Draft_6455
import org.java_websocket.extensions.DefaultExtension
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.WebSocketServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SocketTest {
    /** The phone's own server against the system's WebSocket client, both ways, with a long message. */
    @Test
    fun servesWebSockets() = runBlocking {
        val port = ServerSocket(0).use { it.localPort }
        val ready = CompletableDeferred<Unit>(); val answer = CompletableDeferred<String>(); val gone = CompletableDeferred<Int>()
        val server = object : WebSocketServer(InetSocketAddress(port), 2, listOf(Draft_6455(listOf(DefaultExtension()), 1_000_000))) {
            override fun onOpen(conn: org.java_websocket.WebSocket, handshake: ClientHandshake) { assertEquals("/v1/connect", handshake.resourceDescriptor) }
            override fun onMessage(conn: org.java_websocket.WebSocket, message: String) = conn.send(message.reversed())
            override fun onClose(conn: org.java_websocket.WebSocket, code: Int, reason: String, remote: Boolean) { gone.complete(code) }
            override fun onError(conn: org.java_websocket.WebSocket?, ex: Exception) { ready.completeExceptionally(ex) }
            override fun onStart() { ready.complete(Unit) }
        }
        server.isReuseAddr = true; server.start()
        withTimeout(20_000) {
            ready.await()
            val text = "é1".repeat(40_000)
            val socket = OkHttpClient().newWebSocket(Request.Builder().url("ws://127.0.0.1:$port/v1/connect").build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(text) }
                override fun onMessage(webSocket: WebSocket, text: String) { answer.complete(text) }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { answer.completeExceptionally(t) }
            })
            assertEquals(text.reversed(), answer.await())
            socket.close(1000, "bye")
            // The system drops the connection without always sending the code: that the server notices is what counts.
            assertTrue(gone.await() in listOf(1000, 1005, 1006))
        }
        server.stop(0)
    }

    /** A paired phone that went to sleep reads nothing: whoever sends to it, often the screen, must not wait. */
    @Test
    fun neverWaitsForASilentDevice() = runBlocking {
        val port = ServerSocket(0).use { it.localPort }
        val ready = CompletableDeferred<Unit>(); val joined = CompletableDeferred<org.java_websocket.WebSocket>(); val gone = CompletableDeferred<Unit>()
        val server = object : WebSocketServer(InetSocketAddress(port), 2, listOf(Draft_6455(listOf(DefaultExtension()), 1_000_000))) {
            override fun onOpen(conn: org.java_websocket.WebSocket, handshake: ClientHandshake) { joined.complete(conn) }
            override fun onMessage(conn: org.java_websocket.WebSocket, message: String) = Unit
            override fun onClose(conn: org.java_websocket.WebSocket, code: Int, reason: String, remote: Boolean) { gone.complete(Unit) }
            override fun onError(conn: org.java_websocket.WebSocket?, ex: Exception) { ready.completeExceptionally(ex) }
            override fun onStart() { ready.complete(Unit) }
        }
        server.isReuseAddr = true; server.start()
        withTimeout(40_000) {
            ready.await()
            val silent = java.net.Socket(); silent.connect(InetSocketAddress("127.0.0.1", port), 5_000)
            silent.getOutputStream().write("GET /v1/connect HTTP/1.1\r\nUpgrade: websocket\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n".encodeToByteArray())
            val conn = joined.await(); val text = "x".repeat(4_000_000)
            val spent = kotlin.time.measureTime { repeat(4) { conn.send(text) }; conn.close(1000, "bye") }
            assertTrue(spent.inWholeMilliseconds < 2_000, "Sending took $spent")
            gone.await(); silent.close()
        }
        server.stop(0)
    }

    @Test
    fun exchangesDatagrams() {
        DatagramSocket(0).use { a -> DatagramSocket().use { b ->
            b.send(DatagramPacket("ping".encodeToByteArray(), 4, InetAddress.getByName("127.0.0.1"), a.localPort))
            val got = DatagramPacket(ByteArray(64), 64); a.soTimeout = 5_000; a.receive(got)
            assertEquals("ping" to b.localPort, String(got.data, got.offset, got.length) to got.port)
            a.soTimeout = 50; assertFailsWith<java.net.SocketTimeoutException> { a.receive(got) }
        } }
        assertTrue(NetworkInterface.getNetworkInterfaces().any { it.isLoopback && it.inetAddresses.any { ip -> ip.hostAddress == "127.0.0.1" } })
    }

    @Test
    fun seeksInFiles() {
        RandomAccessFile(File.createTempFile("raf", ".bin"), "rw").use { f ->
            f.write("hello world".encodeToByteArray()); f.seek(6)
            val word = ByteArray(5); f.readFully(word)
            assertEquals("world" to 11L, word.decodeToString() to f.filePointer)
            f.setLength(5); f.fd.sync(); assertEquals(5L, f.length())
        }
    }

    @Test
    fun returnsTheFirstDone() {
        val all = ExecutorCompletionService<Int>(Executors.newFixedThreadPool(2))
        all.submit(Callable { Thread.sleep(400); 1 }); all.submit(Callable { 2 })
        assertEquals(listOf(2, 1), listOf(all.take().get(), all.take().get()))
    }
}

class PictureTest {
    @Test
    fun keepsPixels() {
        val red = 0xFFE02020.toInt(); val blue = 0xFF2040D0.toInt()
        val bitmap = android.graphics.Bitmap.createBitmap(IntArray(64 * 64) { if (it % 64 < 48) red else blue }, 64, 64, android.graphics.Bitmap.Config.ARGB_8888)
        val file = java.io.ByteArrayOutputStream().also { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }.toByteArray()
        val again = android.graphics.BitmapFactory.decodeByteArray(file, 0, file.size)!!
        assertEquals(listOf(red, blue, 64), listOf(again.getPixel(0, 0), again.getPixel(63, 63), again.width))
        val palette = androidx.palette.graphics.Palette.from(again).generate()
        assertTrue(android.graphics.Color.red(palette.getDominantColor(0)) > 200)
        val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(red, it) }
        assertEquals(red, android.graphics.Color.HSVToColor(hsv))
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        assertEquals(null, android.graphics.BitmapFactory.decodeByteArray(file, 0, file.size, bounds)); assertEquals(64, bounds.outHeight)
    }
}

class HlsTest {
    @Test
    fun readsAProtectedPlaylist() {
        val text = "#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://abc\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n#EXTINF:9.98,\nseg0.m4s?x=1\n#EXTINF:4,\n/root/seg1.m4s\n"
        val list = androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser().parse(android.net.Uri.parse("https://a.b/c/list.m3u8?t=/1"), java.io.ByteArrayInputStream(text.encodeToByteArray())) as androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
        assertEquals(listOf("https://a.b/c/seg0.m4s?x=1", "https://a.b/root/seg1.m4s"), list.segments.map { it.url })
        assertEquals("https://a.b/c/init.mp4", list.segments[1].initializationUrl)
        assertEquals("skd://abc", list.segments[0].drmInitData?.keyUri)
        assertEquals(9_980_000L, list.segments[1].relativeStartTimeUs)
    }

    @Test
    fun keepsWholeFilesOnly() {
        val folder = java.io.File(platform.Foundation.NSTemporaryDirectory() + "cache-" + java.util.UUID.randomUUID())
        val source = java.io.File(folder.path + ".src").apply { writeBytes(ByteArray(1000) { it.toByte() }) }
        val base = androidx.media3.database.StandaloneDatabaseProvider(com.alananasss.kittytune.KittyTuneApp.instance)
        fun open() = androidx.media3.datasource.cache.SimpleCache(folder, androidx.media3.datasource.cache.NoOpCacheEvictor(), base)
        val cache = open()
        val factory = androidx.media3.datasource.cache.CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory { androidx.media3.datasource.FileDataSource() }
        val address = android.net.Uri.fromFile(source); val key = address.toString()
        fun read(limit: Int) = factory.createDataSource().run { open(androidx.media3.datasource.DataSpec(address)); val b = ByteArray(limit); var n = 0; while (n < limit) { val got = read(b, n, limit - n); if (got < 0) break; n += got }; close(); n }
        read(10); assertEquals(false, cache.isCached(key, 0, 1))
        assertEquals(1000, read(1000)); assertTrue(cache.isCached(key, 0, 1000)); cache.release()
        source.delete(); val again = open(); assertEquals(setOf(key), again.keys)
        again.removeResource(key); assertEquals(emptySet(), again.keys); folder.deleteRecursively()
    }
}
