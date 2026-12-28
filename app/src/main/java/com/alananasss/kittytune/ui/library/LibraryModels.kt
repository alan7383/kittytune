package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.R
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.data.local.LibraryFolder
import com.alananasss.kittytune.data.local.LocalArtist

enum class LibrarySource {
    SOUNDCLOUD, VK
}

sealed class LibraryItem(open val timestamp: Long, open val key: String, open val isPinned: Boolean = false) {
    data class FolderItem(
        val folder: LibraryFolder,
        val playlistCount: Int,
        val folderCount: Int,
        override val timestamp: Long = folder.createdAt,
        override val key: String = "folder_${folder.id}",
        override val isPinned: Boolean = folder.isPinned
    ) : LibraryItem(timestamp, key, isPinned)

    data class PlaylistItem(
        val playlist: Playlist,
        override val timestamp: Long,
        override val key: String = getPlaylistCanonicalKey(playlist),
        override val isPinned: Boolean = false,
        /** Stored here as one of the user's own. A copy carries no author id to tell it from. */
        val isOwn: Boolean = false,
        /** Downloaded as a whole, not only some of its tracks. */
        val isDownloaded: Boolean = false,
        /** When its songs last changed, or 0 when nobody said. */
        val updatedAt: Long = com.alananasss.kittytune.data.network.parseSoundCloudTimestampMs(playlist.lastModified),
    ) : LibraryItem(timestamp, key, isPinned)

    data class ArtistItem(
        val artist: LocalArtist,
        override val timestamp: Long,
        override val key: String = "artist_${artist.id}",
        override val isPinned: Boolean = false
    ) : LibraryItem(timestamp, key, isPinned)

    companion object {
        fun getPlaylistCanonicalKey(playlist: Playlist): String {
            val permalink = playlist.permalinkUrl
            return if (permalink != null && permalink.startsWith("vk_playlist:")) {
                permalink
            } else if (permalink != null && permalink == "vk_likes") {
                "vk_likes"
            } else if (permalink != null && permalink.startsWith("yt_radio:")) {
                // Already a route. Prefixing it again would make the same saved radio
                // get a different library key (pins/folders) than it does everywhere else.
                permalink
            } else if (playlist.urn?.startsWith("soundcloud:system-playlists:") == true) {
                "system_playlist:${playlist.urn}"
            } else {
                if (playlist.id < 0) "local_playlist:${playlist.id}" else "playlist_${playlist.id}"
            }
        }
    }
}

enum class LibraryFilter(val stringRes: Int) {
    PLAYLISTS(R.string.lib_playlists),
    ALBUMS(R.string.lib_albums),
    ARTISTS(R.string.lib_artists),
    STATIONS(R.string.lib_stations),
    UPLOADS(R.string.lib_your_uploads)
}

enum class OwnershipFilter { ALL, CREATED, LIKED }

enum class StationFilter(val stringRes: Int) {
    ALL(R.string.filter_all),
    TRACKS(R.string.profile_tab_tracks),
    ARTISTS(R.string.lib_artists)
}

enum class LibrarySortOption {
    RECENTS,
    DATE_ADDED,
    UPDATED,
    ALPHABETICAL,
    CREATOR,
    MANUAL
}

enum class UploadsSortOption(val stringRes: Int) {
    RECENTLY_ADDED(R.string.uploads_sort_recently_added),
    FIRST_ADDED(R.string.uploads_sort_first_added),
    TITLE(R.string.uploads_sort_title),
    ARTIST(R.string.uploads_sort_artist)
}

enum class UploadsPrivacyFilter(val stringRes: Int) {
    ALL(R.string.uploads_filter_all),
    PUBLIC(R.string.uploads_filter_public),
    PRIVATE(R.string.uploads_filter_private)
}
