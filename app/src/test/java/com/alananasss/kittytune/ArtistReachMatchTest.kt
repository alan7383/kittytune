package com.alananasss.kittytune

import com.alananasss.kittytune.data.artist.ArtistReach
import com.alananasss.kittytune.data.spotify.SpotifyArtist
import com.alananasss.kittytune.data.spotify.SpotifyTrack
import com.alananasss.kittytune.domain.User
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A streaming profile found by name stands for a SoundCloud account only when it is the same artist. */
class ArtistReachMatchTest {

    private val ginius = ArtistReach.Profile(
        spotifyId = "x", name = "ginius", monthlyListeners = 2469, followers = null, avatarUrl = null,
        headerImageUrl = "banner", biography = "Georgina Baker...", isVerified = true,
        details = SpotifyArtist(
            id = "x", name = "ginius", verified = true,
            topTracks = listOf(SpotifyTrack(id = "t", name = "Lovers Rock", durationMs = 1, artists = emptyList())),
        ),
    )

    private fun account(permalink: String, verified: Boolean = false) =
        User(id = 326578221, username = "ginius", avatarUrl = null, permalink = permalink, verified = verified)

    @Test
    fun homonymWithOtherSongsIsRejected() {
        val titles = listOf("ТВЖ и Барбитурный - Работа", "Трагедия Всей Жизни (ТВЖ), Барбитурный - Сон")
        assertFalse(ArtistReach.belongsTo(ginius, account("user-782294461"), titles))
        assertFalse(ArtistReach.plausibleFor(account("user-782294461")))
    }

    @Test
    fun sharedSongOrVerificationIsAccepted() {
        assertTrue(ArtistReach.belongsTo(ginius, account("ginius"), listOf("ginius - Lovers Rock (Live)")))
        assertTrue(ArtistReach.belongsTo(ginius, account("ginius", verified = true), emptyList()))
        assertTrue(ArtistReach.plausibleFor(account("ginius")))
    }
}
class ArtistClipsOwnSongsTest {
    private fun clip(title: String) = com.alananasss.kittytune.data.artist.Clip(
        url = title, title = title, uploader = "ginius", thumbnailUrl = null, durationSec = 180, viewCount = 0,
    )

    @Test
    fun homonymsVideosAreDroppedOwnSongsKept() {
        val clips = listOf(clip("ginius - Woman [Official Video]"), clip("ginius - Feels Like Magic [Official Video]"))
        val russian = listOf("ТВЖ и Барбитурный - Работа", "Sasha Skul ft. T1hone - Половозрелая (Remix)")
        org.junit.Assert.assertTrue(com.alananasss.kittytune.data.artist.ArtistClips.ofOwnSongs(clips, russian).isEmpty())
        val own = listOf("Feels Like Magic")
        org.junit.Assert.assertEquals(1, com.alananasss.kittytune.data.artist.ArtistClips.ofOwnSongs(clips, own).size)
    }
}
