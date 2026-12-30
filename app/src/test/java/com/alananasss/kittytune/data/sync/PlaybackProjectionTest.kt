package com.alananasss.kittytune.data.sync

import com.alananasss.kittytune.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PlaybackProjectionTest {
    private val state = PlaybackSnapshot("pc", 1_000L, listOf(Track(id = 1, title = "Track", artworkUrl = null, durationMs = 120_000L, user = null)),
        0, 60_000L, true, false, "NONE", sleepTimerRemainingMs = 2_000L)

    @Test fun aPlayingStateIsSentAsItIsNow() {
        val now = state.projectedTo(4_500L)
        assertEquals(63_500L, now.positionMs)
        assertEquals(4_500L, now.updatedAtMs)
        assertEquals(0L, now.sleepTimerRemainingMs)
        assertEquals(63_500L, now.projectedPosition(4_500L))
    }

    @Test fun aPausedStateKeepsItsPositionAndItsTime() {
        val paused = state.copy(isPlaying = false)
        assertSame(paused, paused.projectedTo(90_000L))
    }
}
