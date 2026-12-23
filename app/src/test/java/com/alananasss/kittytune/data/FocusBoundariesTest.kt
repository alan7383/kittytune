package com.alananasss.kittytune.data

import com.alananasss.kittytune.ui.player.lyrics.GapEnvelope
import com.alananasss.kittytune.ui.player.lyrics.accompanist.FocusBoundaries
import org.junit.Assert.*
import org.junit.Test

class FocusBoundariesTest {
    @Test fun focusMatchesOriginalTimeForOverlapsInterludesAndSeeks() {
        val starts = intArrayOf(6200, 6550, 6700, 14000, 14000, 15500)
        val ends = intArrayOf(6500, 6750, 7200, 14800, 14500, 15600)
        val effective = ends.copyOf().apply { this[0] = 6700 }
        val edges = FocusBoundaries(starts, ends, effective)
        fun focus(t: Int): List<Any?> {
            val active = starts.indices.filter { t >= starts[it] && t < effective[it] }
            val gap = starts.indices.find { it > 0 && starts[it] - ends[it-1] > 5000 && t >= ends[it-1] &&
                t < GapEnvelope(ends[it-1].toLong(), starts[it].toLong()).goneAtMs }
            return listOf(active, starts.indexOfFirst { it > t }, gap, t < GapEnvelope(0L, starts[0].toLong()).goneAtMs)
        }
        for (t in (-20..16000).reversed()) assertEquals(focus(t), focus(edges.at(t)))
        assertEquals(14000, edges.at(14000))
        val dotsGone = GapEnvelope(7200L, 14000L).goneAtMs.toInt()
        assertTrue(dotsGone in 7201 until 14000)
        assertEquals(dotsGone, edges.at(dotsGone))
        assertEquals(dotsGone, edges.at(13999))
    }
}
