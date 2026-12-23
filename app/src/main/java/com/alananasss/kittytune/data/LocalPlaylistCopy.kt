package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.local.ExternalPlaylists
import com.alananasss.kittytune.data.local.LocalPlaylist
import com.alananasss.kittytune.domain.Playlist

/**
 * Which playlists this device keeps in its own database.
 *
 * Liking a playlist is a link on the SoundCloud account, not a reason to copy it: the copy went stale, hid the real
 * playlist in the library, and passed for one of the user's own. A copy is kept only of what SoundCloud cannot give
 * back: the user's playlists, downloads, a cover chosen here, lists from other services, and everything a guest likes,
 * who has no account to hold it.
 */
object LocalPlaylistCopy {
    fun isOnSoundCloud(id: Long, permalinkUrl: String?, urn: String? = null): Boolean =
        id > 0 && !ExternalPlaylists.isExternalPermalink(permalinkUrl) &&
            (urn.isNullOrBlank() || urn.startsWith("soundcloud:"))

    /** Whether liking [playlist] needs no copy here, given the one [existing] already. */
    fun isNeedlessForLike(playlist: Playlist, existing: LocalPlaylist?, isGuest: Boolean): Boolean =
        !isGuest && isOnSoundCloud(playlist.id, playlist.permalinkUrl, playlist.urn) &&
            (existing == null || isNeedless(existing, isGuest))

    fun isNeedless(local: LocalPlaylist, isGuest: Boolean): Boolean =
        !isGuest && isOnSoundCloud(local.id, local.permalinkUrl) &&
            !local.isUserCreated && !local.isDownloaded && local.localCoverPath.isNullOrEmpty()
}
