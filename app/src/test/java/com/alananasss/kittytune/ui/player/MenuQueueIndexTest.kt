package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class MenuQueueIndexTest {
    @Test fun aMenuEntryIsFoundAgainInAQueueThatWasRebuilt() {
        fun song(id: Long) = Track(id = id, title = "Song $id", artworkUrl = null, durationMs = 1_000L, user = null)
        val shown = listOf(song(1), song(2), song(3), song(2))
        val rebuilt = shown.map { it.copy() }
        for (i in shown.indices) assertEquals(i, menuQueueIndex(rebuilt, i, shown[i]))
        // It moved while the menu was open: the same object wins, then the closest copy.
        assertEquals(0, menuQueueIndex(listOf(shown[3], shown[0], song(2)), 2, shown[3]))
        assertEquals(1, menuQueueIndex(listOf(song(1), song(3), song(2)), 2, shown[2]))
        assertEquals(-1, menuQueueIndex(rebuilt, 1, song(9)))
    }
}
