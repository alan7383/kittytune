package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.ui.player.lyrics.accompanist.steppedBlurRadius
import com.alananasss.kittytune.ui.player.lyrics.accompanist.syllableDrawSpan
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeSyllable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LowResolutionLayerTest {
    @Test fun `a tablet background is drawn with a fraction of the screen's pixels`() {
        val downscale = blurredBackgroundDownscale(sdk = 34)
        val drawn = downscaledSide(2560, downscale) * downscaledSide(1600, downscale)
        assertTrue(drawn <= 2560 * 1600 / 50)
    }

    @Test fun `the picture stays at full size where the system cannot blur it`() {
        assertEquals(1, blurredBackgroundDownscale(sdk = 30))
        assertEquals(1079, downscaledSide(1079, 1))
    }

    @Test fun `the small layer always covers the screen`() {
        for (side in 1..3000) assertTrue(downscaledSide(side, 8) * 8 >= side)
        assertEquals(1, downscaledSide(0, 8))
    }

    @Test fun `a line's blur is redrawn a few times per change, and ends exactly on target`() {
        val radii = (0..72).map { steppedBlurRadius(3f + 3f * it / 72f) }
        assertEquals(7, radii.distinct().size)
        assertEquals(3f, radii.first())
        assertEquals(6f, radii.last())
        assertEquals(0f, steppedBlurRadius(0f))
    }

    @Test fun `a line that is not being sung keeps the same drawing time`() {
        val span = syllableDrawSpan(
            listOf(KaraokeSyllable("one ", 1_000, 1_400, null), KaraokeSyllable("two", 1_400, 1_600, null))
        )
        assertEquals(1, (0..999).map { it.coerceIn(span) }.distinct().size)
        // The last word starts at 1400 and takes 700 ms to settle, longer than it is sung.
        assertEquals(1, (2_100..9_000).map { it.coerceIn(span) }.distinct().size)
        for (time in 1_000..2_100) assertEquals(time, time.coerceIn(span))
    }
}
