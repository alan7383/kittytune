package com.alananasss.kittytune.ui.home

import com.alananasss.kittytune.domain.Format
import com.alananasss.kittytune.domain.Media
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.StreamItem
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.Transcoding
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.profile.ArtistRelease
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistReleasesCacheTest {

    private fun artist(id: Long, name: String = "Artist $id") = User(
        id = id,
        username = name,
        avatarUrl = "https://example.com/$id.jpg",
    )

    private fun track(
        id: Long,
        artist: User,
        createdAt: String = "2026-12-10T10:00:00Z",
        withMedia: Boolean = true,
    ) = Track(
        id = id,
        title = "Track $id",
        artworkUrl = "https://example.com/t$id-large.jpg",
        durationMs = 180_000L,
        user = artist,
        media = if (withMedia) {
            Media(
                listOf(
                    Transcoding(
                        url = "https://api-v2.soundcloud.com/media/$id/stream/hls",
                        preset = "aac_160k",
                        format = Format(protocol = "hls", mimeType = "audio/mp4"),
                    )
                )
            )
        } else {
            null
        },
        createdAt = createdAt,
    )

    private fun album(
        id: Long,
        artist: User,
        createdAt: String = "2026-12-09T10:00:00Z",
    ) = Playlist(
        id = id,
        title = "Album $id",
        artworkUrl = "https://example.com/p$id-large.jpg",
        calculatedArtworkUrl = null,
        trackCount = 4,
        user = artist,
        isAlbum = true,
        createdAt = createdAt,
    )

    @Test
    fun toSnapshotStripsMediaAndCapsPerTargetAndRoundTrips() {
        val u1 = artist(101L)
        val songs = (1..20).map { i ->
            ArtistRelease.Song(
                track(id = i.toLong(), artist = u1, createdAt = "2026-12-${10 + (i % 10)}T00:00:00Z")
            )
        }
        val entries = mapOf("sc:101" to ArtistReleasesCache.Entry(fetchedAtMs = 123_456L, releases = songs))

        val snapshot = ArtistReleasesCache.toSnapshot(entries)
        val persisted = snapshot.byTargetKey.getValue("sc:101")
        assertEquals(ArtistReleasesCache.MAX_CACHED_RELEASES_PER_TARGET, persisted.songs.size)
        assertTrue(persisted.songs.all { it.media == null })

        val restored = ArtistReleasesCache.fromSnapshot(snapshot)
        assertEquals(123_456L, restored.getValue("sc:101").fetchedAtMs)
        assertEquals(ArtistReleasesCache.MAX_CACHED_RELEASES_PER_TARGET, restored.getValue("sc:101").releases.size)

        val entriesWithAlbum = entries + (
            "sc:102" to ArtistReleasesCache.Entry(
                fetchedAtMs = 789_000L,
                releases = listOf(ArtistRelease.Record(album(55L, u1)), ArtistRelease.Song(track(99L, u1))),
            )
        )
        val json = ArtistReleasesCache.serializeSnapshot(entriesWithAlbum)
        val decoded = ArtistReleasesCache.deserializeSnapshot(json)
        assertEquals(789_000L, decoded.getValue("sc:102").fetchedAtMs)
        assertEquals(2, decoded.getValue("sc:102").releases.size)
    }

    @Test
    fun mergeStreamItemsAddsOriginalUploadsAndIgnoresRepostsAndForeignArtists() {
        val followed = artist(10L, "Followed")
        val outsider = artist(99L, "Outsider")
        val existingTrack = track(1L, followed, createdAt = "2026-12-01T10:00:00Z", withMedia = false)

        val entries = mutableMapOf(
            "sc:10" to ArtistReleasesCache.Entry(
                fetchedAtMs = 5_000L,
                releases = listOf(ArtistRelease.Song(existingTrack)),
            )
        )

        val newTrack = track(2L, followed, createdAt = "2026-12-12T10:00:00Z")
        val repostTrack = track(3L, outsider, createdAt = "2026-12-13T10:00:00Z")
        val newAlbum = album(20L, followed, createdAt = "2026-12-11T10:00:00Z")

        val newlyDiscoveredFollowed = artist(20L, "NewFollowed")
        val streamTrack = track(4L, newlyDiscoveredFollowed, createdAt = "2026-12-12T12:00:00Z")

        val stream = listOf(
            StreamItem(type = "track", track = newTrack, playlist = null, user = followed, createdAt = newTrack.createdAt),
            StreamItem(type = "track-repost", track = repostTrack, playlist = null, user = followed, createdAt = repostTrack.createdAt),
            StreamItem(type = "playlist", track = null, playlist = newAlbum, user = followed, createdAt = newAlbum.createdAt),
            StreamItem(type = "track", track = streamTrack, playlist = null, user = newlyDiscoveredFollowed, createdAt = streamTrack.createdAt),
        )

        val changed = ArtistReleasesCache.mergeStreamItems(
            streamItems = stream,
            knownSoundCloudIds = setOf(10L, 20L),
            entries = entries,
            today = LocalDate.of(2026, 12, 14),
            nowMs = 99_000L,
        )

        assertTrue(changed)
        val sc10 = entries.getValue("sc:10")
        assertEquals(5_000L, sc10.fetchedAtMs)
        assertEquals(listOf("track:soundcloud:2", "album:20", "track:soundcloud:1"), sc10.releases.map { it.key })

        val sc20 = entries.getValue("sc:20")
        assertEquals(0L, sc20.fetchedAtMs)
        assertEquals(listOf("track:soundcloud:4"), sc20.releases.map { it.key })
        assertNull(entries["sc:99"])

        val secondRunChanged = ArtistReleasesCache.mergeStreamItems(
            streamItems = stream,
            knownSoundCloudIds = setOf(10L, 20L),
            entries = entries,
            today = LocalDate.of(2026, 12, 14),
            nowMs = 100_000L,
        )
        assertFalse(secondRunChanged)
    }
}
