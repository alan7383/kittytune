package com.alananasss.kittytune

import android.view.animation.Interpolator
import com.alananasss.kittytune.ui.navigation.AyuBackPhase
import com.alananasss.kittytune.ui.navigation.AyuBackState
import com.alananasss.kittytune.ui.navigation.AyuPredictiveBackGeometry
import com.alananasss.kittytune.ui.navigation.AyuScreenRole
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Guards the scrim against the bytecode of `org.telegram.ui.ActionBar.ActionBarLayout.drawChild`
 * (AyuGram 13.5.0). It is always painted just before the foreground screen, over the whole layout:
 *
 *  - gesture, commit, cancel (`newBackTransitions()`): `getScrimAlpha(dark)` alone. It stays put
 *    while the finger moves and only fades with the commit (`1 - t`) or the cancel (`p / from`).
 *  - open and close springs (`springRouteBackgroundDrawable != null`): `getScrimAlpha(dark)` times
 *    `clamp((width - (int) innerTranslationX) / width, 0f, 0.8f)`.
 *
 * A linear gesture curve is injected because the JVM tests stub Android's interpolators.
 */
class AyuBackFrameScrimTest {

    private val linearGesture = Interpolator { input -> input }

    private fun state(): AyuBackState = AyuBackState(
        2.75f,
        AyuPredictiveBackGeometry(2.75f, gesture = linearGesture)
    )

    private fun gesturing(progress: Float): AyuBackState = state().apply {
        updateSize(1080, 2340, 84f)
        onGestureStart(
            touchX = 100f,
            touchY = 1000f,
            progress = progress,
            closingEntryId = "c",
            enteringEntryId = "e"
        )
    }

    private fun AyuBackState.scrim(role: AyuScreenRole, isDark: Boolean = true) =
        frame(role, isDark).scrimAlpha

    @Test
    fun gestureScrimStaysConstantUnderTheForegroundScreen() {
        for (progress in floatArrayOf(0.01f, 0.3f, 0.6f, 1f)) {
            val state = gesturing(progress)
            // (int)(0.8 * 255) = 204, (int)(0.2 * 255) = 51.
            assertEquals("dark@p=$progress", 204f / 255f, state.scrim(AyuScreenRole.Closing), 1e-6f)
            assertEquals("light@p=$progress", 51f / 255f, state.scrim(AyuScreenRole.Closing, false), 1e-6f)
            assertEquals("only the foreground paints it", 0f, state.scrim(AyuScreenRole.Entering), 0f)
        }
    }

    @Test
    fun theRevealedScreenPaintsTheScrimUntilTheCommitEnds() {
        val state = gesturing(1f)
        assertEquals(204f / 255f, state.scrimAbove("e", true), 1e-6f)
        assertEquals("never twice", 0f, state.scrimBelow("c", true) + state.scrimAbove("c", true), 0f)
        state.onPop(closingEntryId = "c", enteringEntryId = "e")
        state.setProgressInternal(0.5f)
        // The dismissed screen faded out long ago and may be disposed: the scrim must not go with it.
        assertEquals(102f / 255f, state.scrimAbove("e", true), 1e-6f)
        state.onFinished()
        assertEquals(0f, state.scrimAbove("e", true), 0f)
    }

    @Test
    fun gestureScrimIsZeroAtZeroProgress() {
        // `predictiveBackHasProgress` is false at exactly 0, so no branch draws a scrim.
        assertEquals(0f, gesturing(0f).scrim(AyuScreenRole.Closing), 0f)
    }

    @Test
    fun commitScrimFadesWithTheMultiplierAlone() {
        val state = gesturing(1f)
        state.onPop(closingEntryId = "c", enteringEntryId = "e")
        assertEquals(AyuBackPhase.Commit, state.phase)
        for ((t, expected8Bit) in mapOf(0f to 204f, 0.5f to 102f, 1f to 0f)) {
            state.setProgressInternal(t)
            assertEquals("commit@$t", expected8Bit / 255f, state.scrim(AyuScreenRole.Closing), 1e-6f)
        }
    }

    @Test
    fun cancelScrimFollowsProgressOverCancelFrom() {
        val state = gesturing(0.6f)
        state.onCancel()
        assertEquals(AyuBackPhase.Cancel, state.phase)
        state.setProgressInternal(0.3f)
        assertEquals(102f / 255f, state.scrim(AyuScreenRole.Closing), 1e-6f)
    }

    @Test
    fun cancelWithNothingLeftToUndoEndsAtOnce() {
        val state = gesturing(0f)
        state.onCancel()
        assertEquals(AyuBackPhase.Idle, state.phase)
    }

    @Test
    fun closeSpringScrimFadesAsTheScreenLeaves() {
        val state = state().apply {
            updateSize(1080, 2340, 84f)
            onPop(closingEntryId = "c", enteringEntryId = "e")
        }
        val cases = mapOf(
            0f to (163f to 40f),   // clamp(1, 0, 0.8) -> 204 * 0.8, 51 * 0.8
            250f to (153f to 38f), // 0.75
            500f to (102f to 25f),
            1000f to (0f to 0f)
        )
        for ((progress, expected) in cases) {
            state.setProgressInternal(progress)
            assertEquals("dark@$progress", expected.first / 255f, state.scrim(AyuScreenRole.Closing), 1e-6f)
            assertEquals("light@$progress", expected.second / 255f, state.scrim(AyuScreenRole.Closing, false), 1e-6f)
            assertEquals("only the foreground paints it", 0f, state.scrim(AyuScreenRole.Entering), 0f)
        }
    }

    @Test
    fun openSpringScrimGrowsAsTheScreenArrives() {
        val state = state().apply {
            updateSize(1080, 2340, 84f)
            onPush(enteringId = "n", exitingId = "o")
        }
        for ((progress, expected8Bit) in mapOf(0f to 0f, 500f to 102f, 1000f to 163f)) {
            state.setProgressInternal(progress)
            assertEquals("dark@$progress", expected8Bit / 255f, state.scrim(AyuScreenRole.PushEntering), 1e-6f)
            assertEquals("only the foreground paints it", 0f, state.scrim(AyuScreenRole.PushExiting), 0f)
        }
    }

    @Test
    fun theScreenUnderneathPaintsTheBackdropWhileItMoves() {
        val state = gesturing(0.5f)
        assertEquals(true, state.drawsBackdrop("e"))
        assertEquals(false, state.drawsBackdrop("c"))
        state.onCancel()
        state.onFinished()
        assertEquals(false, state.drawsBackdrop("e"))
    }
}
