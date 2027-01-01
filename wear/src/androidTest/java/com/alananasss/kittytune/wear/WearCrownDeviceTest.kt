package com.alananasss.kittytune.wear

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.test.platform.app.InstrumentationRegistry
import androidx.wear.compose.material3.AppScaffold
import com.alananasss.kittytune.wear.presentation.PlaybackActions
import com.alananasss.kittytune.wear.presentation.PlaybackScreen
import com.alananasss.kittytune.wear.presentation.WearPlaybackUiState
import com.alananasss.kittytune.wear.presentation.theme.KittyTuneWearTheme
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Turns the real crown of the watch (or of its emulator), through the window that has the focus. */
class WearCrownDeviceTest {
    @get:Rule val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var state by mutableStateOf(
        WearPlaybackUiState(trackId = 1, title = "Night Drive", artist = "Test Artist", durationMs = 180_000, volume = 0.5f)
    )

    private fun turnCrown(notches: Int) {
        repeat(kotlin.math.abs(notches)) {
            val now = SystemClock.uptimeMillis()
            val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0 })
            val coords = arrayOf(MotionEvent.PointerCoords().apply {
                setAxisValue(MotionEvent.AXIS_SCROLL, if (notches > 0) -1f else 1f)
            })
            val event = MotionEvent.obtain(
                now, now, MotionEvent.ACTION_SCROLL, 1, properties, coords, 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_ROTARY_ENCODER, 0
            )
            instrumentation.uiAutomation.injectInputEvent(event, true)
            event.recycle()
        }
        compose.waitForIdle()
    }

    private fun show() = compose.setContent {
        KittyTuneWearTheme {
            AppScaffold {
                PlaybackScreen(state, PlaybackActions(
                    onVolumeChange = { state = state.copy(volume = it, volumeRevision = state.volumeRevision + 1) },
                    onSeek = { state = state.copy(positionMs = it) },
                    onSeekBy = { state = state.copy(positionMs = (state.positionMs + it).coerceIn(0, state.durationMs)) },
                    onShowOptions = { state = state.copy(isTargetPickerVisible = it) },
                ))
            }
        }
    }

    private fun back() {
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
    }

    private fun tap(id: Int) = compose.onNodeWithContentDescription(instrumentation.targetContext.getString(id)).performClick()

    @Test fun crownTurnsTheVolumeOnThePlayer() {
        show()
        compose.waitForIdle()
        turnCrown(2)
        assertTrue("volume is ${state.volume}", state.volume > 0.5f)
    }

    @Test fun crownTurnsTheVolumeOnTheVolumeScreen() {
        show()
        tap(R.string.options_title)
        compose.onNodeWithText(instrumentation.targetContext.getString(R.string.volume_title)).performClick()
        compose.waitForIdle()
        turnCrown(2)
        val louder = state.volume
        assertTrue("volume is $louder", louder > 0.5f)
        turnCrown(-1)
        assertTrue("volume is ${state.volume}", state.volume < louder)
    }

    @Test fun crownMovesTheSongOnTheSeekScreenAndTheVolumeAgainAfterIt() {
        show()
        compose.onNodeWithText("Night Drive").performClick()
        compose.waitForIdle()
        turnCrown(3)
        val position = state.positionMs
        assertTrue("position is $position", position >= 6_000)
        assertEquals("the volume must not move with the song", 0.5f, state.volume, 0f)
        turnCrown(-1)
        assertTrue("position is ${state.positionMs}", state.positionMs < position)
        back()
        turnCrown(2)
        assertTrue("volume is ${state.volume}", state.volume > 0.5f)
    }

    @Test fun aFingerTurnsTheDial() {
        show()
        compose.onNodeWithText("Night Drive").performClick()
        val dial = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        dial.performTouchInput {
            val radius = width / 2f * 0.88f
            fun at(degrees: Double) = center + Offset(
                (radius * cos(Math.toRadians(degrees))).toFloat(), (radius * sin(Math.toRadians(degrees))).toFloat()
            )
            down(at(180.0))
            for (degrees in 185..270 step 5) moveTo(at(degrees.toDouble()))
            up()
        }
        // The top of the dial is the middle of the song.
        compose.runOnIdle { assertEquals(90_000f, state.positionMs.toFloat(), 1_500f) }
    }
}
