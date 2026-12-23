package com.alananasss.kittytune.domain

/**
 * Full artist payload returned by non-SoundCloud catalog repositories (Deezer, TIDAL, Qobuz)
 * so they render with the same redesigned [com.alananasss.kittytune.ui.profile.ArtistHero] and
 * [com.alananasss.kittytune.ui.profile.artistPageBody] as SoundCloud and Spotify artists.
 */
data class ExternalArtistProfile(
    val user: User,
    val topTracks: List<Track> = emptyList(),
    val albums: List<Playlist> = emptyList(),
    val singles: List<Playlist> = emptyList(),
    val compilations: List<Playlist> = emptyList(),
    val similarArtists: List<User> = emptyList(),
    val biography: String? = null,
    val bannerUrl: String? = null,
)
