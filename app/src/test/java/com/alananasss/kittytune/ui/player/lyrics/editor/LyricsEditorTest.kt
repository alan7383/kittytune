package com.alananasss.kittytune.ui.player.lyrics.editor

import com.alananasss.kittytune.data.lyrics.LrcLibPublisher
import com.alananasss.kittytune.ui.player.lyrics.LyricSinger
import com.alananasss.kittytune.ui.player.lyrics.LyricsUtils
import org.junit.Test
import java.security.MessageDigest
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LyricsEditorTest {

    @Test
    fun `section labels and Genius leftovers are removed`() {
        val raw = """
            [Verse 1: Someone]
            First line
            Second line


            [Chorus]
            Third line
            You might also like
            [Куплет 2]
            Fourth line
            12Embed
        """.trimIndent()
        assertEquals("First line\nSecond line\n\nThird line\nFourth line", LyricsEditorText.clean(raw))
    }

    @Test
    fun `backing vocals become lines of their own`() {
        val lines = LyricsEditorText.toLines("Hello there (hello)\n(ooh ooh)\nPlain line")
        assertEquals(listOf("Hello there", "hello", "ooh ooh", "Plain line"), lines.map { it.text })
        assertEquals(listOf(false, true, true, false), lines.map { it.isBackground })
    }

    @Test
    fun `line taps stamp starts and close the line before`() {
        val e = LyricsEditorState(1, "one\ntwo\nthree")
        e.applyText()
        e.tap(1_000); e.tap(3_000); e.tap(5_000)
        assertTrue(e.isComplete)
        e.tap(7_000) // past the last line: ends it
        val built = e.build(60_000)
        assertEquals(listOf(1_000L, 3_000L, 5_000L), built.map { it.startTime })
        assertEquals(listOf(3_000L, 5_000L, 7_000L), built.map { it.endTime })
    }

    @Test
    fun `undo takes the last stamp back`() {
        val e = LyricsEditorState(1, "one\ntwo")
        e.applyText()
        e.tap(1_000); e.tap(2_000)
        assertEquals(2_000L, e.undo())
        assertEquals(1, e.timedCount)
        assertEquals(1, e.cursor)
        assertNull(e.lines[1].start)
    }

    @Test
    fun `word taps time every word and move to the next line`() {
        val e = LyricsEditorState(1, "a b\nc")
        e.mode = SyncMode.WORD
        e.applyText()
        e.tap(1_000); e.tap(1_500); e.tap(3_000)
        e.stampEnd(4_000)
        val built = e.build(60_000)
        assertEquals(listOf("a", "b"), built[0].words.map { it.text })
        assertEquals(listOf(1_000L, 1_500L), built[0].words.map { it.startTime })
        assertEquals(3_000L, built[0].words.last().endTime)
        assertEquals(4_000L, built[1].endTime)
    }

    @Test
    fun `saved lyrics read back with their words, singers and backing lines`() {
        val e = LyricsEditorState(1, "lead line\n(backing)")
        e.mode = SyncMode.WORD
        e.applyText()
        e.tap(1_000); e.tap(1_400); e.tap(2_000)
        e.stampEnd(3_000)
        e.setSinger(0, LyricSinger.SINGER_2)
        val built = e.build(60_000)
        val back = LyricsUtils.parseLyricsContent(LyricsEditorExport.toYaml(built), 60_000)
        assertEquals(2, back.size)
        assertEquals(LyricSinger.SINGER_2, back[0].singer)
        assertEquals(listOf("lead", "line"), back[0].words.map { it.text })
        assertTrue(back[1].isBackground)
        assertEquals("backing", back[1].text)
    }

    @Test
    fun `LRC export is read back by the app`() {
        val e = LyricsEditorState(1, "one\ntwo")
        e.applyText()
        e.tap(61_230); e.tap(65_000)
        val lrc = LyricsEditorExport.toLrc(e.build(120_000))
        assertTrue(lrc.startsWith("[01:01.23]one"))
        assertEquals(listOf(61_230L, 65_000L), LyricsUtils.parseLyricsContent(lrc, 120_000).filter { !it.isInstrumental && it.text.isNotBlank() }.map { it.startTime })
    }

    @Test
    fun `SRT becomes LRC`() {
        val srt = "1\n00:00:01,500 --> 00:00:03,000\nHello\nworld\n\n2\n00:01:02,000 --> 00:01:04,000\nAgain\n"
        assertEquals("[00:01.50]Hello world\n[01:02.00]Again", LyricsEditorExport.srtToLrc(srt))
    }

    @Test
    fun `the LRCLIB challenge answer hashes under the target`() {
        val prefix = "test-prefix"
        val target = "0fff" + "f".repeat(60)
        val nonce = LrcLibPublisher.solve(prefix, target)
        val hash = MessageDigest.getInstance("SHA-256").digest((prefix + nonce).toByteArray())
        assertTrue((hash[0].toInt() and 0xFF) <= 0x0f)
    }
}
