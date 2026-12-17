package com.alananasss.kittytune.data.sync

import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import android.content.Context
import android.util.Log
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.domain.Track
import com.google.gson.Gson

/**
 * Favourites, kept the same on every paired device (issue #33).
 */
object SyncLikes {

    private val gson = Gson()
    private val prefs by lazy {
        KittyTuneApp.instance.getSharedPreferences("sync_state", Context.MODE_PRIVATE)
    }

    private val playlistGate = kotlinx.coroutines.sync.Mutex()
    private val playlistWriter = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO.limitedParallelism(1))
    private suspend fun playlistInfo(id: Long): SyncPlaylistInfo? {
        val row = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(com.alananasss.kittytune.KittyTuneApp.instance).downloadDao().getPlaylist(id) ?: return null
        val link = row.permalinkUrl ?: return null
        if (row.isUserCreated) return null // A local playlist needs its contents, not a hollow placeholder.
        return SyncPlaylistInfo(row.title, row.artist, row.artworkUrl.takeIf { it.startsWith("https://") }.orEmpty(), link, row.trackCount, row.isAlbum).takeIf { it.usable() }
    }
    private suspend fun importPlaylist(id: Long, info: SyncPlaylistInfo) {
        if (!info.usable()) return
        com.alananasss.kittytune.data.local.AppDatabase.getDatabase(com.alananasss.kittytune.KittyTuneApp.instance).downloadDao().insertSyncedPlaylistIfMissing(com.alananasss.kittytune.data.local.LocalPlaylist(
            id=id, title=info.title, artist=info.artist.orEmpty(), artworkUrl=info.artworkUrl.orEmpty(),
            trackCount=info.trackCount.coerceAtLeast(0), permalinkUrl=info.permalinkUrl, isAlbum=info.isAlbum))
    }

    /** What the log says about one track, once every event about it has been taken into account. */
    private data class Resolved(val liked: Boolean, val atMs: Long, val track: Track?, val source: String?)

    private val writes = com.alananasss.kittytune.data.LikeJournalQueue(
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    )

    internal fun discardPendingLikes() = writes.invalidate()

    fun record(trackId: Long, liked: Boolean, track: Track?) {
        val atMs = System.currentTimeMillis()
        writes.enqueue {
            runCatching {
                SyncLog.append(
                    kind = SyncKinds.LIKE,
                    payload = LikePayload(
                        trackId = trackId,
                        liked = liked,
                        atMs = atMs,
                        track = track?.takeIf { liked },
                        source = track?.source,
                    ),
                    timestampMs = atMs,
                )
            }.onFailure { Log.w("SyncLikes", "could not record like for $trackId", it) }
            SyncScheduler.requestSync("like changed")
        }
    }

    fun recordBulk(tracks: List<Track>, atMs: Long) {
        if (tracks.isEmpty()) return
        val snapshot = tracks.toList()
        writes.enqueue {
            snapshot.forEachLikeBatch { batch ->
                runCatching {
                    SyncLog.appendBatch(batch.map { track ->
                        SyncLog.BatchItem(
                            kind = SyncKinds.LIKE,
                            payload = LikePayload(
                                trackId = track.id,
                                liked = true,
                                atMs = atMs,
                                track = track,
                                source = track.source,
                            ),
                            timestampMs = atMs,
                        )
                    })
                }.onFailure { Log.w("SyncLikes", "Could not journal bulk likes", it) }
            }
            SyncScheduler.requestSync("bulk likes")
        }
    }

    /** The same, for a playlist. */
    fun recordPlaylist(playlistId: Long, liked: Boolean, permalinkUrl: String?, urn: String?) {
        val actionAt = System.currentTimeMillis()
        playlistWriter.launch { playlistGate.withLock {
        val descriptor = if (liked) playlistInfo(playlistId) else null
        runCatching {
            SyncLog.append(
                kind = SyncKinds.PLAYLIST_LIKE,
                payload = PlaylistLikePayload(
                    playlistId = playlistId,
                    liked = liked,
                    atMs = actionAt,
                    info = descriptor,
                    permalinkUrl = permalinkUrl,
                    urn = urn,
                ),
            )
        }.onFailure { Log.w("SyncLikes", "could not record playlist like: ${it.message}") }
        SyncScheduler.requestSync("playlist like changed")
        } }
    }

    private val seedGate = kotlinx.coroutines.sync.Mutex()

    /**
     * Gives every like already in the library an event of its own, once per track.
     */
    suspend fun seedAllMissing() {
        seedGate.withLock {
            drainSyncSeedBatches { seedMissing() }
            drainSyncSeedBatches { seedMissingPlaylistsLocked() }
        }
    }

    fun seedMissing(): Int {
        val known = likeEventsByTrack().keys
        val library = runCatching { LikeRepository.likedTracks.value }.getOrDefault(emptyList())
        val missing = library.filter { it.id !in known }
        if (missing.isEmpty()) return 0

        val batch = missing.take(MAX_SEED_PER_PASS)
        val now = System.currentTimeMillis()
        val items = batch.map { track ->
            val atMs = historicalSyncTime(track.likedAt, now)
            SyncLog.BatchItem(
                kind = SyncKinds.LIKE,
                payload = LikePayload(
                    trackId = track.id,
                    liked = true,
                    atMs = atMs,
                    track = track,
                    source = track.source,
                ),
                timestampMs = atMs,
            )
        }
        val added = runCatching { SyncLog.appendBatch(items).size }.getOrDefault(0)
        if (added > 0) {
            Log.i("SyncLikes", "seeded $added existing likes into the sync log (${missing.size - added} left)")
            SyncScheduler.requestSync("likes seeded")
        }
        return added
    }

    /** The same for playlist likes. */
    suspend fun seedMissingPlaylists(): Int = seedGate.withLock { seedMissingPlaylistsLocked() }

    private suspend fun seedMissingPlaylistsLocked(): Int {
        val known = playlistEventsById()
        val resolved = resolvePlaylists()
        val library = runCatching { LikeRepository.likedPlaylists.value }.getOrDefault(emptySet())
        val missing = library.filter { id -> id !in known || (
            resolved[id]?.liked == true && known[id].orEmpty().none { it.info?.usable() == true } && playlistInfo(id) != null)
        }
        if (missing.isEmpty()) return 0
        val now = System.currentTimeMillis()
        val items = missing.take(MAX_SEED_PER_PASS).map { id ->
            val backfill = id in known
            SyncLog.BatchItem(
                kind = SyncKinds.PLAYLIST_LIKE,
                payload = PlaylistLikePayload(
                    playlistId = id,
                    liked = true,
                    atMs = resolved[id]?.atMs ?: 0L,
                    info = playlistInfo(id),
                ),
                timestampMs = if (backfill) now else 0L,
            )
        }
        val added = runCatching { SyncLog.appendBatch(items).size }.getOrDefault(0)
        if (added > 0) SyncScheduler.requestSync("playlist likes seeded")
        return added
    }

    /**
     * Makes the library agree with the log, and returns how many tracks it had to change.
     */
    suspend fun reconcile(): Int {
        var changed = 0
        val present = runCatching { LikeRepository.likedTrackIds() }.getOrDefault(emptySet())

        val localTracks = LikeRepository.likedTracks.value
        val localTimes = localTracks.associate { it.id to it.likedAt }
        val localProviders = localTracks.associate { it.id to it.source }
        val toAdd = ArrayList<Pair<Track, Long>>()
        val toRemove = HashSet<Long>()

        for ((trackId, resolved) in resolveTracks()) {
            val isPresent = trackId in present
            if (isPresent && !syncProviderMatches(localProviders[trackId] ?: "soundcloud", resolved.source ?: if (canonicalSyncProvider(localProviders[trackId] ?: "soundcloud") == "soundcloud") "soundcloud" else null)) continue
            when {
                resolved.liked && syncLikeNeedsRefresh(isPresent, localTimes[trackId], resolved.atMs) -> {
                    val track = resolved.track ?: continue
                    toAdd.add(track to resolved.atMs)
                }

                !resolved.liked && isPresent -> {
                    toRemove.add(trackId)
                }
            }
        }

        if (toAdd.isNotEmpty()) {
            LikeRepository.applyRemoteLikesBatch(toAdd)
            changed += toAdd.size
        }
        if (toRemove.isNotEmpty()) {
            LikeRepository.applyRemoteUnlikesBatch(toRemove)
            changed += toRemove.size
        }

        val likedPlaylists = runCatching { LikeRepository.likedPlaylists.value }.getOrDefault(emptySet())
        val existingPlaylists = runCatching {
            com.alananasss.kittytune.data.local.AppDatabase.getDatabase(KittyTuneApp.instance)
                .downloadDao().getAllPlaylistIdsSync().toHashSet()
        }.getOrDefault(emptySet())
        for ((playlistId, resolved) in resolvePlaylists()) {
            if (resolved.liked && playlistId !in existingPlaylists) {
                resolved.info?.let { importPlaylist(playlistId, it) }
            }
            val isPresent = playlistId in likedPlaylists
            if (resolved.liked != isPresent) {
                LikeRepository.applyRemotePlaylistLike(
                    playlistId = playlistId,
                    liked = resolved.liked,
                    permalinkUrl = resolved.permalinkUrl,
                    urn = resolved.urn,
                )
                changed++
            }
        }

        if (changed > 0) Log.i("SyncLikes", "reconciled $changed favourites against the sync log")
        return changed
    }

    fun likeEventCount(): Int = runCatching {
        SyncLog.countKinds(setOf(SyncKinds.LIKE, SyncKinds.PLAYLIST_LIKE))
    }.getOrDefault(0)

    private fun resolveTracks(): Map<Long, Resolved> {
        val winners = HashMap<Long, Pair<SyncEvent, LikePayload>>()
        val events = likeEvents()
        for ((event, payload) in events) {
            val current = winners[payload.trackId]
            if (current == null || syncEditBeats(payload.atMs, event.deviceId, event.seq, current.second.atMs, current.first.deviceId, current.first.seq)) {
                winners[payload.trackId] = event to payload
            }
        }
        val bestKnownTrack = HashMap<Long, Track>()
        for ((_, payload) in events) {
            payload.track?.let { bestKnownTrack.putIfAbsent(payload.trackId, it) }
        }
        return winners.mapValues { (trackId, won) ->
            Resolved(
                liked = won.second.liked,
                atMs = won.second.atMs,
                track = won.second.track ?: bestKnownTrack[trackId],
                source = won.second.source ?: won.second.track?.source ?: bestKnownTrack[trackId]?.source,
            )
        }
    }

    private data class ResolvedPlaylist(
        val liked: Boolean,
        val atMs: Long,
        val permalinkUrl: String?,
        val urn: String?,
        val info: SyncPlaylistInfo?,
    )

    private fun resolvePlaylists(): Map<Long, ResolvedPlaylist> {
        val winners = HashMap<Long, Pair<SyncEvent, PlaylistLikePayload>>()
        val descriptions = HashMap<Long, SyncPlaylistInfo>()
        for ((event, payload) in playlistEvents()) {
            payload.info?.takeIf { it.usable() }?.let { descriptions[payload.playlistId] = it }
            val current = winners[payload.playlistId]
            if (current == null || syncEditBeats(payload.atMs, event.deviceId, event.seq, current.second.atMs, current.first.deviceId, current.first.seq)) {
                winners[payload.playlistId] = event to payload
            }
        }
        return winners.mapValues { (_, won) ->
            ResolvedPlaylist(
                liked = won.second.liked,
                atMs = won.second.atMs,
                permalinkUrl = won.second.permalinkUrl,
                urn = won.second.urn,
                info = won.second.info ?: descriptions[won.second.playlistId],
            )
        }
    }

    private fun beats(atMs: Long, deviceId: String, otherAtMs: Long, otherDeviceId: String): Boolean =
        atMs > otherAtMs || (atMs == otherAtMs && deviceId > otherDeviceId)

    private fun likeEvents(): List<Pair<SyncEvent, LikePayload>> =
        runCatching { SyncLog.ofKind(SyncKinds.LIKE) }.getOrDefault(emptyList())
            .asSequence()
            .filter { it.kind == SyncKinds.LIKE }
            .mapNotNull { event ->
                val payload = runCatching { gson.fromJson(event.payload, LikePayload::class.java) }
                    .getOrNull() ?: return@mapNotNull null
                if (payload.trackId == 0L) null else event to payload
            }
            .toList()

    private fun playlistEvents(): List<Pair<SyncEvent, PlaylistLikePayload>> =
        runCatching { SyncLog.ofKind(SyncKinds.PLAYLIST_LIKE) }.getOrDefault(emptyList())
            .asSequence()
            .filter { it.kind == SyncKinds.PLAYLIST_LIKE }
            .mapNotNull { event ->
                val payload = runCatching { gson.fromJson(event.payload, PlaylistLikePayload::class.java) }
                    .getOrNull() ?: return@mapNotNull null
                if (payload.playlistId == 0L) null else event to payload
            }
            .toList()

    private fun likeEventsByTrack(): Map<Long, List<LikePayload>> =
        likeEvents().groupBy({ it.second.trackId }, { it.second })

    private fun playlistEventsById(): Map<Long, List<PlaylistLikePayload>> =
        playlistEvents().groupBy({ it.second.playlistId }, { it.second })

    private const val MAX_SEED_PER_PASS = 400
    private const val KEY_SEEDED = "likes_seeded_at"

    var lastSeededAtMs: Long
        get() = prefs.getLong(KEY_SEEDED, 0L)
        set(value) = prefs.edit().putLong(KEY_SEEDED, value).apply()
}
