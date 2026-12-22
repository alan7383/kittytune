package com.alananasss.kittytune

import com.alananasss.kittytune.audio.TrackTrim
import com.alananasss.kittytune.audio.TrimMode
import com.alananasss.kittytune.audio.TrimSegment
import com.alananasss.kittytune.data.LyricsMatcher
import com.alananasss.kittytune.data.YoutubeFallbackMatcher
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.library.PlaylistDetailCache
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import com.alananasss.kittytune.ui.player.lyrics.LyricWord
import com.alananasss.kittytune.ui.player.lyrics.LyricsUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Lot1AndroidRegressionTest {

    @Test
    fun trimRemovesCutLyricLinesAndWords() {
        val trim = TrackTrim.of(TrimMode.CUT, listOf(TrimSegment(10_000L, 30_000L)))
        val lines = listOf(
            LyricLine(text = "Intro line", startTime = 2_000L, endTime = 6_000L),
            LyricLine(text = "Cut middle", startTime = 12_000L, endTime = 20_000L),
            LyricLine(
                text = "Before After",
                startTime = 28_000L,
                endTime = 34_000L,
                words = listOf(
                    LyricWord("Before ", 28_000L, 29_500L),
                    LyricWord("After", 30_200L, 33_500L),
                ),
            ),
            LyricLine(text = "Next valid line", startTime = 35_000L, endTime = 40_000L),
        )

        val filtered = LyricsUtils.filterLyricsForTrim(lines, trim, fallbackDurationMs = 60_000L)

        assertEquals(listOf("Intro line", "After", "Next valid line"), filtered.map { it.text })
        assertEquals(30_200L, filtered[1].startTime)
    }

    @Test
    fun multiArtistLyricsQueryAndArtistMatching() {
        val rawArtist = "9mice Егор Крид тёмный принц madk1d"
        val variants = LyricsMatcher.queryVariants("Jealous $rawArtist", "Jealous")
        assertTrue(variants.contains("Jealous 9mice"))

        val target = LyricsMatcher.Target(
            title = "Jealous",
            artist = rawArtist,
            durationMs = 180_000L,
        )
        assertTrue(LyricsMatcher.artistSimilarity("9mice", target) >= 0.99f)
        assertTrue(LyricsMatcher.isAcceptable("Jealous", "9mice", target))
    }

    @Test
    fun shortTitleMatchesLeadingSubtitleExtension() {
        val recording = YoutubeFallbackMatcher.Recording(
            title = "OD1NOKO",
            artist = "ArtistX",
            durationSec = 135L,
        )
        val matched = YoutubeFallbackMatcher.match(
            recording,
            listOf(
                YoutubeFallbackMatcher.Candidate(
                    id = "yt1",
                    title = "OD1NOKO FREESTYLE",
                    artists = listOf("ArtistX"),
                    durationSec = 136L,
                )
            ),
        )
        assertNotNull(matched)
        assertEquals("yt1", matched?.id)
    }

    @Test
    fun playlistDetailCacheStoresAndInvalidates() {
        val key = "test_android_pl_lot1"
        val tracks = listOf(
            Track(
                id = 42L,
                title = "Sample",
                artworkUrl = null,
                durationMs = 120_000L,
                user = null,
                permalinkUrl = "https://soundcloud.com/a/b",
            )
        )
        PlaylistDetailCache.put(
            key,
            PlaylistDetailCache.Snapshot(
                playlistTitle = "My Playlist",
                playlistCover = null,
                playlistUser = null,
                playlistArtists = emptyList(),
                isAlbum = false,
                isUserCreated = true,
                isLocalPlaylist = false,
                playlistSharing = null,
                playlistDescription = null,
                playlistGenre = null,
                playlistTagList = null,
                playlistSetType = null,
                playlistReleaseDate = null,
                playlistPermalink = null,
                playlistPermalinkUrl = null,
                playlistUrn = null,
                playlistDurationMs = 120_000L,
                tracks = tracks,
            ),
        )
        val hit = PlaylistDetailCache.get(key)
        assertNotNull(hit)
        assertTrue(PlaylistDetailCache.isFresh(hit!!))
        assertEquals("My Playlist", hit.playlistTitle)
        assertFalse(hit.tracks.isEmpty())

        // A song added to it: what was read before is no longer good enough, what is read after is.
        val listed = hit.copy(stableId = 987_654L, fetchedAtMs = System.currentTimeMillis() - 1_000L)
        assertTrue(PlaylistDetailCache.isFresh(listed))
        PlaylistDetailCache.songsChanged(987_654L)
        assertFalse(PlaylistDetailCache.isFresh(listed))
        assertTrue(PlaylistDetailCache.isFresh(listed.copy(fetchedAtMs = System.currentTimeMillis() + 1L)))
        assertTrue("another playlist is untouched", PlaylistDetailCache.isFresh(hit))

        PlaylistDetailCache.invalidate(key)
        assertNull(PlaylistDetailCache.get(key))
    }
}
