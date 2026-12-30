package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoplayStationTest {
    private fun song(id: Long, source: String? = null) = Track(id = id, title = "Song $id", artworkUrl = null, durationMs = 1_000L, user = null, source = source)
    private fun ids(songs: List<Track>) = songs.map { it.id }

    @Test fun anAddedSongFollowsOnFromTheLastPickedSongBeforeIt() {
        val queue = listOf(song(1), song(2), song(10), song(11), song(3), song(12))
        val added = setOf(10L, 11L, 12L)
        assertEquals(listOf(null, null, 2L, 2L, null, 3L), queue.map { AutoplayStation.followedFrom(queue, it.id, added)?.id })
        assertEquals(null, AutoplayStation.followedFrom(emptyList(), 10L, added))
    }

    @Test fun seedsCoverTheWholeQueueWithTheLastSongFirst() {
        val queue = (1L..41L).map { song(it) }
        assertEquals(listOf(41L, 40L, 27L, 14L, 1L), ids(AutoplayStation.seeds(queue)))
        assertEquals(listOf(3L, 2L, 1L), ids(AutoplayStation.seeds(queue.take(3))))
        assertEquals(emptyList<Long>(), ids(AutoplayStation.seeds(emptyList())))
    }

    @Test fun songsOfAnotherServiceAndRepeatsAreNoSeeds() {
        val queue = listOf(song(1), song(2, "spotify"), song(3), song(1), song(3))
        assertEquals(listOf(3L, 1L), ids(AutoplayStation.seeds(queue)))
    }

    @Test fun aSongSeveralStationsAgreeOnComesFirstThenTheLastSongsStationLeads() {
        val blended = AutoplayStation.blend(listOf(
            listOf(song(1), song(10), song(11), song(99)),
            listOf(song(20), song(21), song(99)),
        ), exclude = setOf(1L))
        assertEquals(listOf(99L, 10L, 11L, 20L, 21L), ids(blended))
    }

    @Test fun whatAutoplayAddedIsNoSeedUntilThePickedSongsHaveNothingLeft() = runBlocking {
        val asked = mutableListOf<Long>()
        suspend fun next(queue: List<Track>, added: Set<Long>) = AutoplayStation.fetch(queue, added,
            station = { seed -> synchronized(asked) { asked += seed.id }; (1..2).map { song(seed.id * 10 + it) } }, related = { emptyList() })
        val queue = listOf(song(1), song(2), song(21), song(11))
        assertEquals(listOf(22L, 12L), ids(next(queue, setOf(21L, 11L))))
        assertEquals(setOf(1L, 2L), asked.toSet())
        val used = queue + song(22) + song(12)
        assertEquals(true, ids(next(used, setOf(21L, 11L, 22L, 12L))).contains(121L))
    }

    @Test fun aStationThatFailsFallsBackOnRelatedSongsAndNeverStopsTheRest() = runBlocking {
        val found = AutoplayStation.fetch(listOf(song(1), song(2)), emptySet(),
            station = { if (it.id == 2L) error("no station") else listOf(song(100)) }, related = { listOf(song(200)) })
        assertEquals(listOf(200L, 100L), ids(found))
    }

    @Test fun songsAddedToTheEndComeBeforeThoseAutoplayAdded() {
        val queue = listOf(song(1), song(2), song(3), song(4))
        assertEquals(2, AutoplayStation.endOfPicked(queue, 0, setOf(3L, 4L)))
        assertEquals(3, AutoplayStation.endOfPicked(queue, 2, setOf(3L, 4L)))
        assertEquals(4, AutoplayStation.endOfPicked(queue, 0, emptySet()))
        assertEquals(0, AutoplayStation.endOfPicked(emptyList(), -1, emptySet()))
    }

    @Test fun onlyYouTubeLinksHaveAVideo() {
        assertEquals("dQw4w9WgXcQ", AutoplayStation.youtubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=RD1"))
        assertEquals("dQw4w9WgXcQ", AutoplayStation.youtubeVideoId("https://music.youtube.com/watch?list=a&v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", AutoplayStation.youtubeVideoId("https://youtu.be/dQw4w9WgXcQ?t=3"))
        assertNull(AutoplayStation.youtubeVideoId("https://soundcloud.com/forss/flickermood"))
        assertNull(AutoplayStation.youtubeVideoId(null))
    }
}
