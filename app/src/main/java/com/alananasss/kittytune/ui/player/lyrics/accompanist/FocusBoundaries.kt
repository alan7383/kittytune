package com.alananasss.kittytune.ui.player.lyrics.accompanist

/** Focus can only change at a line edge. Word highlighting still uses the live clock. */
internal class FocusBoundaries(starts: IntArray, ends: IntArray, effectiveEnds: IntArray) {
    private val times = buildSet {
        add(Int.MIN_VALUE)
        add(0)
        for (i in starts.indices) {
            add(starts[i])
            add(effectiveEnds[i])
            if (i > 0 && starts[i] - ends[i - 1] > 5000) {
                add(ends[i - 1])
                // Interlude dots include the first millisecond of the next line.
                if (starts[i] < Int.MAX_VALUE) add(starts[i] + 1)
            }
        }
    }.toIntArray().apply { sort() }

    fun at(time: Int): Int {
        val index = times.binarySearch(time)
        return times[if (index >= 0) index else -index - 2]
    }
}
