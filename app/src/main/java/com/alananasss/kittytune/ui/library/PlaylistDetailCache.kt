package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.core.BoundedCache
import com.alananasss.kittytune.data.spotify.SpotifyArtistRef
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User

/**
 * In-memory snapshot cache of recently viewed albums and playlists so navigating away and back
 * shows the list immediately without flashing the shimmer or re-fetching every time (#12).
 */
internal object PlaylistDetailCache {

    data class Snapshot(
        val playlistTitle: String,
        val playlistCover: String?,
        val playlistUser: User?,
        val playlistArtists: List<SpotifyArtistRef>,
        val isAlbum: Boolean,
        val isUserCreated: Boolean,
        val isLocalPlaylist: Boolean,
        val playlistSharing: String?,
        val playlistDescription: String?,
        val playlistGenre: String?,
        val playlistTagList: String?,
        val playlistSetType: String?,
        val playlistReleaseDate: String?,
        val playlistPermalink: String?,
        val playlistPermalinkUrl: String?,
        val playlistUrn: String?,
        val playlistDurationMs: Long?,
        val tracks: List<Track>,
        val fetchedAtMs: Long = System.currentTimeMillis(),
    )

    private const val FRESH_MS = 5 * 60_000L
    private val cache = BoundedCache<String, Snapshot>(32)

    fun isCacheableId(playlistId: String): Boolean =
        playlistId !in setOf("likes", "downloads", "local_files") && !playlistId.startsWith("yt_radio:")

    fun get(playlistId: String): Snapshot? =
        if (isCacheableId(playlistId)) cache[playlistId] else null

    fun isFresh(snapshot: Snapshot, nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs - snapshot.fetchedAtMs < FRESH_MS

    fun put(playlistId: String, snapshot: Snapshot) {
        if (!isCacheableId(playlistId) || snapshot.tracks.isEmpty()) return
        cache[playlistId] = snapshot
    }

    fun invalidate(playlistId: String) {
        cache.remove(playlistId)
    }

    fun clear() {
        cache.clear()
    }
}
