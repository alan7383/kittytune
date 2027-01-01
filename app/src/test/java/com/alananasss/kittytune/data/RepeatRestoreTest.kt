package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.local.LibraryFolder
import com.alananasss.kittytune.data.local.ListeningStatsEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RepeatRestoreTest {
    private val listen = ListeningStatsEvent(
        trackId = 92, trackTitle = "Song", artistName = "Artist", artworkUrl = "",
        eventType = "PLAY_COMPLETE", listenDurationMs = 60_000, timestamp = 100,
    )

    @Test fun identicalListensAreRestoredOnceEach() {
        val backup = listOf(listen.copy(id = 1), listen.copy(id = 2), listen.copy(id = 3, timestamp = 200))
        val first = RepeatRestore.missingListens(backup, emptyList())
        assertEquals(3, first.size)
        assertTrue(first.all { it.id == 0L })
        assertTrue(RepeatRestore.missingListens(backup, first.mapIndexed { i, e -> e.copy(id = 10L + i) }).isEmpty())
        // Only one of the two twins survived here: the other one comes back.
        assertEquals(1, RepeatRestore.missingListens(backup, listOf(listen.copy(id = 7), listen.copy(id = 8, timestamp = 200))).size)
    }

    @Test fun syncedListensAreLeftToTheirUniqueId() {
        val synced = listen.copy(syncEventId = "phone:4")
        assertEquals(listOf(synced), RepeatRestore.missingListens(listOf(synced.copy(id = 5)), listOf(listen.copy(id = 9))))
    }

    @Test fun twinFoldersPairOneToOneAndOthersAreUntouched() {
        val here = RepeatRestore.foldersByContent(listOf(
            LibraryFolder(8, "Mix", createdAt = 1), LibraryFolder(3, "Mix", createdAt = 1), LibraryFolder(4, "Mix", createdAt = 2),
        ))
        val wanted = LibraryFolder(0, "Mix", createdAt = 1)
        assertEquals(listOf(3L, 8L, null), List(3) { here[wanted]?.removeFirstOrNull() })
        assertEquals(4L, here[wanted.copy(createdAt = 2)]?.first())
    }
}
