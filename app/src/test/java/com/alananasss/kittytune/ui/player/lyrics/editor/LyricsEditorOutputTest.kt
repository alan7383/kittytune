package com.alananasss.kittytune.ui.player.lyrics.editor

import com.alananasss.kittytune.ui.player.lyrics.LyricSinger
import org.junit.Assert.*
import org.junit.Test

class LyricsEditorOutputTest {
    private fun timedDraft(): LyricsEditorState =
        LyricsEditorState(1, "chorus\nverse\nchorus").apply {
            applyText()
            tap(1000); tap(3000); tap(5000)
            setSinger(0, LyricSinger.SINGER_1)
            setSinger(2, LyricSinger.SINGER_2)
        }

    @Test fun noEditPreservesRepeatedChorusesAndUndo() {
        val e = timedDraft()
        val before = e.lines.toList()
        e.applyText()
        assertEquals(before, e.lines.toList())
        assertNotNull(e.undo())
    }

    @Test fun editedTextConsumesEachOldOccurrenceOnlyOnce() {
        val e = timedDraft()
        e.text = "chorus\nchorus\nchorus"
        e.applyText()
        assertEquals(listOf(1000L, 5000L, null), e.lines.map { it.start })
        assertEquals(listOf(LyricSinger.SINGER_1, LyricSinger.SINGER_2, LyricSinger.DEFAULT), e.lines.map { it.singer })
        assertEquals(2, e.cursor)
    }

    @Test fun editedTextCannotBeSavedOrPublishedUntilRetimed() {
        for (publish in listOf(false, true)) {
            val e = timedDraft()
            e.stage = EditorStage.TEXT
            e.text = "chorus\nedited verse\nchorus"
            assertFalse(e.prepareOutput(requireComplete = publish))
            assertEquals(EditorStage.SYNC, e.stage)
            assertFalse(e.prepareOutput(requireComplete = publish))
            assertEquals("edited verse", e.lines[1].text)
            assertNull(e.lines[1].start)
            e.tap(3100)
            assertTrue(e.prepareOutput(requireComplete = publish))
            assertEquals(listOf("chorus", "edited verse", "chorus"), e.build(10_000).map { it.text })
        }
    }

    @Test fun previewCannotBypassRetimingAndWordEditsKeepAllTheirWords() {
        val e = timedDraft()
        e.mode = SyncMode.WORD
        e.stage = EditorStage.TEXT
        e.text = "chorus\nnew verse\nchorus"
        e.applyText() // Preview also applies the Text buffer before showing the player.
        assertFalse(e.prepareOutput(requireComplete = false))
        e.tap(3200)
        assertFalse(e.prepareOutput(requireComplete = false))
        assertFalse(e.prepareOutput(requireComplete = true))
        e.tap(3600)
        assertTrue(e.prepareOutput(requireComplete = false))
        assertEquals(listOf("new", "verse"), e.build(10_000)[1].words.map { it.text })
    }

    @Test fun deletingATimedLineCanBeSavedDirectlyFromText() {
        val e = timedDraft()
        e.stage = EditorStage.TEXT
        e.text = "chorus\nchorus"
        assertTrue(e.prepareOutput(requireComplete = false))
        assertEquals(listOf(1000L, 5000L), e.build(10_000).map { it.startTime })
    }

    @Test fun emptyDraftNeverOverwritesPreviousLyrics() {
        val e = timedDraft()
        e.stage = EditorStage.TEXT
        e.text = ""
        assertFalse(e.prepareOutput(requireComplete = false))
        assertTrue(e.lines.isEmpty())
        assertEquals(EditorStage.TEXT, e.stage)
    }

    @Test fun intentionallyPartialUneditedSaveIsStillPossible() {
        val e = LyricsEditorState(1, "one\ntwo")
        e.applyText()
        e.stage = EditorStage.SYNC
        e.tap(1000)
        assertTrue(e.prepareOutput(requireComplete = false))
        assertFalse(e.prepareOutput(requireComplete = true))
    }
}
