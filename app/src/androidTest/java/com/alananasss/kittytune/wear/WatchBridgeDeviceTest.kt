package com.alananasss.kittytune.wear

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.LocalPlaylist
import com.alananasss.kittytune.data.local.LocalTrack
import com.alananasss.kittytune.data.local.PlaylistTrackCrossRef
import com.alananasss.kittytune.data.network.RetrofitClient
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

/**
 * The phone's half of a watch and phone run on two emulators, which cannot be paired without a Google account: answers
 * the watch's requests over a socket in place of the Data Layer. The other half is the watch's PhoneBridgeDeviceTest.
 *
 * Runs only when asked, for as long as asked: `-e bridgeSeconds 60`, with `adb forward tcp:8765 tcp:8765`.
 */
@RunWith(AndroidJUnit4::class)
class WatchBridgeDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext.applicationContext

    @Test fun answersTheWatch() {
        val seconds = InstrumentationRegistry.getArguments().getString("bridgeSeconds")?.toLongOrNull() ?: 0
        assumeTrue("Only with a watch at the other end", seconds > 0)
        runBlocking { fixture() }
        lateinit var service: WearableMessageReceiverService
        instrumentation.runOnMainSync {
            service = WearableMessageReceiverService()
            ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java)
                .apply { isAccessible = true }.invoke(service, context)
        }
        val until = System.currentTimeMillis() + seconds * 1000
        ServerSocket(PORT, 20, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 500
            Log.i(TAG, "READY")
            while (System.currentTimeMillis() < until) {
                val socket = try { server.accept() } catch (_: SocketTimeoutException) { continue }
                thread {
                    socket.use {
                        val input = DataInputStream(it.getInputStream())
                        val path = input.readUTF()
                        val data = ByteArray(input.readInt()).also(input::readFully)
                        if (path == "/stop") return@thread
                        val started = System.currentTimeMillis()
                        val reply = Tasks.await(service.onRequest("watch", path, data), 60, TimeUnit.SECONDS)
                        Log.i(TAG, "$path ${data.size} -> ${reply.size} bytes in ${System.currentTimeMillis() - started} ms")
                        check(reply.size < 100 * 1024) { "Too large for the Data Layer: $path" }
                        DataOutputStream(it.getOutputStream()).run { writeInt(reply.size); write(reply); flush() }
                    }
                }
            }
        }
    }

    /** A playlist with a song and a cover that exist only on the phone, then songs from SoundCloud. */
    private suspend fun fixture() {
        val dao = AppDatabase.getDatabase(context).downloadDao()
        val audio = File(context.filesDir, "bridge.wav").apply { writeBytes(tone(150)) }
        val cover = File(context.filesDir, "bridge.jpg")
        val bitmap = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawPaint(Paint().apply {
            shader = LinearGradient(0f, 0f, 600f, 600f, 0xFFFFB56B.toInt(), 0xFF7A2BD9.toInt(), Shader.TileMode.CLAMP)
        })
        cover.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        dao.insertTrack(LocalTrack(LOCAL_ID, "Only on the phone", "KittyTune", "", 150_000, audio.path, cover.path, source = "local"))
        val online = RetrofitClient.create(context).searchTracks("NCS release", limit = 30).collection
            .filter { (it.durationMs ?: 0L) > 60_000 }.take(12)
        for (track in online) dao.insertTrack(
            LocalTrack(track.id, track.title.orEmpty(), track.user?.username.orEmpty(), track.fullResArtwork, track.durationMs ?: 0L, "", "")
        )
        val ids = listOf(LOCAL_ID) + online.map { it.id }
        dao.insertPlaylist(LocalPlaylist(PLAYLIST_ID, "Watch bridge", "bacon", "", ids.size, isUserCreated = true, localCoverPath = cover.path))
        ids.forEachIndexed { index, id -> dao.insertPlaylistTrackRef(PlaylistTrackCrossRef(PLAYLIST_ID, id, 1_000L + index)) }
        Log.i(TAG, "fixture: ${ids.size} songs")
    }

    private fun tone(seconds: Int): ByteArray {
        val rate = 22_050
        val bytes = rate * seconds * 2
        val b = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray()).putInt(16)
        b.putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(bytes)
        for (i in 0 until rate * seconds) b.putShort((sin(2 * PI * 330 * i / rate) * 6_000).toInt().toShort())
        return b.array()
    }

    private companion object {
        const val TAG = "WatchBridge"
        const val PORT = 8765
        const val LOCAL_ID = -770_001L
        const val PLAYLIST_ID = -770_000L
    }
}
