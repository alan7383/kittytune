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
        /** Its id in the library, for [songsChanged]. */
        val stableId: Long = 0L,
        val playlistLikes: Int? = null,
        val playlistReposts: Int? = null,
        val playlistUpdated: String? = null,
        val playlistCountdown: Long? = null,
    )

    private const val FRESH_MS = 5 * 60_000L
    private val cache = BoundedCache<String, Snapshot>(32)
    private val changedAt = java.util.concurrent.ConcurrentHashMap<Long, Long>()

    /**
     * Songs were added to, removed from or moved in the playlist [stableId]: what was read before still shows at once
     * but is read again. A song just added used to be missing for five minutes.
     */
    fun songsChanged(stableId: Long) { changedAt[stableId] = System.currentTimeMillis() }

    fun isCacheableId(playlistId: String): Boolean =
        playlistId !in setOf("likes", "downloads", "local_files") && !playlistId.startsWith("yt_radio:")

    fun get(playlistId: String): Snapshot? =
        if (isCacheableId(playlistId)) cache[playlistId] else null

    fun isFresh(snapshot: Snapshot, nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs - snapshot.fetchedAtMs < FRESH_MS && snapshot.fetchedAtMs > (changedAt[snapshot.stableId] ?: 0L)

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
