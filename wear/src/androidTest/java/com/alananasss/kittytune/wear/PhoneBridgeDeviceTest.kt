package com.alananasss.kittytune.wear

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.alananasss.kittytune.wear.data.PhoneLink
import com.alananasss.kittytune.wear.data.WearPlaybackController
import com.alananasss.kittytune.wear.playback.WatchPlaybackService
import com.alananasss.kittytune.wear.presentation.MainActivity
import com.alananasss.kittytune.wear.presentation.PlaybackViewModel
import com.alananasss.kittytune.wear.presentation.WearPlaybackUiState
import com.alananasss.kittytune.wear.presentation.volume.VolumeSanitizer
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

/**
 * The whole app against a real phone app on another emulator: see the phone's WatchBridgeDeviceTest.
 *
 * Runs only when asked: `-e bridge true`, with `adb reverse tcp:8765 tcp:8765` on the watch.
 */
class PhoneBridgeDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = KittyTuneWearApp.of(instrumentation.targetContext)
    private lateinit var viewModel: PlaybackViewModel

    private object Bridge : PhoneLink {
        var isUp = true
        override suspend fun phone(): String? = if (isUp) "bridge" else null
        override suspend fun request(path: String, payload: ByteArray, timeoutMs: Long): ByteArray = runInterruptible(Dispatchers.IO) {
            check(isUp) { "The phone is away" }
            Socket().use {
                it.connect(InetSocketAddress("127.0.0.1", 8765), 3_000)
                it.soTimeout = timeoutMs.toInt()
                DataOutputStream(it.getOutputStream()).run { writeUTF(path); writeInt(payload.size); write(payload); flush() }
                val input = DataInputStream(it.getInputStream())
                ByteArray(input.readInt()).also(input::readFully)
            }
        }
    }

    @Before fun setUp() {
        assumeTrue("Only with a phone at the other end", InstrumentationRegistry.getArguments().getString("bridge") == "true")
        app.getSharedPreferences("target", 0).edit().clear().commit()
        app.linkOverride = Bridge
        Bridge.isUp = true
        WatchPlaybackService.needsHeadphones = false
        compose.mainClock.autoAdvance = false // the turning cookie never lets the clock go idle
    }

    @After fun tearDown() {
        app.linkOverride = null
        WatchPlaybackService.needsHeadphones = true
    }

    private val state: WearPlaybackUiState get() = viewModel.uiState.value

    private fun await(what: String, seconds: Int = 20, condition: () -> Boolean) {
        val until = System.currentTimeMillis() + seconds * 1000
        while (System.currentTimeMillis() < until) {
            compose.mainClock.advanceTimeBy(64)
            if (condition()) return
            Thread.sleep(30)
        }
        shot("failed")
        fail("Timeout: $what; $state")
    }

    private fun settle(ms: Long = 900) {
        val until = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < until) { compose.mainClock.advanceTimeBy(32); Thread.sleep(16) }
    }

    private fun tap(matcher: SemanticsMatcher) {
        await("${matcher.description} on screen") { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(matcher).onFirst().performClick()
        settle()
    }

    private fun reveal(matcher: SemanticsMatcher) {
        repeat(12) {
            // The list prepares rows before it places them, and those at the very edge are too small to touch.
            val found = compose.onAllNodes(matcher).fetchSemanticsNodes().firstOrNull()
            if (found != null && found.layoutInfo.isPlaced && found.boundsInRoot.center.y < 360) return
            compose.onAllNodes(isRoot()).onLast().performTouchInput { swipeUp(centerY, centerY - height * 0.3f) }
            settle(500)
        }
        shot("failed")
        fail("${matcher.description} not in the list")
    }

    private fun string(id: Int) = app.getString(id)
    private fun described(id: Int) = hasContentDescription(string(id))

    private fun shot(name: String) {
        if (InstrumentationRegistry.getArguments().getString("wearScreenshots") != "true") return
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        File(app.getExternalFilesDir(null), "bridge-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun step(text: String) = Log.i("WatchBridge", text)

    @Test fun libraryThenPhoneThenWatch() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { viewModel = ViewModelProvider(it)[PlaybackViewModel::class.java] }
            await("connected") { state.isConnected }
            settle()

            step("library")
            tap(described(R.string.library_title))
            await("the playlists") { compose.onAllNodes(hasText("Liked", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            reveal(hasText("Watch bridge"))
            settle(1_500)
            shot("library")
            tap(hasText("Watch bridge"))
            reveal(hasText("Only on the phone"))
            shot("playlist-tracks")

            step("plays on the phone")
            tap(hasText("Only on the phone"))
            await("the song on the phone") { state.isPhone && state.isPlaying && state.title == "Only on the phone" }
            settle(1_500)
            shot("phone-playing")

            step("scrubs on the phone")
            tap(hasText("Only on the phone"))
            tap(described(R.string.action_forward_10))
            tap(described(R.string.action_forward_10))
            await("the phone to have moved") { state.positionMs in 19_000..60_000 }
            shot("phone-seek")
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            settle()

            step("moves to the watch")
            tap(described(R.string.options_title))
            reveal(hasText(string(R.string.target_watch)))
            shot("devices")
            tap(hasText(string(R.string.target_watch)))
            val before = state.currentPositionMs()
            await("the song on the watch", 30) { state.isWatch && state.isPlaying && state.title == "Only on the phone" }
            assertTrue("carried on from $before, is at ${state.currentPositionMs()}", state.currentPositionMs() > 19_000)
            settle(1_500)
            shot("watch-playing")
            assertPlayingOn("the phone's own file")

            step("a song from the internet")
            tap(described(R.string.action_next))
            await("the next song on the watch", 40) { state.isWatch && state.isPlaying && state.title != "Only on the phone" }
            assertPlayingOn("a streamed song")
            settle(1_500)
            shot("watch-stream")
            viewModel.onSeek(45_000)
            await("the watch to have moved") { state.isPlaying && state.currentPositionMs() in 45_000..60_000 }
            assertPlayingOn("a streamed song after a jump")

            step("a playlist straight on the watch")
            tap(described(R.string.library_title))
            reveal(hasText("Watch bridge"))
            tap(hasText("Watch bridge"))
            shot("playlist")
            tap(described(R.string.action_play))
            await("the playlist on the watch", 30) { state.isWatch && state.isPlaying && state.title == "Only on the phone" }

            step("volume")
            for (percent in listOf(30, 35, 40, 45, 40, 5, 0, 5, 25)) {
                viewModel.onSetVolume(percent / 100f)
                settle(600)
                assertEquals("the watch's own volume", percent, VolumeSanitizer.toPercentage(state.volume))
            }

            step("the phone goes away")
            Bridge.isUp = false
            settle(17_000)
            assertTrue("$state", state.isWatch && state.isPlaying)

            step("back to the phone")
            Bridge.isUp = true
            settle(16_000)
            viewModel.onSelectTarget(state.availableTargets.first { it.isPhone })
            await("the phone again") { state.isPhone && state.title == "Only on the phone" && !state.isPlaying }
            await("the choice to be remembered") { !app.getSharedPreferences("target", 0).getBoolean("watch", true) }
        }
    }

    private fun assertPlayingOn(what: String) {
        val from = state.currentPositionMs()
        settle(2_500)
        assertTrue("$what does not advance: $from -> $state", state.isPlaying && state.currentPositionMs() - from > 1_500)
    }
}
