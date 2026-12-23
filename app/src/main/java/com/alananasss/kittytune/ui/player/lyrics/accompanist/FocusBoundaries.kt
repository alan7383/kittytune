package com.alananasss.kittytune.ui.player.lyrics.accompanist

import com.alananasss.kittytune.ui.player.lyrics.GapEnvelope

/**
 * Focus can only change at a line edge, or when the dots of an intro or interlude are gone, shortly before the next
 * line. Word highlighting still uses the live clock.
 */
internal class FocusBoundaries(starts: IntArray, ends: IntArray, effectiveEnds: IntArray) {
    private val times = buildSet {
        add(Int.MIN_VALUE)
        add(0)
        if (starts.isNotEmpty() && starts[0] > 5000) add(GapEnvelope(0L, starts[0].toLong()).goneAtMs.toInt())
        for (i in starts.indices) {
            add(starts[i])
            add(effectiveEnds[i])
            if (i > 0 && starts[i] - ends[i - 1] > 5000) {
                add(ends[i - 1])
                add(GapEnvelope(ends[i - 1].toLong(), starts[i].toLong()).goneAtMs.toInt())
            }
        }
    }.toIntArray().apply { sort() }

    fun at(time: Int): Int {
        val index = times.binarySearch(time)
        return times[if (index >= 0) index else -index - 2]
    }
}
