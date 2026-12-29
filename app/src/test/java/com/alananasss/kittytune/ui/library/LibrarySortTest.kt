package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The orders of the library: what each does, where each is offered, and which dates they go by. */
class LibrarySortTest {
    private fun item(id: Long, title: String, artist: String, added: Long, updated: String? = null, own: Boolean = false) = LibraryItem.PlaylistItem(
        Playlist(id, title, null, null, 1, user = User(0L, artist, null), lastModified = updated), added, isOwn = own)

    private val all = listOf(
        item(1, "beta", "Zoe", added = 300, updated = "2024-01-01T00:00:00Z"),
        item(2, "Alpha", "adam", added = 100, updated = "2026-01-01T00:00:00Z"),
        item(3, "Gamma", "Adam", added = 200, updated = "2025-01-01T00:00:00Z"),
        item(4, "Delta", "Mia", added = 400),
    )

    private fun ids(sort: LibrarySort) = selectLibraryItems(all, emptyMap(), emptySet(), listOf("x"),
        LibraryQuery(sortOption = sort.option, isSortDescending = sort.descending)).map { (it as LibraryItem.PlaylistItem).playlist.id }

    private fun build(online: List<LibraryItem>, local: List<LibraryItem>) =
        buildLibraryItems(online, local, emptyList(), emptyList(), emptyMap(), emptySet())

    @Test
    fun eachOrderDoesWhatItSays() {
        assertEquals(listOf(4L, 1L, 3L, 2L), ids(LibrarySort.ADDED))
        assertEquals(listOf(2L, 3L, 1L, 4L), ids(LibrarySort.FIRST_ADDED))
        // The one nobody dated goes by the day it was added.
        assertEquals(listOf(2L, 3L, 1L, 4L), ids(LibrarySort.UPDATED))
        assertEquals(listOf(2L, 1L, 4L, 3L), ids(LibrarySort.TITLE))
        // The same artist: by title.
        assertEquals(listOf(2L, 3L, 4L, 1L), ids(LibrarySort.ARTIST))
    }

    @Test
    fun aListOffersOnlyTheOrdersItHas() {
        assertEquals(LibrarySort.entries, LibrarySort.offered(null))
        assertFalse(LibrarySort.UPDATED in LibrarySort.offered(LibraryFilter.STATIONS))
        assertEquals(listOf(LibrarySort.ADDED, LibrarySort.FIRST_ADDED, LibrarySort.TITLE), LibrarySort.offered(LibraryFilter.ARTISTS))
        assertEquals(LibrarySort.ADDED, LibrarySort.of(LibrarySortOption.UPDATED, true, LibraryFilter.STATIONS))
        assertEquals(LibrarySort.TITLE, LibrarySort.of(LibrarySortOption.CREATOR, true, LibraryFilter.ARTISTS))
        LibrarySort.entries.forEach { assertEquals(it, LibrarySort.of(it.option, it.descending, null)) }
    }

    /** The copy of one's own playlist is dated the day it was first seen here; SoundCloud knows when it was made. */
    @Test
    fun ownPlaylistsGoByTheDatesOfSoundCloud() {
        val copy = item(1, "Mine", "Me", added = 9_000, own = true).copy(updatedAt = 9_000)
        val online = item(1, "Mine", "Me", added = 50, updated = "2025-01-01T00:00:00Z")
        val built = build(listOf(online), listOf(copy)).single() as LibraryItem.PlaylistItem
        assertEquals(50L, built.timestamp)
        assertEquals(online.updatedAt, built.updatedAt)
        val offline = build(emptyList(), listOf(copy)).single() as LibraryItem.PlaylistItem
        assertEquals(9_000L, offline.updatedAt)
    }
}
