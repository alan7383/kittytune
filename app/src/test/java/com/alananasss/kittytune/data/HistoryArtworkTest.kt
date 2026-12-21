package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.local.HistoryItem
import com.alananasss.kittytune.data.local.HistoryPlaylistArtwork
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HistoryArtworkTest {
    private fun item(id: Long, type: String = "PLAYLIST", image: String = "https://picsum.photos/1") =
        HistoryItem("history:$id", id, "Title $id", "Artist", image, type, 123, true, "vk", "original")

    @Test fun `same output across null empty whitespace missing local and remote covers`() = runBlocking {
        val covers = (-50L..-1).filter { it % 7 != 0L }.associateWith {
            HistoryPlaylistArtwork(it, if (it % 3 == 0L) "https://picsum.photos/2" else "remote:$it",
                when ((-it % 4).toInt()) { 0 -> null; 1 -> ""; 2 -> " "; else -> "/cover/$it.jpg" })
        }
        val items = (-50L..5).flatMap { id -> listOf("PLAYLIST", "STATION", "TRACK").flatMap { type ->
            listOf("https://picsum.photos/1", "cover", "", "https://PICSUM.photos/1").map { item(id, type, it) }
        } }
        val expected = legacyHistoryArtwork(items) { covers[it] }
        val actual = prepareHistoryArtwork(items) { ids -> ids.mapNotNull { covers[it] } }
        assertEquals(expected, actual)
        assertEquals(items.size, actual.size)
    }

    @Test fun `only exact generated mix context IDs are filtered`() = runBlocking {
        val real = listOf(
            item(-1, "TRACK", "cover").copy(title = "MyWave"),
            item(-2, "TRACK", "cover").copy(originalUrl = "my_wave"),
            item(-3, image = "cover").copy(title = "Your Mix"),
            item(-4, image = "cover").copy(originalUrl = "https://x/artists/my-wave"),
            item(-5, image = "cover").copy(id = "spotify:playlist:headwave42"),
        )
        val generated = listOf(
            item(-10).copy(originalUrl = "my_wave"),
            item(-11).copy(id = "your_mix", originalUrl = null),
        )
        val requests = mutableListOf<Long>()
        val visible = prepareHistoryArtwork(real + generated) { requests.addAll(it); emptyList() }
        assertEquals(real, visible)
        assertEquals(listOf(-3L, -4L, -5L), requests)
    }

    @Test fun `one thousand rows use two bounded queries and duplicate ids only fetched once`() = runBlocking {
        val items = (1L..1000).map { item(-it) }
        val batches = mutableListOf<List<Long>>()
        val actual = prepareHistoryArtwork(items + items) { ids ->
            batches.add(ids)
            ids.map { HistoryPlaylistArtwork(it, "remote", "/cover/$it") }
        }
        assertEquals(listOf(900, 100), batches.map { it.size })
        assertEquals((1L..1000).map { -it }, batches.flatten())
        assertEquals(2000, actual.size)
        assertEquals(actual.take(1000), actual.drop(1000))
    }

    @Test fun `ordinary tracks and empty history do not query playlists`() = runBlocking {
        assertEquals(emptyList<HistoryItem>(), prepareHistoryArtwork(emptyList()) { error("No query") })
        val items = listOf(item(1, "TRACK", "art"), item(-2, "STATION", "art"))
        val result = prepareHistoryArtwork(items) { error("No query") }
        assertSame(items[0], result[0]); assertSame(items[1], result[1])
    }

    @Test fun `subsequent emissions see cover changes and deletion without stale cache`() = runBlocking {
        var covers = listOf(HistoryPlaylistArtwork(-1, "remote", "/old"))
        val items = listOf(item(-1))
        assertEquals("/old", prepareHistoryArtwork(items) { covers }.single().imageUrl)
        covers = listOf(HistoryPlaylistArtwork(-1, "remote", "/new"))
        assertEquals("/new", prepareHistoryArtwork(items) { covers }.single().imageUrl)
        covers = emptyList()
        assertEquals("", prepareHistoryArtwork(items) { covers }.single().imageUrl)
    }

    @Test fun `lookup error is propagated rather than silently dropping covers`() = runBlocking {
        try { prepareHistoryArtwork(listOf(item(-1))) { error("database failure") }; fail("Expected error") }
        catch (e: IllegalStateException) { assertEquals("database failure", e.message) }
    }
}
