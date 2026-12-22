package com.alananasss.kittytune.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueRemovalTest {
    private fun remove(ids: List<Long>, current: Int, id: Long) = QueueRemoval.of(ids, current, id)

    @Test
    fun aSongQueuedTwiceIsRemovedTwiceAndTheNextOnePlays() =
        assertEquals(QueueRemoval(listOf(3, 1), 1, true), remove(listOf(1, 7, 2, 7, 3), 1, 7))

    @Test
    fun removingTheSecondCopyWhileItPlaysGoesOnFromThere() =
        assertEquals(QueueRemoval(listOf(3, 1), 2, true), remove(listOf(1, 7, 2, 7, 3), 3, 7))

    @Test
    fun theSongPlayingKeepsPlaying() =
        assertEquals(QueueRemoval(listOf(3, 1), 1, false), remove(listOf(1, 7, 2, 7, 3), 2, 7))

    @Test
    fun anAbsentSongChangesNothing() = assertEquals(QueueRemoval(emptyList(), 1, false), remove(listOf(1, 2), 1, 7))

    @Test
    fun theLastSongGoesBackOne() = assertEquals(QueueRemoval(listOf(2), 1, true), remove(listOf(1, 2, 7), 2, 7))

    @Test
    fun anEmptiedQueueHasNoPosition() = assertEquals(QueueRemoval(listOf(1, 0), -1, true), remove(listOf(7, 7), 0, 7))
}
