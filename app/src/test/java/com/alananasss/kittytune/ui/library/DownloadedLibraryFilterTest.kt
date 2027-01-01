package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.data.local.LibraryFolder
import com.alananasss.kittytune.data.local.LibraryItemMeta
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.User
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadedLibraryFilterTest {
    @Test
    fun onlyWhatIsDownloadedIsListed() {
        fun item(id: Long, title: String, kept: Boolean, permalink: String? = null, album: Boolean = false) = LibraryItem.PlaylistItem(
            Playlist(id, title, null, null, 1, user = User(0L, "Someone", null), permalinkUrl = permalink, isAlbum = album), id, isDownloaded = kept)
        val station = "https://soundcloud.com/discover/sets/track-stations:"
        val folder = LibraryItem.FolderItem(LibraryFolder(8L, "Mixes"), 1, 0)
        val inFolder = item(3, "In a folder", true)
        val all = listOf(folder, item(1, "Kept", true), item(2, "Online", false), inFolder, item(4, "Kept station", true, station + 4),
            item(5, "Online station", false, station + 5), item(6, "Kept album", true, album = true))
        val metas = mapOf(inFolder.key to LibraryItemMeta(inFolder.key, folderId = 8L))
        fun titles(filter: LibraryFilter?, folderId: Long?) = selectLibraryItems(all, metas, emptySet(), emptyList(),
            LibraryQuery(currentFolderId = folderId, selectedFilter = filter, downloadedOnly = true)).map { (it as LibraryItem.PlaylistItem).playlist.title }.toSet()
        assertEquals(setOf("Kept", "In a folder", "Kept station", "Kept album"), titles(null, null))
        assertEquals(setOf("Kept", "In a folder"), titles(LibraryFilter.PLAYLISTS, null))
        assertEquals(setOf("Kept album"), titles(LibraryFilter.ALBUMS, null))
        assertEquals(setOf("Kept station"), titles(LibraryFilter.STATIONS, null))
        assertEquals(setOf("In a folder"), titles(null, 8L))
    }

    /** A liked station that is also downloaded is one line, under the number its page uses. */
    @Test
    fun aDownloadedStationIsListedOnce() {
        val urn = "soundcloud:system-playlists:track-stations:4"
        assertEquals(4L, systemPlaylistLibraryId(urn))
        val playlist = Playlist(systemPlaylistLibraryId(urn), "Station", null, null, 1, user = null, urn = urn, permalinkUrl = "https://soundcloud.com/discover/sets/track-stations:4")
        val built = buildLibraryItems(listOf(LibraryItem.PlaylistItem(playlist, 2L)), listOf(LibraryItem.PlaylistItem(playlist, 1L, isDownloaded = true)),
            emptyList(), emptyList(), emptyMap(), emptySet())
        assertEquals(listOf(true), built.map { (it as LibraryItem.PlaylistItem).isDownloaded })
    }
}
