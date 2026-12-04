package com.alananasss.kittytune

import com.alananasss.kittytune.data.LyricsCache
import com.alananasss.kittytune.data.LyricsMatcher
import com.alananasss.kittytune.ui.player.lyrics.LyricsUtils
import com.alananasss.kittytune.ui.player.lyrics.parseLrcLibLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcLibLineSyncTest {
    private val lyricsFile = """
        ---
        version: '1.0'
        lines:
          - text: "Two words"
            start_ms: 1000
            end_ms: 2300
            words:
              - text: 'Two '
                start_ms: 1000
              - text: words
                start_ms: 1500
          - text: Next line
            start_ms: 2500
            end_ms: 3800
        plain: |-
          Two words
          Next line
    """.trimIndent()

    @Test fun primaryLrcWinsAndOnlySuppliesLineTimings() {
        val lrc = "[00:10.00]<00:10.00>Two <00:10.50>words\n[00:12.00]Next line"
        val parsed = parseLrcLibLyrics(lrc, lyricsFile, null, 60_000L)
        val lines = parsed.lines.filterNot { it.isInstrumental }

        assertEquals(lrc, parsed.rawContent)
        assertEquals(listOf(10_000L, 12_000L), lines.map { it.startTime })
        assertEquals("Two words\nNext line", parsed.plain)
        assertTrue(lines.all { it.words.isEmpty() })
        assertEquals(LyricsMatcher.SYNC_TIER_LINE, LyricsMatcher.syncTier(parsed.lines, parsed.plain))
    }

    @Test fun lyricsFileKeepsEveryLineAndOmitsProviderWordTimings() {
        val parsed = parseLrcLibLyrics(null, lyricsFile, null, 60_000L)
        val lines = parsed.lines.filterNot { it.isInstrumental }
        assertEquals(listOf("Two words", "Next line"), lines.map { it.text })
        assertEquals(1_000L to 2_300L, lines.first().startTime to lines.first().endTime)
        assertTrue(lines.all { it.words.isEmpty() })
    }

    @Test fun customFilesAndOtherProvidersKeepTheirWordTimings() {
        val lines = LyricsUtils.parseLyricsContent(lyricsFile, 60_000L)
        val words = lines.first { !it.isInstrumental }.words
        assertEquals(listOf(1_500L, 2_300L), words.map { it.endTime })
        assertEquals("Two ", words.first().word)

        val cached = LyricsCache.Entry(true, lines, provider = "LRCLIB")
        assertTrue(cached.withProviderTimings().lines.all { it.words.isEmpty() })
        assertEquals(lines, cached.copy(provider = "MUSIXMATCH").withProviderTimings().lines)
    }
}
