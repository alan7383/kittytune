package com.alananasss.kittytune.data.ytmusic

import android.content.Context
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.HistoryItem
import com.alananasss.kittytune.data.youtube.toTrack
import com.zionhuang.innertube.YouTube
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs

/**
 * Syncs the app's local library with the logged-in YouTube Music account: [YtmSync] does the two-way parts,
 * the listening history is only read. Safe to run again: ids are derived from the YouTube ids.
 */
object YtmImporter {
    enum class Step { LIKES, PLAYLISTS, ARTISTS, HISTORY }

    data class Summary(val likes: Int, val playlists: Int, val artists: Int, val history: Int)

    /** Negative so an imported entry can never collide with a SoundCloud id. */
    internal fun localId(key: String) = -(abs(key.hashCode().toLong()) + 1)

    /** Full sync, one at a time: likes, playlists and artists both ways, then the history. */
    suspend fun import(context: Context, onStep: (Step) -> Unit): Summary =
        YtmSync.mutex.withLock { doImport(context, onStep).also { YtmSession.markSynced(context) } }

    private suspend fun doImport(context: Context, onStep: (Step) -> Unit): Summary {
        val dao = AppDatabase.getDatabase(context).downloadDao()
        val now = System.currentTimeMillis()

        onStep(Step.LIKES)
        val likes = YtmSync.syncLikes(context)

        onStep(Step.PLAYLISTS)
        val playlists = YtmSync.syncPlaylists(context)

        onStep(Step.ARTISTS)
        val artists = YtmSync.syncArtists(context)

        onStep(Step.HISTORY)
        val history = YouTube.history().getOrThrow()
        // IfMissing: auto-sync re-runs this on every resume, and REPLACE would stamp the whole YouTube history
        // as "just played", burying what was actually played in the app.
        dao.insertHistoryListIfMissing(history.mapIndexed { i, s ->
            val t = s.toTrack()
            HistoryItem(
                id = "track:${t.id}",
                numericId = t.id,
                title = s.title,
                subtitle = t.user?.username ?: "YouTube",
                imageUrl = s.thumbnail,
                type = "TRACK",
                timestamp = now - i * 1000L,
                source = "youtube",
                originalUrl = t.permalinkUrl
            )
        })

        return Summary(likes, playlists, artists, history.size)
    }
}
