package com.alananasss.kittytune.data.upload

import com.alananasss.kittytune.ui.studio.BatchEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TrackNotesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val track = UploadMetadata(
        title = "Midnight Kitty", permalink = "midnight-kitty", artist = "Alan", genre = "Electronic", tags = listOf("night", "two words"), privacy = TrackPrivacy.PRIVATE,
        license = TrackLicense.CC_BY, isrc = "FRXXX2600001", releaseDate = "2026-01-02", isScheduled = true, scheduledDateEpochMs = 5L, labelName = "Kitty Records", amplify = true,
    )

    @Test
    fun aTemplateKeepsWhatIsSharedAndNothingThatNamesOneTrack() {
        val notes = TrackNotes(folder.root)
        assertNull(notes.template())
        notes.saveTemplate(track)
        val kept = notes.template()!!
        assertEquals(UploadMetadata(artist = "Alan", genre = "Electronic", tags = listOf("night", "two words"), privacy = TrackPrivacy.PRIVATE, license = TrackLicense.CC_BY, labelName = "Kitty Records", releaseDate = ""), kept)
    }

    @Test
    fun deletedTracksComeBackWithTheirCoverUntilForgotten() {
        val notes = TrackNotes(folder.root)
        notes.keep(SavedTrack(1, 100, track), byteArrayOf(1, 2))
        notes.keep(SavedTrack(2, 200, track.copy(title = "Later")), null)
        assertEquals(listOf("Later", "Midnight Kitty"), notes.deleted().map { it.track.title })
        assertEquals(track, notes.deleted().last().track)
        assertEquals(2L, notes.artworkOf(1)!!.length())
        assertNull(notes.artworkOf(2))
        notes.forget(1)
        assertEquals(listOf(2L), notes.deleted().map { it.id })
        assertNull(notes.artworkOf(1))
    }

    @Test
    fun aBrokenFileIsNotATrack() {
        folder.newFolder("deleted").resolve("9.json").writeText("{ half")
        assertTrue(TrackNotes(folder.root).deleted().isEmpty())
    }

    @Test
    fun tagsAreAddedOnceAndWithinTheLimit() {
        assertEquals(listOf("night", "cat"), editedTags(listOf("night", "Old"), listOf("NIGHT", "cat"), listOf("old")))
        val full = (1..MAX_TAGS).map { "t$it" }
        assertEquals(full, editedTags(full, listOf("one more"), emptyList()))
        assertEquals(listOf("a", "b c"), typedTags("a, #b c,, a "))
    }

    @Test
    fun aBatchEditSendsOnlyWhatChanges() {
        val now = EditableTrackItemData(urn = "soundcloud:tracks:1", title = "My song (demo)", userTags = listOf("night"))
        assertEquals(TrackInputData(), BatchEdit(find = "zzz").inputFor(now))
        assertEquals(TrackInputData(genre = "Pop"), BatchEdit(genre = "Pop").inputFor(now))
        assertEquals(TrackInputData(title = "My song", tagList = listOf("night", "cat")), BatchEdit(find = "(demo)", addTags = listOf("cat")).inputFor(now))
        assertEquals("a title is never emptied", TrackInputData(), BatchEdit(find = "My song (demo)").inputFor(now))
        assertTrue(BatchEdit().isEmpty && BatchEdit(replace = "alone").isEmpty)
        assertFalse(BatchEdit(find = "a").isEmpty)
    }
}
