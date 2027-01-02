package com.alananasss.kittytune

import com.alananasss.kittytune.ui.common.PAUSED_FRAME_MS
import com.alananasss.kittytune.ui.common.SLOW_FRAME_MS
import com.alananasss.kittytune.ui.common.progressRestMs
import com.alananasss.kittytune.ui.common.slowCycleAt
import com.alananasss.kittytune.ui.common.songStep
import com.alananasss.kittytune.utils.PhoneHeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SlowMotionTest {
    @Test fun `a cycle starts over without leaving 0 to 1`() {
        assertEquals(0f, slowCycleAt(0, 40_000), 0f)
        assertEquals(0.5f, slowCycleAt(20_000_000_000, 40_000), 1e-6f)
        assertEquals(0.25f, slowCycleAt(50_000_000_000, 40_000), 1e-6f)
        for (ms in 0L..90_000L step 7) assertTrue(slowCycleAt(ms * 1_000_000, 40_000) in 0f..1f)
    }

    @Test fun `a bar follows the finger and a short clip at once`() {
        assertEquals(0L, progressRestMs(playing = true, dragging = true, durationMs = 200_000f))
        assertEquals(0L, progressRestMs(playing = false, dragging = true, durationMs = 200_000f))
        assertEquals(0L, progressRestMs(playing = true, dragging = false, durationMs = 20_000f))
    }

    @Test fun `a song's bar rests, a paused one more`() {
        assertEquals(SLOW_FRAME_MS, progressRestMs(playing = true, dragging = false, durationMs = 200_000f))
        assertEquals(PAUSED_FRAME_MS, progressRestMs(playing = false, dragging = false, durationMs = 20_000f))
    }

    @Test fun `a warm phone or a saved battery calls for rest`() {
        assertEquals(listOf(false, false, true, true), (0..3).map { PhoneHeat.rests(it, savesPower = false) })
        assertTrue(PhoneHeat.rests(0, savesPower = true))
    }

    @Test fun `a line gets where the song is in even steps`() {
        assertEquals(0.505f, songStep(0.5f, 0.51f, 1), 1e-6f)
        assertEquals(0.51f, songStep(0.5f, 0.51f, 2), 1e-6f)
    }
}
