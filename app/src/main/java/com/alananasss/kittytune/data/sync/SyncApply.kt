package com.alananasss.kittytune.data.sync

import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.data.ListeningStatsRepository
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.ListeningStatsEvent
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Projects durable sync events into the local statistics and library. */
object SyncApply {
    private val gson = Gson()
    private val gate = Mutex()

    internal suspend fun <T> withListenGate(block: suspend () -> T): T = gate.withLock { block() }

    // Retry from the journal if the process stopped or an insert failed after the events landed.
    private var needsListenReplay = true
    private val likesReplay = SyncProjectionReplay()
    private val playlistsReplay = SyncProjectionReplay()

    suspend fun mergeAndApply(incoming: List<SyncEvent>): List<SyncEvent> = gate.withLock {
        check(!SyncLog.sessionPaused) { "Sync session is suspended" }
        val events = SyncLog.merge(incoming)
        if (needsListenReplay) recoverListens() else projectListens(events)
        if (events.any { it.kind == SyncKinds.LIKE || it.kind == SyncKinds.PLAYLIST_LIKE }) likesReplay.invalidate()
        // Failure must reach the caller; a duplicate retry still replays the durable journal.
        // Keep the journal and its receipt ranges durable even when this device has
        // paused favorite projection. Do not acknowledge a pending projection as done.
        likesReplay.apply(enabled = PlayerPreferences().getSyncLikesEnabled()) { SyncLikes.reconcile() }
        if (events.any { it.kind == SyncKinds.PLAYLIST }) playlistsReplay.invalidate()
        playlistsReplay.apply(enabled = SyncPlaylists.enabled) { SyncPlaylists.project() }
        events
    }

    /** Apply already-received favorite changes on opt-in even if the next exchange is empty. */
    suspend fun replayFavorites() = withContext(Dispatchers.IO) {
        gate.withLock {
            if (SyncLog.sessionPaused || SyncPeers.isEmpty() || !PlayerPreferences().getSyncLikesEnabled()) return@withLock
            likesReplay.invalidate()
            likesReplay.apply { SyncLikes.reconcile() }
        }
    }

    /** Same for the playlists, and for a device that has just signed in: what it must show may have changed. */
    suspend fun replayPlaylists() = withContext(Dispatchers.IO) {
        gate.withLock {
            if (SyncLog.sessionPaused || SyncPeers.isEmpty() || !SyncPlaylists.enabled) return@withLock
            playlistsReplay.invalidate()
            playlistsReplay.apply { SyncPlaylists.project() }
        }
    }

    /** Rebuilds missing rows. Replaying an existing event leaves its statistics unchanged. */
    suspend fun reconcile(): Int = withContext(Dispatchers.IO) {
        if (SyncLog.sessionPaused) return@withContext 0
        val restored = gate.withLock {
            needsListenReplay = true
            recoverListens()
        }
        val likes = gate.withLock {
            if (SyncPeers.isEmpty() || !PlayerPreferences().getSyncLikesEnabled()) 0
            else runCatching { SyncLikes.reconcile() }.getOrDefault(0)
        }
        runCatching { replayPlaylists() }
        restored + likes
    }

    private suspend fun recoverListens(): Int {
        needsListenReplay = true
        val dao = AppDatabase.getDatabase(KittyTuneApp.instance).downloadDao()
        var inserted = 0
        // Stay below SQLite's bind limit. A count alone cannot detect holes in the middle.
        for (page in SyncLog.listenIds().chunked(500)) {
            val present = dao.storedListenIds(page).toHashSet()
            val missing = page.filterNot(present::contains)
            if (missing.isNotEmpty()) inserted += insertListens(SyncLog.listens(missing))
        }
        needsListenReplay = false
        return inserted
    }

    private suspend fun projectListens(events: List<SyncEvent>): Int {
        needsListenReplay = true
        val count = insertListens(events)
        needsListenReplay = false
        return count
    }

    private suspend fun insertListens(events: List<SyncEvent>): Int {
        val rows = events.mapNotNull { event -> if (event.kind == SyncKinds.LISTEN) toRow(event) else null }
        val inserted = if (rows.isEmpty()) 0 else withContext(NonCancellable) {
            val dao = AppDatabase.getDatabase(KittyTuneApp.instance).downloadDao()
            val count = dao.insertStatsEvents(rows).count { it >= 0 }
            if (count > 0) ListeningStatsRepository.onStatsChanged()
            count
        }
        return inserted
    }

    private fun toRow(event: SyncEvent): ListeningStatsEvent? {
        val payload = runCatching {
            gson.fromJson(event.payload, ListenPayload::class.java)
        }.getOrNull() ?: return null
        if (payload.eventType.isNullOrEmpty() || payload.listenDurationMs < 0) return null

        return ListeningStatsEvent(
            trackId = payload.trackId,
            trackTitle = payload.trackTitle.orEmpty(),
            artistName = payload.artistName.orEmpty(),
            artistId = payload.artistId,
            artistPermalink = payload.artistPermalink,
            artistAvatarUrl = payload.artistAvatarUrl,
            // The column is not nullable; the other device may have had none.
            artworkUrl = payload.artworkUrl.orEmpty(),
            source = payload.source.orEmpty(),
            eventType = payload.eventType,
            listenDurationMs = payload.listenDurationMs,
            trackDurationMs = payload.trackDurationMs,
            // The other device's clock, not ours: a listen belongs to the moment it happened, which is what
            // puts it in the same week on both devices.
            timestamp = event.timestampMs,
            furthestPositionMs = payload.furthestPositionMs,
            genre = payload.genre,
            // What makes this insert idempotent at the database level rather than at ours.
            syncEventId = event.id,
        )
    }
}
