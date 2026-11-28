package com.alananasss.kittytune.ui.player

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.PlayerDesign
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.domain.Format
import com.alananasss.kittytune.domain.Media
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.Transcoding
import com.alananasss.kittytune.domain.User
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class OfflineDownloadArtworkTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun catalogQueueDisplaysTheSavedCoverWhenTheServerIsGone() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = PlayerPreferences(context)
        val previousDesign = prefs.getPlayerDesign()
        val previousLocation = prefs.getDownloadLocation()
        val dao = AppDatabase.getDatabase(context).downloadDao()
        val trackId = System.currentTimeMillis()
        var player: PlayerViewModel? = null

        try {
            prefs.setPlayerDesign(PlayerDesign.MODERN)
            prefs.saveDownloadLocation(null)
            val track = downloadFixture(trackId) { fixture ->
                DownloadManager.downloadTrack(fixture)
                val saved = runBlocking {
                    withTimeout(20_000) {
                        var row = dao.getTrack(trackId)
                        while (row?.localAudioPath.isNullOrEmpty()) {
                            delay(50)
                            row = dao.getTrack(trackId)
                        }
                        requireNotNull(row)
                    }
                }
                assertTrue("The downloader saved the audio", File(saved.localAudioPath).length() > 0)
                assertTrue("The downloader saved the cover", File(saved.localArtworkPath).length() > 0)
            }
            // A catalog or history entry still carries the original URL. The server used only
            // for the download has closed, and the download never primed the player image cache.
            val catalogEntry = track.copy(media = null, playbackCount = 0)
            compose.runOnUiThread {
                player = ViewModelProvider(compose.activity)[PlayerViewModel::class.java]
                compose.activity.setContent { MaterialTheme { PlayerScreen(requireNotNull(player)) {} } }
            }
            val restoring = PlayerViewModel::class.java.getDeclaredField("isRestoringSession").apply { isAccessible = true }
            compose.waitUntil(20_000) { !restoring.getBoolean(player) }
            compose.runOnUiThread {
                requireNotNull(player).playPlaylist(listOf(catalogEntry), 0, autoPlay = true, respectShuffle = false)
            }
            compose.waitUntil(20_000) {
                compose.runOnUiThread {
                    val engine = MusicManager.player
                    engine.currentMediaItem?.mediaId == trackId.toString() &&
                        engine.playbackState == Player.STATE_READY && engine.isPlaying && engine.currentPosition >= 500
                }
            }

            val screenshot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            try {
                InstrumentationRegistry.getArguments().getString("offlineCoverScreenshot")?.let { filename ->
                    File(context.getExternalFilesDir(null), filename).outputStream().use {
                        screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                // Check the rendered player. A valid local URI by itself would miss a regression
                // in the cover pager, which uses the queue entry rather than the current track.
                var magenta = 0
                var turquoise = 0
                for (y in screenshot.height / 8 until screenshot.height * 3 / 5 step 10) {
                    for (x in screenshot.width / 6 until screenshot.width * 5 / 6 step 10) {
                        val pixel = screenshot.getPixel(x, y)
                        if (Color.red(pixel) > 185 && Color.green(pixel) < 75 && Color.blue(pixel) in 92..178) magenta++
                        if (Color.red(pixel) < 75 && Color.green(pixel) > 165 && Color.blue(pixel) in 125..212) turquoise++
                    }
                }
                assertTrue("Downloaded audio played offline, but the stored cover was absent (pink=$magenta, teal=$turquoise)",
                    magenta > 15 && turquoise > 15)
            } finally {
                screenshot.recycle()
            }
        } finally {
            compose.runOnUiThread {
                player?.resetPlaybackState()
                if (player != null) compose.activity.viewModelStore.clear()
            }
            runBlocking {
                dao.getTrack(trackId)?.let {
                    File(it.localAudioPath).delete()
                    File(it.localArtworkPath).delete()
                    dao.deleteTrack(trackId)
                }
            }
            prefs.setPlayerDesign(previousDesign)
            prefs.saveDownloadLocation(previousLocation)
        }
    }

    private fun downloadFixture(id: Long, download: (Track) -> Unit): Track {
        val artwork = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(artwork)
        canvas.drawColor(0xffe5268c.toInt())
        canvas.drawCircle(120f, 120f, 93f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xff22c8ac.toInt() })
        val image = ByteArrayOutputStream().apply { artwork.compress(Bitmap.CompressFormat.JPEG, 98, this) }.toByteArray()
        artwork.recycle()

        val audioSize = 8_000 * 2 * 60
        val audio = ByteBuffer.allocate(44 + audioSize).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + audioSize).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(audioSize).array()

        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            val base = "http://127.0.0.1:" + server.localPort
            val worker = thread(isDaemon = true, name = "offline-cover-fixture") {
                while (!server.isClosed) {
                    val socket = try {
                        server.accept()
                    } catch (e: SocketException) {
                        if (server.isClosed) break else throw e
                    }
                    socket.use {
                        val input = it.getInputStream().bufferedReader(Charsets.US_ASCII)
                        val request = input.readLine()?.substringBefore('?').orEmpty()
                        while (!input.readLine().isNullOrEmpty()) Unit
                        val (type, body) = when {
                            request.startsWith("GET /cover.jpg") -> "image/jpeg" to image
                            request.startsWith("GET /audio.mp3") -> "audio/wav" to audio
                            else -> "application/json" to """{"url":"$base/audio.mp3"}""".toByteArray()
                        }
                        it.getOutputStream().buffered().use { output ->
                            val headers = "HTTP/1.1 200 OK\r\nContent-Type: $type\r\n" +
                                "Content-Length: " + body.size + "\r\nConnection: close\r\n\r\n"
                            output.write(headers.toByteArray())
                            output.write(body)
                        }
                    }
                }
            }
            val track = Track(
                id = id,
                title = "Offline cover test",
                artworkUrl = "$base/cover.jpg",
                durationMs = 60_000,
                user = User(116, "KittyTune", null),
                media = Media(listOf(Transcoding("$base/stream", "mp3_128k", Format("progressive", "audio/mpeg")))),
                playbackCount = 1,
                policy = "ALLOW"
            )
            try {
                download(track)
            } finally {
                server.close()
                worker.join(1_000)
            }
            return track
        }
    }
}
