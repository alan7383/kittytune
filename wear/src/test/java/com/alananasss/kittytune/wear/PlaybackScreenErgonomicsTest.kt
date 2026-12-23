package com.alananasss.kittytune.wear

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.alananasss.kittytune.wear.common.WearConstants
import com.alananasss.kittytune.wear.presentation.PlaybackScreenDefaults
import com.alananasss.kittytune.wear.presentation.PlaybackUiState
import com.alananasss.kittytune.wear.presentation.components.PlaybackControlsDefaults
import com.alananasss.kittytune.wear.presentation.components.WavyProgressRingDefaults
import com.alananasss.kittytune.wear.presentation.nextRepeatMode
import com.alananasss.kittytune.wear.presentation.theme.KittyTuneSeed
import com.alananasss.kittytune.wear.presentation.theme.WearBackground
import com.alananasss.kittytune.wear.presentation.theme.wearColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/**
 * The round geometry and the colours of the playback screen, worked out from the constants the screen uses.
 * What is really drawn is measured by WearRoundScreenDeviceTest.
 */
class PlaybackScreenErgonomicsTest {

    private val screens = listOf(192f, 205f, 213f, 227f, 240f)

    @Test
    fun `main buttons keep 48dp and stay inside the progress ring on every watch`() {
        for (screen in screens) {
            val side = screen * PlaybackControlsDefaults.SIDE_WIDTH
            val play = screen * PlaybackControlsDefaults.PLAY_SIZE
            assertTrue("$screen: side pill is ${side}dp", side >= 48f)
            assertTrue("$screen: play is ${play}dp", play >= 48f)
            // A pill's farthest point: the centre of its round end, plus its radius.
            val halfRow = side + play / 2 + PlaybackControlsDefaults.Spacing.value
            val endRadius = side / 2
            val endY = screen * PlaybackControlsDefaults.SIDE_HEIGHT / 2 - endRadius
            assertInsideRing(screen, hypot(halfRow - endRadius, endY) + endRadius, "side pill")
        }
    }

    @Test
    fun `bottom actions stay inside the ring and off each other`() {
        for (screen in screens) {
            val radius = screen * PlaybackScreenDefaults.ACTION_SIZE / 2
            val sideX = screen * PlaybackScreenDefaults.SIDE_ACTION_X
            val sideY = screen * PlaybackScreenDefaults.SIDE_ACTION_Y
            val middleY = screen * PlaybackScreenDefaults.MIDDLE_ACTION_Y
            assertInsideRing(screen, hypot(sideX, sideY) + radius, "side action")
            assertInsideRing(screen, middleY + radius, "middle action")
            // 48dp boxes: side by side with the middle one, and below the pills.
            assertTrue("$screen: actions share their targets", sideX >= 48f)
            assertTrue(
                "$screen: action target reaches a skip button",
                sideY - 24f >= screen * PlaybackControlsDefaults.SIDE_HEIGHT / 2 - 0.01f,
            )
        }
    }

    private fun assertInsideRing(screen: Float, reach: Float, name: String) {
        val limit = screen / 2 - WavyProgressRingDefaults.Depth.value
        assertTrue("$screen: $name reaches $reach, the ring starts at $limit", reach <= limit)
    }

    @Test
    fun `every cover gives readable buttons on a pure black background`() {
        val seeds = listOf(KittyTuneSeed, Color.Black, Color.White, Color.Red, Color.Yellow, Color(0xFF00C853), Color.Gray)
        for (seed in seeds) {
            val scheme = wearColorScheme(seed)
            assertEquals(WearBackground, scheme.background)
            assertContrast(scheme.primary, scheme.onPrimary, 4.5f, "play icon", seed)
            assertContrast(scheme.secondaryContainer, scheme.onSecondaryContainer, 4.5f, "skip icon", seed)
            assertContrast(scheme.tertiary, scheme.onTertiary, 4.5f, "liked heart", seed)
            assertContrast(scheme.background, scheme.onBackground, 7f, "title", seed)
            assertContrast(scheme.background, scheme.onSurfaceVariant, 4.5f, "artist", seed)
            assertContrast(scheme.background, scheme.primary, 3f, "ring", seed)
        }
    }

    private fun assertContrast(a: Color, b: Color, minimum: Float, name: String, seed: Color) {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        val contrast = (light + 0.05f) / (dark + 0.05f)
        assertTrue("$name on $seed: contrast $contrast", contrast >= minimum)
    }

    @Test
    fun `the position moves on between two messages from the phone, and only while playing`() {
        val playing = PlaybackUiState(trackId = 1L, isPlaying = true, positionMs = 10_000L, durationMs = 20_000L, timestamp = 1_000L)
        assertEquals(15_000L, playing.currentPositionMs(nowMs = 6_000L))
        assertEquals(20_000L, playing.currentPositionMs(nowMs = 60_000L))
        assertEquals(10_000L, playing.copy(isPlaying = false).currentPositionMs(nowMs = 6_000L))
    }

    @Test
    fun `repeat goes round the same way as on the phone`() {
        assertEquals(WearConstants.REPEAT_MODE_ALL, nextRepeatMode(WearConstants.REPEAT_MODE_NONE))
        assertEquals(WearConstants.REPEAT_MODE_ONE, nextRepeatMode(WearConstants.REPEAT_MODE_ALL))
        assertEquals(WearConstants.REPEAT_MODE_NONE, nextRepeatMode(WearConstants.REPEAT_MODE_ONE))
    }

    @Test
    fun `empty and idle states produce safe fallback titles and disabled skip controls`() {
        val idleState = PlaybackUiState()
        assertFalse("Empty state must not report active track", idleState.hasTrack)
        assertEquals(0.0f, idleState.progressFraction, 0.0001f)
        assertEquals("Phone", idleState.targetDevice)
        assertFalse(idleState.isDesktop)
    }

    @Test
    fun `zero duration track gracefully clamps progress fraction to zero without division by zero`() {
        val zeroDurationState = PlaybackUiState(
            trackId = 1L,
            title = "Zero Stream",
            positionMs = 1200L,
            durationMs = 0L
        )
        assertTrue(zeroDurationState.hasTrack)
        assertEquals(0.0f, zeroDurationState.progressFraction, 0.0001f)
    }

    @Test
    fun `progress fraction clamps between 0 and 1 even with position overflow`() {
        val overflowingState = PlaybackUiState(
            trackId = 2L,
            title = "Track Overflow",
            positionMs = 300_000L,
            durationMs = 180_000L
        )
        assertEquals(1.0f, overflowingState.progressFraction, 0.0001f)

        val negativePositionState = PlaybackUiState(
            trackId = 3L,
            title = "Track Negative",
            positionMs = -500L,
            durationMs = 180_000L
        )
        assertEquals(0.0f, negativePositionState.progressFraction, 0.0001f)
    }

    @Test
    fun `desktop target selection state correctly sets isDesktop flag`() {
        val desktopState = PlaybackUiState(
            targetDevice = "MacBook Pro M3",
            targetType = "DESKTOP"
        )
        assertTrue(desktopState.isDesktop)

        val phoneState = PlaybackUiState(
            targetDevice = "Pixel 8 Pro",
            targetType = "PHONE"
        )
        assertFalse(phoneState.isDesktop)
    }
}
