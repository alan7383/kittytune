package com.alananasss.kittytune.data.search

import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSuggestionsTest {
    private fun song(id: Long, title: String, by: String) = Track(id, title, null, 1000, User(id + 100, by, null))
    private val index = LibraryIndex(
        artists = listOf(User(1, "Daft Punk", null), User(2, "Béyoncé", null)),
        tracks = listOf(song(10, "Get Lucky", "Daft Punk"), song(11, "The daft one", "Zed"), song(12, "Daft Hands", "Someone"), song(13, "Undaftable", "Me")),
        playlists = listOf(Playlist(20, "daft", null, null, 3, user = null), Playlist(20, "daft", null, null, 3, user = null)),
    )
    private fun keys(query: String, limit: Int = 9) = index.find(query, limit).map { it.key }

    @Test
    fun theNearestNamesComeFirst() {
        assertEquals(listOf("playlist_20", "artist_1", "track_12", "track_11", "track_10", "track_13"), keys("daft"))
        assertEquals(listOf("playlist_20", "artist_1", "track_12"), keys("Daft", LibraryIndex.MAX_HITS))
        assertEquals(listOf("artist_2"), keys("beyon"))
    }

    @Test
    fun oneLetterOnlyStartsWords() {
        assertEquals(listOf("track_10"), keys("g"))
        assertEquals(emptyList<String>(), keys("  "))
        assertEquals(emptyList<String>(), keys("nothing like it"))
    }

    @Test
    fun proposalsSayMoreThanTheField() {
        assertEquals(listOf("daft punk", "daft"), SearchSuggester.tidy(listOf("Da", " daft punk ", "Daft Punk", "", "daft"), "da"))
    }

    @Test
    fun typingFillsClosesAndMoves() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default + Job())
        val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
        try {
            val suggester = SearchSuggester(scope, { index }) { asked += it; listOf("$it punk", "$it hands") }
            suggester.typed("da")
            suggester.typed("daft")
            withTimeout(5_000) { while (suggester.proposals.isEmpty() || suggester.hits.isEmpty()) delay(5) }
            assertEquals("only the last word typed is asked for", listOf("daft"), asked.toList())
            assertTrue(suggester.isVisible)
            assertEquals(3, suggester.hits.size)

            assertTrue(suggester.move(1)); assertEquals(0, suggester.selected)
            suggester.move(-1); assertEquals(-1, suggester.selected)
            suggester.move(-1); assertEquals(4, suggester.selected)
            suggester.move(1); assertEquals(-1, suggester.selected)

            suggester.close()
            assertFalse(suggester.isVisible)
            assertFalse(suggester.move(1))
            suggester.typed("")
            assertTrue(suggester.hits.isEmpty() && suggester.proposals.isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun aFailedRequestLeavesTheLibrary() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default + Job())
        try {
            val suggester = SearchSuggester(scope, { index }) { error("offline") }
            suggester.typed("beyon")
            withTimeout(5_000) { while (suggester.hits.isEmpty()) delay(5) }
            delay(200)
            assertTrue(suggester.isVisible && suggester.proposals.isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun eachPlaylistOpensAsItsKind() {
        fun at(id: Long, urn: String? = null, link: String? = null) = Playlist(id, "x", null, null, 1, user = null, urn = urn, permalinkUrl = link).searchDestination()
        assertEquals("7", at(7))
        assertEquals("local_playlist:-7", at(-7))
        assertEquals("station:9", at(9, "soundcloud:system-playlists:track-stations:9"))
        assertEquals("station_artist:9", at(9, link = "https://soundcloud.com/discover/sets/artist-stations:9"))
        assertEquals("system_playlist:soundcloud:system-playlists:charts:1", at(5, "soundcloud:system-playlists:charts:1"))
    }
}
