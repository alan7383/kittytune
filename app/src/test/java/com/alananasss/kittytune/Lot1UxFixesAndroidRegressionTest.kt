package com.alananasss.kittytune

import com.alananasss.kittytune.audio.automix.BeatAnalyzer
import com.alananasss.kittytune.audio.automix.LyricsIntroGuard
import com.alananasss.kittytune.data.LyricsSync
import com.alananasss.kittytune.ui.library.playlistSearchHintRes
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import com.alananasss.kittytune.ui.player.lyrics.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Lot1UxFixesAndroidRegressionTest {

    @Test
    fun `smart intro skip never jumps over opening lyric lines (#22)`() {
        val lines = listOf(
            LyricLine(text = "[Intro]", startTime = 0L, endTime = 1_200L),
            LyricLine(text = "♪", startTime = 1_200L, endTime = 2_800L, isInstrumental = true),
            LyricLine(
                text = "First sung line",
                startTime = 3_200L,
                endTime = 6_000L,
                words = listOf(LyricWord("First", 3_100L, 3_600L)),
            ),
            LyricLine(text = "Second sung line", startTime = 6_200L, endTime = 9_000L),
        )

        val firstVocal = LyricsIntroGuard.firstVocalTimestampMs(lines, LyricsSync.NONE)
        assertEquals(3_100L, firstVocal)

        val safeStart = LyricsIntroGuard.resolveSafeIntroStartMs(
            rawMixInMs = 12_000L,
            anchorMs = 200L,
            periodMs = 500.0,
            phraseBeats = 8,
            firstVocalMs = firstVocal,
        )
        assertEquals(0L, safeStart)
    }

    @Test
    fun `smart intro skip floors strictly before vocals on long instrumental intro (#22)`() {
        val lines = listOf(
            LyricLine(text = "Vocals enter after long intro", startTime = 14_000L, endTime = 18_000L),
        )
        val firstVocal = LyricsIntroGuard.firstVocalTimestampMs(lines, LyricsSync.NONE)
        assertEquals(14_000L, firstVocal)

        val safeStart = LyricsIntroGuard.resolveSafeIntroStartMs(
            rawMixInMs = 15_000L,
            anchorMs = 0L,
            periodMs = 500.0,
            phraseBeats = 8,
            firstVocalMs = firstVocal,
        )
        assertEquals(12_000L, safeStart)
        assertTrue(safeStart <= 14_000L - LyricsIntroGuard.VOCAL_PREROLL_MS)
    }

    @Test
    fun `beat analyzer detectMixIn catches quiet vocal opening instead of skipping it (#22)`() {
        val env = FloatArray(40) { idx -> if (idx < 20) 0.32f else 1.0f }
        val mixIn = BeatAnalyzer.detectMixIn(env, phraseAnchorMs = 0L, periodMs = 500f)
        assertNull("Quiet vocal opening should not be skipped as silence", mixIn)
    }

    @Test
    fun `liked tracks uses dedicated search placeholder resource (#47)`() {
        assertEquals(R.string.search_liked_tracks_hint, playlistSearchHintRes("likes"))
        assertEquals(R.string.search_playlist_hint, playlistSearchHintRes("987654"))
    }
}
