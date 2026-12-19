package com.alananasss.kittytune.data

import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.*
import org.junit.Test

class PlaybackQueueEditsTest {
    @Test fun clearKeepsCurrentAndEarlierDuplicates() {
        for (index in -1..5) {
            val original = listOf(4, 2, 4, 3, 5)
            val queue = CopyOnWriteArrayList(original)
            clearQueueTail(queue, index)
            assertEquals(original.take(index + 1), queue)
        }
    }

    @Test fun waveSlotsPreserveManualDuplicates() {
        for (count in 0..3) {
            val queue = CopyOnWriteArrayList(listOf(0, 1, 2, 2, 1, 3))
            val ordered = listOf(3, 2, 1).take(count)
            val expected = queue.toMutableList()
            val slots = listOf(1, 3, 5)
            ordered.forEachIndexed { i, t -> expected[slots[i]] = t }
            slots.drop(count).reversed().forEach { expected.removeAt(it) }
            replaceWaveSlots(queue, slots, ordered)
            assertEquals(expected, queue)
        }
    }
}
