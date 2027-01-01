package com.alananasss.kittytune.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Issue #171: playlist edits capped at SoundCloud's 500 and never lost to a concurrent edit. */
class PlaylistTrackEditsTest {

    /** An undone removal goes back to its place, whatever moved in the meantime. */
    @Test fun aTrackGoesBackWhereItWas() {
        val before = listOf(1L, 2L, 3L, 4L)
        assertEquals(before, PlaylistTrackEdits.putBack(listOf(1L, 2L, 4L), 3L, before))
        assertEquals(before, PlaylistTrackEdits.putBack(listOf(2L, 3L, 4L), 1L, before))
        assertEquals(before, PlaylistTrackEdits.putBack(listOf(1L, 2L, 3L), 4L, before))
        // The one before it left too, and another came.
        assertEquals(listOf(1L, 3L, 4L, 9L), PlaylistTrackEdits.putBack(listOf(1L, 4L, 9L), 3L, before))
        assertEquals(listOf(8L, 1L, 4L), PlaylistTrackEdits.putBack(listOf(8L, 4L), 1L, before))
        assertEquals(before, PlaylistTrackEdits.putBack(before, 3L, before))
        assertEquals(listOf(5L, 6L), PlaylistTrackEdits.putBack(listOf(5L), 6L, emptyList()))
        assertEquals(listOf(3L), PlaylistTrackEdits.putBack(emptyList(), 3L, before))
    }

    @Test fun appendFillsUpToTheLimitAndReportsTheRest() {
        val remote = (1L..499L).toList()
        val plan = PlaylistTrackEdits.planAppend(remote, listOf(1000L, 1001L, 1002L, 1003L))
        assertEquals(500, plan.trackIds.size)
        assertEquals(listOf(1000L), plan.added)
        assertEquals(listOf(1001L, 1002L, 1003L), plan.rejected)
        assertEquals(remote, plan.trackIds.take(499))
    }

    @Test fun tracksAlreadyThereAreNeitherAddedNorRejected() {
        val remote = (1L..500L).toList()
        val plan = PlaylistTrackEdits.planAppend(remote, listOf(5L, 5L, 600L))
        assertEquals(remote, plan.trackIds)
        assertEquals(emptyList<Long>(), plan.added)
        assertEquals(listOf(600L), plan.rejected)
    }

    @Test fun duplicatesAndBadIdsInTheRequestCountOnce() {
        val plan = PlaylistTrackEdits.planAppend(listOf(1L), listOf(2L, 2L, 0L, -3L, 4L))
        assertEquals(listOf(1L, 2L, 4L), plan.trackIds)
        assertEquals(listOf(2L, 4L), plan.added)
    }

    @Test fun aShortOrMissingListIsNotComplete() {
        assertFalse(PlaylistTrackEdits.isComplete(10, null))
        assertFalse(PlaylistTrackEdits.isComplete(10, List(9) { it }))
        assertTrue(PlaylistTrackEdits.isComplete(10, List(10) { it }))
        assertTrue(PlaylistTrackEdits.isComplete(null, emptyList<Long>()))
    }

    @Test fun staleRefsSkipTracksBeingAdded() {
        val stale = PlaylistTrackEdits.staleLocalRefs(listOf(1L, 2L, 3L, 4L), listOf(1L, 2L), setOf(4L))
        assertEquals(setOf(3L), stale)
    }

    /** The bug in the report: each add read the same list, and the last write erased the others. */
    @Test fun concurrentAppendsUnderTheLockAllLand() = runBlocking {
        var server = listOf<Long>()
        withContext(Dispatchers.Default) {
            (1L..20L).map { id ->
                async {
                    PlaylistTrackEdits.withPlaylistLock(42L) {
                        val read = server
                        delay(1)
                        server = PlaylistTrackEdits.planAppend(read, listOf(id)).trackIds
                    }
                }
            }.awaitAll()
        }
        assertEquals((1L..20L).toSet(), server.toSet())
    }

    @Test fun anEditInFlightBlocksReconcile() = runBlocking {
        val before = System.currentTimeMillis()
        PlaylistTrackEdits.startAdding(7L, listOf(9L))
        assertTrue(PlaylistTrackEdits.editedSince(7L, before))
        assertEquals(setOf(9L), PlaylistTrackEdits.pendingAdds(7L))
        PlaylistTrackEdits.finishAdding(7L, listOf(9L))
        assertEquals(emptySet<Long>(), PlaylistTrackEdits.pendingAdds(7L))
        assertFalse(PlaylistTrackEdits.editedSince(8L, before))
    }

    /** The 500 is SoundCloud's: likes, local files and tracks from other services are not held to it. */
    @Test fun onlySoundCloudTracksGoToSoundCloud() {
        assertTrue(PlaylistTrackEdits.isSoundCloudTrack(123L, null))
        assertTrue(PlaylistTrackEdits.isSoundCloudTrack(123L, "soundcloud"))
        assertFalse(PlaylistTrackEdits.isSoundCloudTrack(123L, "deezer"))
        assertFalse(PlaylistTrackEdits.isSoundCloudTrack(123L, "youtube"))
        assertFalse(PlaylistTrackEdits.isSoundCloudTrack(-5L, "local"))
    }
}
