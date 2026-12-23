package com.alananasss.kittytune.ui.profile

import com.alananasss.kittytune.domain.Playlist

/** Where opening [playlist] leads: its catalogue's own page, or the SoundCloud one. */
internal fun externalCollectionDestination(playlist: Playlist, isPlaylistFallback: Boolean = false): String {
    val rawUrn = playlist.urn
    return when {
        rawUrn != null && (
            rawUrn.startsWith("spotify:") ||
                rawUrn.startsWith("deezer:") ||
                rawUrn.startsWith("tidal:") ||
                rawUrn.startsWith("qobuz:") ||
                rawUrn.startsWith("vk:")
            ) -> rawUrn
        !playlist.permalink.isNullOrBlank() && playlist.permalinkUrl?.contains("spotify") == true ->
            if (isPlaylistFallback) "spotify_playlist:${playlist.permalink}" else "spotify_album:${playlist.permalink}"
        else -> playlist.id.toString()
    }
}
