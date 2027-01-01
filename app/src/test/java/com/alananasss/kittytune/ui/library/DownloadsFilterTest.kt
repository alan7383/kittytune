package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules of the downloads page: what each filter keeps, how it is searched and sorted, and what an empty one says. */
class DownloadsFilterTest {
    private fun track(id: Long, title: String, artist: String) = Track(id = id, title = title, artworkUrl = null, durationMs = 1000, user = User(1, artist, null))
    private fun list(id: Long, title: String, artist: String, album: Boolean = false, link: String? = null) =
        Playlist(id = id, title = title, artworkUrl = null, calculatedArtworkUrl = null, trackCount = 3, user = User(1, artist, null), tracks = null, isAlbum = album, permalinkUrl = link)

    // Latest first.
    private val tracks = listOf(track(1, "night drive", "Zed"), track(2, "Aurora", "mila"), track(3, "Bloom", "Ada"))
    private val playlists = listOf(
        list(10, "Mix d'été", "Mila"),
        list(11, "First Album", "Ada", album = true),
        list(12, "Radio Zed", "SoundCloud", link = "https://soundcloud.com/discover/sets/artist-stations:5"),
        list(13, "Titre station", "SoundCloud", album = true, link = "https://soundcloud.com/discover/sets/track-stations:9"),
    )

    private fun view(filter: DownloadsFilter = DownloadsFilter.ALL, query: String = "", sort: TrackSortBy = TrackSortBy.RECENTLY_ADDED, likes: Int = 2) =
        downloadsView(tracks, playlists, likes, "Liked tracks", filter, query, sort)

    @Test
    fun eachFilterKeepsItsKind() {
        with(view()) { assertEquals(3, tracks.size); assertEquals(4, playlists.size); assertTrue(showLikes) }
        with(view(DownloadsFilter.TRACKS)) { assertEquals(3, tracks.size); assertTrue(playlists.isEmpty()); assertTrue(showLikes) }
        with(view(DownloadsFilter.PLAYLISTS)) { assertTrue(tracks.isEmpty()); assertEquals(listOf(10L), playlists.map { it.id }); assertFalse(showLikes) }
        assertEquals(listOf(11L), view(DownloadsFilter.ALBUMS).playlists.map { it.id })
        assertEquals(listOf(12L, 13L), view(DownloadsFilter.STATIONS).playlists.map { it.id })
    }

    @Test
    fun countsDoNotDependOnTheFilter() {
        val counts = view(DownloadsFilter.ALBUMS, "zzz").counts
        assertEquals(listOf(7, 3, 1, 1, 2), DownloadsFilter.entries.map { counts[it] })
    }

    @Test
    fun sortsBothTheSongsAndThePlaylists() {
        assertEquals(listOf(3L, 2L, 1L), view(sort = TrackSortBy.FIRST_ADDED).tracks.map { it.id })
        assertEquals(listOf(2L, 3L, 1L), view(sort = TrackSortBy.TITLE_AZ).tracks.map { it.id })
        assertEquals(listOf(3L, 2L, 1L), view(sort = TrackSortBy.ARTIST_AZ).tracks.map { it.id })
        assertEquals(listOf(11L, 10L, 12L, 13L), view(sort = TrackSortBy.TITLE_AZ).playlists.map { it.id })
    }

    @Test
    fun searchesTitlesAndArtistsWithinTheFilter() {
        with(view(query = " MILA ")) { assertEquals(listOf(2L), tracks.map { it.id }); assertEquals(listOf(10L), playlists.map { it.id }); assertFalse(showLikes) }
        with(view(DownloadsFilter.TRACKS, "mila")) { assertEquals(1, tracks.size); assertTrue(playlists.isEmpty()) }
        assertTrue(view(query = "liked").showLikes)
    }

    @Test
    fun saysWhyThereIsNothing() {
        assertEquals(DownloadsState.CONTENT, view().state)
        assertEquals(DownloadsState.NO_RESULTS, view(query = "zzz").state)
        assertEquals(DownloadsState.NO_RESULTS, view(DownloadsFilter.ALBUMS, "zzz").state)
        fun bare(filter: DownloadsFilter) = downloadsView(tracks, emptyList(), 0, "Liked tracks", filter, "", TrackSortBy.RECENTLY_ADDED)
        assertEquals(DownloadsState.NOTHING_OF_KIND, bare(DownloadsFilter.STATIONS).state)
        assertFalse(bare(DownloadsFilter.ALL).showLikes)
        assertEquals(DownloadsState.EMPTY, downloadsView(emptyList(), emptyList(), 0, "", DownloadsFilter.ALL, "", TrackSortBy.TITLE_AZ).state)
    }
}
