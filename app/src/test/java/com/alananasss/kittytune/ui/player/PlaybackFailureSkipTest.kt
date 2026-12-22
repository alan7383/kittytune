package com.alananasss.kittytune.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackFailureSkipTest {
    private fun next(
        size: Int, current: Int, repeat: RepeatMode = RepeatMode.NONE, failures: Int = 0, canPlay: (Int) -> Boolean = { true },
    ) = PlaybackFailureSkip.next(size, current, repeat, failures, canPlay)

    @Test fun goesToTheNextSong() = assertEquals(2, next(4, 1))
    @Test fun passesOverSongsThatCannotPlay() = assertEquals(3, next(4, 0) { it == 3 })
    @Test fun stopsAtTheEnd() = assertNull(next(3, 2))
    @Test fun repeatAllGoesBackToTheStart() = assertEquals(0, next(3, 2, RepeatMode.ALL))
    @Test fun repeatAllNeverReturnsToTheFailedSong() = assertNull(next(3, 1, RepeatMode.ALL) { it == 1 })
    @Test fun repeatOneStops() = assertNull(next(3, 0, RepeatMode.ONE))
    @Test fun aSingleSongStops() = assertNull(next(1, 0, RepeatMode.ALL))

    @Test
    fun givesUpAfterSeveralFailuresInARow() {
        assertEquals(5, next(20, 4, failures = PlaybackFailureSkip.MAX_IN_A_ROW - 1))
        assertNull(next(20, 5, failures = PlaybackFailureSkip.MAX_IN_A_ROW))
    }
}
