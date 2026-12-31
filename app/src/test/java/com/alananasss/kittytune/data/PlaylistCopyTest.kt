package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.PlaylistCopy.sourceUrn
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.profile.likedSongsOf
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistCopyTest {
    private fun song(id: Long, artist: Long = 1, source: String? = null) =
        Track(id = id, title = "t$id", artworkUrl = null, durationMs = 1000, user = User(artist, "u", null), source = source)

    @Test
    fun `SoundCloud copies one's own playlists, mixes and stations`() {
        assertEquals("soundcloud:playlists:5", sourceUrn("5", 5, mine = true, album = false, urn = null))
        assertEquals("soundcloud:system-playlists:track-stations:7", sourceUrn("station:7", 7, mine = false, album = false, urn = null))
        assertEquals("soundcloud:system-playlists:artist-stations:8", sourceUrn("station_artist:8", 8, mine = false, album = false, urn = null))
        assertEquals(
            "soundcloud:system-playlists:weekly:9",
            sourceUrn("system_playlist:soundcloud:system-playlists:weekly:9", 0, mine = false, album = false, urn = null),
        )
        assertEquals("soundcloud:system-playlists:x:1", sourceUrn("system_playlist:discover/sets/x", 0, false, false, "soundcloud:system-playlists:x:1"))
    }

    @Test
    fun `everything else is copied by the app`() {
        assertNull(sourceUrn("5", 5, mine = false, album = false, urn = "soundcloud:playlists:5"))
        assertNull(sourceUrn("5", 5, mine = true, album = true, urn = null))
        assertNull(sourceUrn("spotify:album:abc", 5, mine = true, album = false, urn = null))
        assertNull(sourceUrn("station_spotify:3", 3, mine = false, album = false, urn = null))
    }

    @Test
    fun `likes and downloads are not playlists`() {
        for (route in listOf("likes", "downloads", "local_files", "liked_by:4")) assertEquals(route, false, PlaylistCopy.isPlaylist(route))
        for (route in listOf("5", "station:7", "spotify:album:abc", "local_playlist:-4")) assertEquals(route, true, PlaylistCopy.isPlaylist(route))
    }

    @Test
    fun `the answer is read with or without its wrapper`() {
        val plain = """{"urn":"soundcloud:playlists:12","title":"Copy","track_count":50,"artwork_url":null}"""
        val copy = PlaylistCopy.Copy(12, "Copy", null, 50)
        assertEquals(copy, PlaylistCopy.read(JsonParser.parseString(plain)))
        assertEquals(copy, PlaylistCopy.read(JsonParser.parseString("""{"playlist":$plain}""")))
        assertNull(PlaylistCopy.read(JsonParser.parseString("{}")))
        assertNull(PlaylistCopy.read(null))
    }

    @Test
    fun `a new playlist starts with 500 SoundCloud songs and the rest follows`() {
        val songs = listOf(song(9000, source = "youtube")) + (1L..620L).map { song(it) } + song(3)
        val first = PlaylistCopy.firstSongs(songs)
        assertEquals((1L..500L).toList(), first.map { it.id })
        val rest = PlaylistCopy.songsLeft(songs, first.map { it.id })
        assertEquals(listOf(9000L) + (501L..620L), rest.map { it.id })
    }

    @Test
    fun `an artist's liked songs are those they uploaded, in the order of the likes`() {
        val likes = listOf(song(4, artist = 7), song(5, artist = 8), song(2, artist = 7))
        assertEquals(listOf(4L, 2L), likedSongsOf(likes, 7).map { it.id })
        assertEquals(emptyList<Long>(), likedSongsOf(likes, 0).map { it.id })
    }
}
