package com.alananasss.kittytune.data

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class PlaylistMaintenanceTest {
    @Test fun boundedAndComplete() = runBlocking {
        var active = 0
        var peak = 0
        val seen = mutableListOf<Int>()
        val input = (1..500).toList()
        input.forEachMaintenanceItem {
            active++
            peak = maxOf(peak, active)
            yield()
            seen.add(it)
            active--
        }
        assertEquals(4, peak)
        assertEquals(input, seen.sorted())
        emptyList<Int>().forEachMaintenanceItem { fail() }
    }
}
