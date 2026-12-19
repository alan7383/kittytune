package com.alananasss.kittytune.data

import org.junit.Assert.*
import org.junit.Test

class PlaybackWindowBoundsTest {
    @Test fun syncWindowMatchesTheOriginalSliceAtBothEndsAndInTheMiddle() {
        for (size in listOf(1, 499, 500, 501, 10000)) {
            val queue = (0 until size).toList()
            for (index in listOf(0, size / 2, size - 1)) {
                val start = playbackWindowStart(size, index, 500)
                val old = if (size > 500) (index - 250).coerceIn(0, size - 500) else 0
                val window = queue.subList(start, minOf(size, start + 500))
                assertEquals(queue.drop(old).take(500), window)
                assertEquals(index, window[index - start])
            }
        }
    }
}
