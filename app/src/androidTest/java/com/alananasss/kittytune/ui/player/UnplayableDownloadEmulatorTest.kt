package com.alananasss.kittytune.ui.player

import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.data.DownloadHealth
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.LocalTrack
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The queue goes on past a song that cannot be played, and keeps the ones whose download is deleted. */
@RunWith(AndroidJUnit4::class)
class UnplayableDownloadEmulatorTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var vm: PlayerViewModel

    private fun <T> main(action: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(action) }
        return result!!.getOrThrow()
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < deadline) {
            if (main(condition)) return
            Thread.sleep(50)
        }
        fail("never: $what (" + main {
            "index ${vm.currentQueueIndex}, playing ${MusicManager.player.isPlaying}, wanted ${vm.playWhenReady}, " +
                "state ${MusicManager.player.playbackState}, error ${MusicManager.player.playerError}, " +
                "item ${MusicManager.player.currentMediaItem?.mediaId}, queue ${vm.queueState.map { it.id }}"
        } + ")")
    }

    private fun playing(index: Int, id: Long) = vm.currentQueueIndex == index && vm.currentTrack?.id == id &&
        MusicManager.player.currentMediaItem?.mediaId == id.toString() && MusicManager.player.isPlaying

    private val good = -880_001L
    private val damagedFile = -880_002L
    private val download = 880_003L
    private val damagedDownload = 880_004L
    private val last = -880_005L

    private fun track(id: Long) = Track(id, "Track $id", null, 60_000, User(-88, "Test", null),
        source = if (id < 0) "local" else "youtube")

    private fun file(id: Long) = File(context.filesDir, "unplayable-$id.wav")

    private fun withLibrary(test: () -> Unit) {
        val dataSize = 8_000 * 2 * 60
        val wav = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(dataSize).array()
        val ids = listOf(good, damagedFile, download, damagedDownload, last)
        val dao = AppDatabase.getDatabase(context).downloadDao()
        val prefs = PlayerPreferences(context)
        val crossfade = prefs.getCrossfadeEnabled()
        try {
            prefs.setCrossfadeEnabled(false)
            runBlocking {
                ids.forEach { id ->
                    file(id).writeBytes(if (id == damagedFile || id == damagedDownload) ByteArray(40_000) { 9 } else wav)
                    dao.insertTrack(LocalTrack(id, "Track $id", "Test", "", 60_000, file(id).absolutePath, "", source = track(id).source!!))
                }
            }
            main {
                compose.activity.setContent { MaterialTheme { } }
                // The one the app itself uses: a second one would answer every player event as well.
                vm = (context.applicationContext as KittyTuneApp).playerViewModel
            }
            val restoring = PlayerViewModel::class.java.getDeclaredField("isRestoringSession").apply { isAccessible = true }
            await("session restored") { !restoring.getBoolean(vm) }
            main {
                if (vm.shuffleEnabled) vm.toggleShuffle()
                while (vm.repeatMode != RepeatMode.NONE) vm.toggleRepeatMode()
            }
            test()
        } finally {
            prefs.setCrossfadeEnabled(crossfade)
            if (::vm.isInitialized) main { vm.resetPlaybackState() }
            runBlocking { ids.forEach { dao.deleteTrack(it) } }
            ids.forEach { file(it).delete() }
        }
    }

    private fun play(vararg ids: Long) = main {
        vm.playPlaylist(ids.map(::track), 0, autoPlay = true, respectShuffle = false)
    }

    @Test fun aSongThatCannotPlayIsSkipped() = withLibrary {
        play(damagedFile, good, last)
        await("the damaged file is skipped") { playing(1, good) }
        assertTrue(main { vm.playWhenReady })
    }

    @Test fun aDamagedDownloadBehindTheSongPlayingDoesNotStopTheQueue() = withLibrary {
        play(good, damagedDownload, last)
        await("the first song plays") { playing(0, good) }
        await("the damaged download waits behind it") { MusicManager.player.mediaItemCount == 2 }
        main { MusicManager.player.seekTo(56_000) }
        await("the queue goes past the damaged download") { playing(2, last) }
        assertTrue("it is not tried again", DownloadHealth.isBroken(damagedDownload))
        assertFalse("the song before it is not blamed", DownloadHealth.isBroken(good))
    }

    @Test fun deletingADownloadKeepsTheQueue() = withLibrary {
        val ids = longArrayOf(download, good, download, last)
        play(*ids)
        await("the download plays") { playing(0, download) }
        DownloadManager.deleteTrack(download)
        await("the row is gone") { runBlocking { DownloadManager.getLocalTrack(download) } == null }
        Thread.sleep(1_000)
        assertEquals(ids.toList(), main { vm.queueState.map { it.id } })
        assertTrue("it goes on playing", main { playing(0, download) })
        assertFalse(file(download).exists())
        main { MusicManager.player.seekTo(58_000) }
        await("then the next song plays, not the same one again") { playing(1, good) }
    }

    @Test fun aSongThatNoLongerExistsLeavesTheQueueEverywhere() = withLibrary {
        play(download, good, download, last)
        await("it plays") { playing(0, download) }
        main { MusicManager.notifyTrackDeleted(download) }
        await("both copies leave and the next one plays") {
            vm.queueState.map { it.id } == listOf(good, last) && playing(0, good)
        }
    }
}
