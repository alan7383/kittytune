package com.alananasss.kittytune.ui.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GapEnvelopeTest {
    @Test
    fun gapEnvelopeFadesInAfterAppearDelayAndDisappearsBeforeNextLine() {
        val env = GapEnvelope(startMs = 1_000L, endMs = 8_000L)

        // During appear delay
        assertEquals(0f, env.alpha(1_200L), 0.0001f)
        // Fade in midpoint
        val midFadeIn = env.alpha(1_000L + InstrumentalIndicators.APPEAR_DELAY_MS + 250L)
        assertTrue(midFadeIn > 0f && midFadeIn < 1f)
        // Sustain plateau
        assertEquals(1f, env.alpha(4_500L), 0.0001f)
        // Gone at or past goneAtMs
        assertEquals(0f, env.alpha(env.goneAtMs), 0.0001f)
        assertEquals(0f, env.alpha(8_000L), 0.0001f)
        assertTrue(env.goneAtMs <= 8_000L - InstrumentalIndicators.LEAD_MS)
    }

    @Test
    fun shortGapScalesGracefullyWithoutCrashing() {
        val env = GapEnvelope(startMs = 2_000L, endMs = 2_600L)
        assertTrue(env.goneAtMs in 2_000L..2_600L)
        assertEquals(0f, env.alpha(2_000L), 0.0001f)
        assertEquals(0f, env.alpha(env.goneAtMs), 0.0001f)
    }
}
