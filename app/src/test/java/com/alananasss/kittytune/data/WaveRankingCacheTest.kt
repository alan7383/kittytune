package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.wave.ParsedPreference
import com.alananasss.kittytune.data.wave.rankWave
import org.junit.Assert.*
import org.junit.Test

class WaveRankingCacheTest {
    @Test fun rankOnlyOnceAndPenalizeAfterFiltering() {
        val scores = listOf(0f, -2.5f, 0.05f, 5f, -4f)
        var calls = 0
        val (ordered, dropped) = rankWave(scores.indices.toList(), 0.05f, -2.5f) { calls++; scores[it] }
        assertEquals(listOf(3, 0, 2), ordered)
        assertEquals(listOf(1, 4), dropped)
        assertEquals(scores.size, calls)
    }

    @Test fun preferenceInvalidationAndReset() {
        var parses = 0
        val cache = ParsedPreference(0) { parses++; it.toInt() }
        repeat(1000) { assertEquals(1, cache.read("1")) }
        assertEquals(1, parses)
        assertEquals(2, cache.read("2"))
        assertEquals(0, cache.read(null))
        assertEquals(0, cache.read("bad"))
        assertEquals(1, cache.read("1"))
    }
}
