package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.network.ApiCollection
import com.alananasss.kittytune.data.network.MobileApiTrack
import com.alananasss.kittytune.data.network.MobileDeltaCollectionErrors
import com.alananasss.kittytune.data.network.MobileDeltaEntityErrors
import com.alananasss.kittytune.data.network.MobileDeltaError
import com.alananasss.kittytune.data.network.MobileDeltaMeta
import com.alananasss.kittytune.data.network.MobileDeltaSyncCursor
import com.alananasss.kittytune.data.network.MobileDeltaSyncCursors
import com.alananasss.kittytune.data.network.MobileDeltaSyncRequest
import com.alananasss.kittytune.data.network.MobileDeltaSyncResponse
import com.alananasss.kittytune.data.network.MobileDeltaUpdate
import com.alananasss.kittytune.data.network.MobileDeltaUpdatedCollections
import com.alananasss.kittytune.data.network.MobileDeltaUpdatedEntities
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.google.gson.Gson
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LikesDeltaSyncTest {
    private val gson = Gson()

    private fun localTrack(id: Long, likedAt: Long = 1_700_000_000_000L, source: String = "soundcloud") = Track(
        id = id,
        title = "Track $id",
        artworkUrl = "https://example.com/$id.jpg",
        durationMs = 120_000L,
        user = User(id = 1L, username = "artist", avatarUrl = null),
        isLiked = true,
        likedAt = likedAt,
        source = source,
    )

    private fun mobileTrackJson(id: Long): MobileApiTrack = gson.fromJson(
        """
        {
          "urn": "soundcloud:tracks:$id",
          "title": "Mobile Track $id",
          "duration": 180000,
          "full_duration": 180000,
          "artwork_url": "https://example.com/$id-large.jpg",
          "user": {
            "urn": "soundcloud:users:77",
            "username": "MobileArtist"
          }
        }
        """.trimIndent(),
        MobileApiTrack::class.java,
    )

    @Test fun aRemovalOnlyTargetsTheLikeCapturedByTheRequest() = runBlocking {
        val before = localTrack(100)
        val result = LikesDeltaSync.syncWithTransport(
            deltaV2 = { MobileDeltaSyncResponse(updates = MobileDeltaUpdatedCollections(
                likes = MobileDeltaUpdatedEntities(tracks = listOf(MobileDeltaUpdate("REMOVE", "soundcloud:tracks:100", null)))
            )) },
            deltaV3 = { error("unexpected v3") }, fetchTracks = { error("unexpected hydration") },
            localTracks = listOf(before), blacklist = emptySet(), previousSyncedUserId = 42, currentUserId = 42,
        )
        assertTrue(result.canRemove(before))
        assertFalse(result.canRemove(before.copy(likedAt = before.likedAt!! + 1)))
        assertFalse(result.canRemove(before.copy())) // two rapid edits can share a millisecond
    }

    @Test
    fun noChangesReturnsZeroFetchesAndHasChangesFalse() = runBlocking {
        var fetchCalled = false
        var deltaCount = 0
        var seenSnapshotCount = -1

        val outcome = LikesDeltaSync.syncWithTransport(
            deltaV2 = { req ->
                deltaCount++
                seenSnapshotCount = req.snapshot.likes?.tracks?.size ?: 0
                MobileDeltaSyncResponse(updates = MobileDeltaUpdatedCollections())
            },
            deltaV3 = { error("v3 should not be called") },
            fetchTracks = {
                fetchCalled = true
                ApiCollection()
            },
            localTracks = listOf(localTrack(10L), localTrack(20L), localTrack(999L, source = "local")),
            blacklist = emptySet(),
            previousSyncedUserId = 42L,
            currentUserId = 42L,
        )

        assertEquals(1, deltaCount)
        assertEquals(2, seenSnapshotCount)
        assertFalse(fetchCalled)
        assertEquals(0, outcome.fetchCalls)
        assertFalse(outcome.usedPaginated)
        assertFalse(outcome.hasChanges)
    }

    @Test
    fun addUpdateRemoveAreHandledWithBlacklistAndSlimmer() = runBlocking {
        val fetchedUrns = mutableListOf<List<String>>()
        val addTs = "2026-08-10T20:37:42.886Z"
        val updateTs = "2026-09-01T12:00:00Z"

        val outcome = LikesDeltaSync.syncWithTransport(
            deltaV2 = {
                MobileDeltaSyncResponse(
                    updates = MobileDeltaUpdatedCollections(
                        likes = MobileDeltaUpdatedEntities(
                            tracks = listOf(
                                MobileDeltaUpdate("ADD", "soundcloud:tracks:100", addTs),
                                MobileDeltaUpdate("ADD", "soundcloud:tracks:555", addTs),
                                MobileDeltaUpdate("UPDATE", "soundcloud:tracks:10", updateTs),
                                MobileDeltaUpdate("REMOVE", "soundcloud:tracks:20", null),
                                MobileDeltaUpdate("ADD", "soundcloud:playlists:30", addTs),
                            )
                        )
                    )
                )
            },
            deltaV3 = { error("v3 unexpected") },
            fetchTracks = { urns ->
                fetchedUrns.add(urns)
                ApiCollection(collection = urns.map { urn ->
                    val id = urn.substringAfterLast(':').toLong()
                    mobileTrackJson(id)
                })
            },
            localTracks = listOf(localTrack(10L, likedAt = 1_000L), localTrack(20L, likedAt = 2_000L)),
            blacklist = setOf(555L),
            previousSyncedUserId = 42L,
            currentUserId = 42L,
            onSlimTrack = { t -> t.copy(genre = "slimmed") },
        )

        assertTrue(outcome.hasChanges)
        assertEquals(listOf(listOf("soundcloud:tracks:100")), fetchedUrns)
        assertEquals(1, outcome.addedTracks.size)
        val added = outcome.addedTracks.single()
        assertEquals(100L, added.id)
        assertEquals(Instant.parse(addTs).toEpochMilli(), added.likedAt)
        assertEquals("slimmed", added.genre)
        assertEquals(Instant.parse(updateTs).toEpochMilli(), outcome.updatedTimestamps[10L])
        assertEquals(setOf(20L), outcome.removedIds)
    }

    @Test
    fun fallsBackToPaginatedV3OnV2ErrorAndUsesV3DirectlyOver8000Likes() = runBlocking {
        var v2Calls = 0
        val v3Requests = mutableListOf<MobileDeltaSyncRequest>()

        val smallOutcome = LikesDeltaSync.syncWithTransport(
            deltaV2 = {
                v2Calls++
                MobileDeltaSyncResponse(
                    meta = MobileDeltaMeta(
                        errors = MobileDeltaCollectionErrors(
                            likes = MobileDeltaEntityErrors(tracks = MobileDeltaError(500, "too large"))
                        )
                    )
                )
            },
            deltaV3 = { req ->
                v3Requests.add(req)
                if (v3Requests.size == 1) {
                    MobileDeltaSyncResponse(
                        updates = MobileDeltaUpdatedCollections(
                            likes = MobileDeltaUpdatedEntities(
                                tracks = listOf(MobileDeltaUpdate("ADD", "soundcloud:tracks:888", "2026-10-01T00:00:00Z"))
                            )
                        ),
                        cursor = MobileDeltaSyncCursors(
                            tracks = MobileDeltaSyncCursor(timestamp = "2024-01-01T00:00:00.000Z")
                        ),
                    )
                } else {
                    MobileDeltaSyncResponse(updates = MobileDeltaUpdatedCollections())
                }
            },
            fetchTracks = { urns ->
                ApiCollection(collection = listOf(mobileTrackJson(urns.single().substringAfterLast(':').toLong())))
            },
            localTracks = listOf(localTrack(1L, likedAt = 1_750_000_000_000L), localTrack(2L, likedAt = 1_650_000_000_000L)),
            blacklist = emptySet(),
            previousSyncedUserId = 1L,
            currentUserId = 1L,
        )

        assertEquals(1, v2Calls)
        assertTrue(smallOutcome.usedPaginated)
        assertEquals(2, v3Requests.size)
        assertEquals(3, smallOutcome.deltaCalls)
        assertEquals(1, smallOutcome.addedTracks.size)

        var v2CalledForLarge = false
        val v3BatchSizes = mutableListOf<Int>()
        val huge = (1..8_005).map { idx ->
            localTrack(idx.toLong(), likedAt = 1_800_000_000_000L - idx * 1_000L)
        }
        val hugeOutcome = LikesDeltaSync.syncWithTransport(
            deltaV2 = {
                v2CalledForLarge = true
                MobileDeltaSyncResponse()
            },
            deltaV3 = { req ->
                v3BatchSizes.add(req.snapshot.likes?.tracks?.size ?: 0)
                MobileDeltaSyncResponse(updates = MobileDeltaUpdatedCollections())
            },
            fetchTracks = { ApiCollection() },
            localTracks = huge,
            blacklist = emptySet(),
            previousSyncedUserId = 1L,
            currentUserId = 1L,
        )

        assertFalse(v2CalledForLarge)
        assertTrue(hugeOutcome.usedPaginated)
        assertTrue(v3BatchSizes.all { it <= LikesDeltaSync.V3_BATCH_SIZE })
    }

    @Test
    fun chunksAddedTracksIn100sAndCountsMissingDeactivatedItems() = runBlocking {
        val updates = (1L..230L).map { id ->
            MobileDeltaUpdate("ADD", "soundcloud:tracks:$id", "2026-12-01T00:00:00.000Z")
        }
        val batchSizes = mutableListOf<Int>()

        val outcome = LikesDeltaSync.syncWithTransport(
            deltaV2 = {
                MobileDeltaSyncResponse(
                    updates = MobileDeltaUpdatedCollections(
                        likes = MobileDeltaUpdatedEntities(tracks = updates)
                    )
                )
            },
            deltaV3 = { error("v3 unexpected") },
            fetchTracks = { urns ->
                synchronized(batchSizes) { batchSizes.add(urns.size) }
                ApiCollection(
                    collection = urns.mapNotNull { urn ->
                        val id = urn.substringAfterLast(':').toLong()
                        if (id == 50L || id == 150L) null else mobileTrackJson(id)
                    }
                )
            },
            localTracks = emptyList(),
            blacklist = emptySet(),
            previousSyncedUserId = 1L,
            currentUserId = 1L,
        )

        assertEquals(3, outcome.fetchCalls)
        assertEquals(listOf(30, 100, 100), batchSizes.sorted())
        assertEquals(228, outcome.addedTracks.size)
        assertEquals(2, outcome.missingCount)
    }

    @Test
    fun parsesAllTimestampFormatsAndResetsBaselineOnAccountSwitch() = runBlocking {
        assertEquals(Instant.parse("2026-08-10T20:37:42.886Z").toEpochMilli(), LikesDeltaSync.parseTimestamp("2026-08-10T20:37:42.886Z"))
        assertEquals(Instant.parse("2026-08-10T20:37:42Z").toEpochMilli(), LikesDeltaSync.parseTimestamp("2026-08-10T20:37:42Z"))
        assertEquals(Instant.parse("2021-06-10T01:02:03Z").toEpochMilli(), LikesDeltaSync.parseTimestamp("2021/06/10 01:02:03 +0000"))
        assertEquals(Instant.parse("2026-12-14T15:46:49Z").toEpochMilli(), LikesDeltaSync.parseTimestamp("2026/12/14 15:46:49 +0000"))
        assertEquals("2026-08-10T20:37:42.886Z", LikesDeltaSync.formatEntityTimestamp(Instant.parse("2026-08-10T20:37:42.886Z").toEpochMilli()))

        val legacyNullSource = localTrack(9L, likedAt = 1_797_259_609_000L).copy(source = null)
        val nullSourceOutcome = LikesDeltaSync.syncWithTransport(
            deltaV2 = {
                MobileDeltaSyncResponse(
                    updates = MobileDeltaUpdatedCollections(
                        likes = MobileDeltaUpdatedEntities(
                            tracks = listOf(MobileDeltaUpdate("UPDATE", "soundcloud:tracks:9", "2026/12/14 15:46:49 +0000"))
                        )
                    )
                )
            },
            deltaV3 = { error("v3 unexpected") },
            fetchTracks = { ApiCollection() },
            localTracks = listOf(legacyNullSource),
            blacklist = emptySet(),
            previousSyncedUserId = 100L,
            currentUserId = 100L,
        )
        assertEquals(Instant.parse("2026-12-14T15:46:49Z").toEpochMilli(), nullSourceOutcome.updatedTimestamps[9L])

        var sentSize = -1
        val outcome = LikesDeltaSync.syncWithTransport(
            deltaV2 = { req ->
                sentSize = req.snapshot.likes?.tracks?.size ?: -1
                MobileDeltaSyncResponse()
            },
            deltaV3 = { error("v3 unexpected") },
            fetchTracks = { ApiCollection() },
            localTracks = listOf(localTrack(1L), localTrack(2L)),
            blacklist = emptySet(),
            previousSyncedUserId = 100L,
            currentUserId = 200L,
        )

        assertEquals(0, sentSize)
        assertFalse(outcome.baselineMatchedUser)
        assertTrue(outcome.hasChanges)
    }
}
