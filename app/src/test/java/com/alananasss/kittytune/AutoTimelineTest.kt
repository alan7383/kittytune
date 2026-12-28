package com.alananasss.kittytune

import com.alananasss.kittytune.data.auto.AndroidAutoLyrics
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import com.alananasss.kittytune.ui.player.lyrics.LyricWord
import org.junit.Assert.*
import org.junit.Test

class AutoTimelineTest {
    @Test fun followsSeeksOverlapsOffsetsAndChangingDuration() {
        val lines = listOf(
            LyricLine("lead", 100, 3000),
            LyricLine("simultaneous", 100, 500),
            LyricLine("back", 400, 900, isBackground = true),
            LyricLine("short", 900, 0, words = listOf(LyricWord("short", 900, 1100))),
            LyricLine("", 3100, 4100, isInstrumental = true),
            LyricLine("a long line of synthetic text to check segment changes and backward seeks", 4200, 0),
        )
        for (input in listOf(lines, lines.reversed(), emptyList())) {
            val timeline = AndroidAutoLyrics.Timeline(input)
            for (duration in listOf(null, 6500L, 11000L)) {
                for (offset in listOf(-125L, 0L, 55L)) {
                    for (t in listOf(0L, 1, 100, 500, 901, 1100, 1101, 3000, 3500, 4200, 6300, 8500, 9100, 4320, 120)) {
                        assertEquals(AndroidAutoLyrics.currentLine(input, t, offset, duration), timeline.at(t, offset, duration))
                    }
                }
            }
        }
    }

    @Test fun repeatedTicksReuseTheSameSegment() {
        val timeline = AndroidAutoLyrics.Timeline(listOf(LyricLine("line", 0, 5000)))
        val first = timeline.at(100, 0, null)
        assertNotNull(first)
        assertSame(first, timeline.at(350, 0, null))
        assertNull(timeline.at(5000, 0, null))
    }
}
