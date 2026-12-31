package com.alananasss.kittytune.data

import androidx.room.withTransaction
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.alananasss.kittytune.data.sync.SyncPlaylists
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.*
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.network.PlaylistSecretTokenStore
import com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository
import com.alananasss.kittytune.data.network.fetchPlaylistsMetadataMobile
import com.alananasss.kittytune.data.network.fetchTracksByIdStringMobile
import com.alananasss.kittytune.data.network.fetchTracksByIdsMobile
import com.alananasss.kittytune.data.network.getMePreferMobile
import com.alananasss.kittytune.data.network.getPlaylistMobile
import com.alananasss.kittytune.data.network.playlistUrnForId
import com.alananasss.kittytune.data.network.fetchTrackByIdMobile
import com.alananasss.kittytune.domain.*
import com.mpatric.mp3agic.ID3v24Tag
import com.mpatric.mp3agic.Mp3File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlinx.coroutines.asExecutor
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.ByteArrayOutputStream
import android.util.Base64
import com.alananasss.kittytune.data.upload.ArtworkUploadRequest

object DownloadManager {
    private val initialization = com.alananasss.kittytune.core.ProcessInitializer()
    const val LIKES_BATCH_ID = -1L

    private const val CONCURRENT_DOWNLOAD_LIMIT = 2
    private val downloadSemaphore = Semaphore(CONCURRENT_DOWNLOAD_LIMIT)
    private val activeHlsDownloaders = ConcurrentHashMap<Long, androidx.media3.exoplayer.hls.offline.HlsDownloader>()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var prefs: PlayerPreferences

    private val api: SoundCloudApi by lazy { RetrofitClient.create(context) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val maintenance = com.alananasss.kittytune.core.CoalescingTask(scope)
    private val baseClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES)
            .build()
    }

    private val client: OkHttpClient
        get() = com.alananasss.kittytune.data.network.ProxyManager.configureOkHttpClient(baseClient.newBuilder()).build()

    private fun playlistUrn(playlistId: Long): String = "soundcloud:playlists:$playlistId"

    private fun trackUrns(trackIds: List<Long>): List<String> {
        return trackIds.filter { it > 0 }.map { "soundcloud:tracks:$it" }
    }

    /** What happened to an edit of a SoundCloud playlist that the user should hear about (issue #171). */
    sealed class PlaylistEditEvent {
        abstract val playlistId: Long
        /** [rejected] tracks were not added: SoundCloud keeps [PlaylistTrackEdits.MAX_TRACKS] at most. */
        data class Full(override val playlistId: Long, val rejected: Int) : PlaylistEditEvent()
        /** The edit could not be written to SoundCloud and was undone here. */
        data class SyncFailed(override val playlistId: Long) : PlaylistEditEvent()
        /** Past 500, tracks went to the playlist's part [partTitle] on SoundCloud (issue #128). */
        data class SpilledToPart(override val playlistId: Long, val partTitle: String) : PlaylistEditEvent()
    }

    private val _playlistEditEvents = MutableSharedFlow<PlaylistEditEvent>(extraBufferCapacity = 16)
    val playlistEditEvents = _playlistEditEvents.asSharedFlow()

    private class IncompletePlaylistException(playlistId: Long, got: Int, expected: Int?) :
        Exception("SoundCloud sent $got of ${expected ?: "?"} tracks for playlist $playlistId; not writing that back")

    /**
     * The playlist as SoundCloud holds it, for an edit that writes its track list back.
     *
     * Refuses a list shorter than the playlist's own count: sending it back would delete every track
     * it is missing, and a missing list (null) used to go out as an empty one.
     */
    private suspend fun fetchPlaylistForEdit(playlistId: Long): Playlist {
        val playlist = api.getPlaylistMobile(playlistId, forceRefresh = true)
        if (!PlaylistTrackEdits.isComplete(playlist.trackCount, playlist.tracks)) {
            throw IncompletePlaylistException(playlistId, playlist.tracks?.size ?: 0, playlist.trackCount)
        }
        return playlist
    }

    private fun Playlist.remoteTrackIds(): List<Long> = tracks.orEmpty().map { it.id }

    /**
     * [playlist] with its parts' tracks after its own when it heads a chain (issue #128), as it is otherwise.
     *
     * For everything that reads a playlist to play or show it outside its own screen (a library card's play
     * button, a Home shortcut, Android Auto, the details sheet): SoundCloud only gives the head, and those
     * would play its first 500 tracks. A part that cannot be read is left out.
     */
    suspend fun joinPlaylistParts(playlist: Playlist): Playlist {
        val partIds = PlaylistPartsStore.partsOf(playlist.id)
        if (partIds.isEmpty()) return playlist
        val parts = coroutineScope {
            partIds.map { id -> async { runCatching { api.getPlaylistMobile(id) }.getOrNull() } }.awaitAll()
        }.filterNotNull()
        if (parts.isEmpty()) return playlist
        val seen = HashSet<Long>()
        val joined = (playlist.tracks.orEmpty() + parts.flatMap { it.tracks.orEmpty() }).filter { seen.add(it.id) }
        return playlist.copy(
            tracks = joined,
            trackCount = (playlist.trackCount ?: 0) + parts.sumOf { it.trackCount ?: 0 },
            durationMs = playlist.durationMs?.plus(parts.sumOf { it.durationMs ?: 0L }),
        )
    }

    /**
     * Brings the parts of [headId] in line with the head on SoundCloud (issue #128), after an edit of the head.
     *
     * - Sharing: a head made private whose parts stayed public would still show their tracks on the profile.
     * - Title: "Night" gets "Night (2)", "Night (3)"…; the chain holds by the part lines, not the names.
     * - Cover: with [artworkBase64], the parts get the head's cover so they look like what they are.
     *
     * Each part keeps its tracks and its own description with its part line. Runs under the head's lock, so
     * call it after an edit's own lock is released.
     */
    suspend fun syncPartsWithHead(headId: Long, artworkBase64: String? = null) {
        if (headId <= 0 || PlaylistPartsStore.partsOf(headId).isEmpty() || TokenManager(context).isGuestMode()) return
        runCatching {
            PlaylistTrackEdits.withPlaylistLock(headId) {
                val head = api.getPlaylistMobile(headId, forceRefresh = true)
                val isPublic = head.sharing == "public"
                for (part in fetchPartsForEdit(headId)) {
                    val index = PlaylistParts.parse(part.description)?.index ?: continue
                    val title = PlaylistParts.partTitle(head.title.orEmpty(), index)
                    if (part.title != title || (part.sharing == "public") != isPublic) {
                        updateRemotePlaylist(part.id, playlistUpdateRequest(part, part.remoteTrackIds(), title = title, isPublic = isPublic))
                        // This device's copy too: the "Linked playlists" dialog names parts from it.
                        database.downloadDao().updatePlaylistTitle(part.id, title)
                    }
                    if (artworkBase64 != null) {
                        val response = api.uploadPlaylistArtwork("soundcloud:playlists:${part.id}", ArtworkUploadRequest(imageData = artworkBase64))
                        if (!response.isSuccessful) Log.w("DownloadManager", "part ${part.id} cover: ${response.code()}")
                        SoundCloudPlaylistRepository.invalidate(part.id)
                    }
                }
            }
        }.onFailure {
            Log.e("DownloadManager", "could not bring the parts of $headId in line", it)
            _playlistEditEvents.tryEmit(PlaylistEditEvent.SyncFailed(headId))
        }
    }

    /** The playlist edits of [playlistId] go through: its head when it is a part (issue #128). */
    fun chainHeadOf(playlistId: Long): Long = PlaylistPartsStore.headOf(playlistId) ?: playlistId

    /**
     * The parts of [headId] as SoundCloud holds them, in order, for an edit.
     * A part SoundCloud no longer has (deleted elsewhere) is unlinked here and skipped.
     */
    private suspend fun fetchPartsForEdit(headId: Long): List<Playlist> {
        val out = mutableListOf<Playlist>()
        for (partId in PlaylistPartsStore.partsOf(headId)) {
            try {
                out += fetchPlaylistForEdit(partId)
            } catch (e: retrofit2.HttpException) {
                if (e.code() != 404) throw e
                Log.i("DownloadManager", "part $partId of playlist $headId is gone, unlinking it")
                PlaylistPartsStore.removePart(headId, partId)
            }
        }
        return out
    }

    /** The id of the playlist SoundCloud answered a create with, or 0. */
    private fun createdPlaylistId(body: com.google.gson.JsonObject?): Long {
        if (body == null) return 0L
        fun idOf(o: com.google.gson.JsonObject): Long =
            o.get("id")?.takeIf { it.isJsonPrimitive }?.asLong
                ?: o.get("urn")?.takeIf { it.isJsonPrimitive }?.asString?.substringAfterLast(':')?.toLongOrNull()
                ?: 0L
        return idOf(body).takeIf { it > 0 } ?: body.getAsJsonObject("playlist")?.let(::idOf) ?: 0L
    }

    /**
     * Creates part [index] of [head] on SoundCloud holding [trackIds], with the head's sharing and the part line
     * in its description, and links it here. Returns its id.
     */
    private suspend fun createPart(head: Playlist, index: Int, trackIds: List<Long>): Long {
        val title = PlaylistParts.partTitle(head.title.orEmpty(), index)
        val isPublic = head.sharing == "public"
        val response = api.createPlaylist(
            com.alananasss.kittytune.domain.PlaylistCreateRequest(
                com.alananasss.kittytune.domain.PlaylistCreatePayload(title = title, isPublic = isPublic),
                trackUrns = trackUrns(trackIds),
            )
        )
        if (!response.isSuccessful) {
            throw Exception("SoundCloud refused to create part $index of ${head.id} (${response.code()})")
        }
        val partId = createdPlaylistId(response.body()?.takeIf { it.isJsonObject }?.asJsonObject)
        if (partId <= 0L) throw Exception("SoundCloud created part $index of ${head.id} without an id")
        // Linked before the description is written: if that write fails the tracks still read as one here.
        PlaylistPartsStore.addPart(head.id, partId)
        updateRemotePlaylist(
            partId,
            PlaylistUpdateRequest(
                trackUrns = trackUrns(trackIds),
                title = title,
                description = PlaylistParts.marker(head.id, index),
                genre = head.genre.orEmpty(),
                tagList = head.tagList.orEmpty(),
                isPublic = isPublic,
            )
        )
        Log.i("DownloadManager", "created part $index ($partId) of playlist ${head.id} with ${trackIds.size} tracks")
        return partId
    }

    /**
     * Reads which of the account's playlists [owned] are parts of another one, from their part lines (issue #128).
     *
     * The list SoundCloud gives may leave descriptions out: a playlist without one is only fetched in full
     * when its title looks like a part of another owned playlist ("Title (2)", "Title #2").
     */
    suspend fun discoverPlaylistParts(owned: List<Playlist>) {
        // A playlist deleted here a moment ago can still be in the list SoundCloud sent.
        val deleted = _deletedPlaylistIds.value
        val ownedIds = owned.map { it.id }.filter { it > 0 && it !in deleted }.toHashSet()
        val found = HashMap<Long, MutableList<Pair<Int, Long>>>()
        for (playlist in owned) {
            if (playlist.id <= 0 || playlist.id in deleted) continue
            var ref = PlaylistParts.parse(playlist.description)
            if (ref == null && playlist.description == null) {
                val title = playlist.title.orEmpty()
                val looksLikePart = owned.any { other ->
                    other.id != playlist.id && PlaylistParts.numberedAfter(other.title.orEmpty(), title) != null
                }
                if (looksLikePart) {
                    ref = runCatching { PlaylistParts.parse(api.getPlaylistMobile(playlist.id).description) }.getOrNull()
                }
            }
            if (ref != null && ref.headId != playlist.id && ref.headId in ownedIds) {
                found.getOrPut(ref.headId) { mutableListOf() } += ref.index to playlist.id
            }
        }
        PlaylistPartsStore.replaceFromDiscovery(
            found.mapValues { (_, parts) -> parts.sortedBy { it.first }.map { it.second } },
            ownedIds,
        )
    }

    /** Puts [tracks] at the end of this device's copy of [headId], which holds the whole chain. */
    private suspend fun addChainTracksLocally(headId: Long, tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val dao = database.downloadDao()
        val incomplete = tracks.filter { it.title.isNullOrBlank() || it.user == null }.map { it.id }
        val hydrated = if (incomplete.isEmpty()) emptyMap() else runCatching {
            api.fetchTracksByIdsMobile(incomplete).associateBy { it.id }
        }.getOrDefault(emptyMap())
        val base = System.currentTimeMillis()
        tracks.forEachIndexed { i, raw ->
            val track = hydrated[raw.id] ?: raw
            if (dao.getTrack(track.id) == null) {
                dao.insertTrack(
                    LocalTrack(
                        id = track.id,
                        title = track.title ?: context.getString(R.string.untitled_track),
                        artist = track.displayArtist.ifBlank { track.user?.username ?: context.getString(R.string.unknown_artist) },
                        artworkUrl = track.fullResArtwork,
                        duration = track.actualDurationMs,
                        localAudioPath = "",
                        localArtworkPath = "",
                        source = track.source ?: "soundcloud",
                        permalinkUrl = track.permalinkUrl,
                        ownerId = track.user?.id ?: 0L,
                        secretToken = track.secretToken
                    )
                )
            }
            if (dao.getRef(headId, track.id) == null) {
                dao.insertPlaylistTrackRef(PlaylistTrackCrossRef(headId, track.id, addedAt = base + i))
            }
        }
        dao.getPlaylist(headId)?.let { dao.updatePlaylist(it.copy(trackCount = dao.getTracksForPlaylistSync(headId).size)) }
    }

    /**
     * Links the account's playlist [partId] after the last part of [headId] (issue #128): its description gets
     * the part line, and its tracks join the head here. Returns whether SoundCloud took the change.
     */
    suspend fun linkPlaylistPart(headId: Long, partId: Long): Boolean = withContext(Dispatchers.IO) {
        if (headId <= 0 || partId <= 0 || headId == partId || TokenManager(context).isGuestMode()) return@withContext false
        runCatching {
            PlaylistTrackEdits.withPlaylistLock(headId) {
                val parts = fetchPartsForEdit(headId)
                val index = (parts.mapNotNull { PlaylistParts.parse(it.description)?.index }.maxOrNull() ?: 1) + 1
                val part = fetchPlaylistForEdit(partId)
                updateRemotePlaylist(
                    partId,
                    playlistUpdateRequest(part, part.remoteTrackIds(), description = PlaylistParts.withMarker(part.description, headId, index))
                )
                PlaylistPartsStore.addPart(headId, partId)
                addChainTracksLocally(headId, part.tracks.orEmpty())
            }
            SoundCloudPlaylistRepository.invalidate(headId)
            com.alananasss.kittytune.ui.library.PlaylistDetailCache.invalidate(headId.toString())
            _libraryUpdated.tryEmit(Unit)
        }.onFailure { Log.e("DownloadManager", "could not link playlist $partId to $headId", it) }.isSuccess
    }

    /**
     * Turns the part [partId] of [headId] back into a playlist of its own: its part line goes, and its tracks
     * leave this device's copy of the head. Returns whether SoundCloud took the change.
     */
    suspend fun unlinkPlaylistPart(headId: Long, partId: Long): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            PlaylistTrackEdits.withPlaylistLock(headId) {
                val part = fetchPlaylistForEdit(partId)
                updateRemotePlaylist(
                    partId,
                    playlistUpdateRequest(part, part.remoteTrackIds(), description = PlaylistParts.withoutMarker(part.description))
                )
                PlaylistPartsStore.removePart(headId, partId)
                val stay = runCatching { fetchPlaylistForEdit(headId).remoteTrackIds().toHashSet() }.getOrDefault(hashSetOf())
                for (other in fetchPartsForEdit(headId)) stay += other.remoteTrackIds()
                val dao = database.downloadDao()
                part.remoteTrackIds().filter { it !in stay }.forEach { dao.removeTrackFromPlaylist(headId, it) }
                dao.getPlaylist(headId)?.let { dao.updatePlaylist(it.copy(trackCount = dao.getTracksForPlaylistSync(headId).size)) }
            }
            SoundCloudPlaylistRepository.invalidate(headId)
            com.alananasss.kittytune.ui.library.PlaylistDetailCache.invalidate(headId.toString())
            _libraryUpdated.tryEmit(Unit)
        }.onFailure { Log.e("DownloadManager", "could not unlink playlist $partId from $headId", it) }.isSuccess
    }

    /**
     * Writes an append to SoundCloud after the local playlist already shows it (issue #171).
     *
     * One locked read-modify-write, capped at what SoundCloud keeps. Tracks that did not fit, or a
     * write that failed, are taken back out of the local playlist and reported on
     * [playlistEditEvents]: this device must never show a playlist SoundCloud, and so every other
     * device, does not have. Before, a 503rd track stayed here while SoundCloud kept 500.
     */
    private suspend fun appendOnSoundCloud(playlistId: Long, trackIds: List<Long>, addedLocally: List<Long>): Set<Long> {
        val dao = database.downloadDao()
        // The ids this add put in the playlist, as far as both sides know.
        var added = addedLocally.toSet()
        try {
            if (playlistId <= 0 || trackIds.isEmpty() || TokenManager(context).isGuestMode()) return added
            val createdParts = mutableListOf<String>()
            val outcome = runCatching {
                PlaylistTrackEdits.withPlaylistLock(playlistId) {
                    val onlinePlaylist = fetchPlaylistForEdit(playlistId)
                    // The head and its parts, one list each: new tracks go at the end of the last one (issue #128).
                    val parts = fetchPartsForEdit(playlistId)
                    val lists = listOf(onlinePlaylist.remoteTrackIds()) + parts.map { it.remoteTrackIds() }
                    val chain = PlaylistParts.planChainAppend(lists, trackIds)
                    for (i in chain.changed) {
                        val target = if (i == 0) onlinePlaylist else parts[i - 1]
                        updateRemotePlaylist(target.id, playlistUpdateRequest(target, chain.lists[i]))
                    }
                    var added = chain.added
                    var rejected = chain.overflow
                    if (rejected.isNotEmpty() && prefs.getPlaylistOverflowPartsEnabled()) {
                        var index = (parts.mapNotNull { PlaylistParts.parse(it.description)?.index }.maxOrNull() ?: 1) + 1
                        for (chunk in rejected.chunked(PlaylistTrackEdits.MAX_TRACKS)) {
                            createPart(onlinePlaylist, index, chunk)
                            createdParts += PlaylistParts.partTitle(onlinePlaylist.title.orEmpty(), index)
                            added = added + chunk
                            rejected = rejected - chunk.toSet()
                            index++
                        }
                    }
                    onlinePlaylist to PlaylistTrackEdits.AppendPlan(chain.lists.flatten(), added, rejected)
                }
            }
            outcome.onSuccess { (onlinePlaylist, plan) ->
                createdParts.lastOrNull()?.let { _playlistEditEvents.tryEmit(PlaylistEditEvent.SpilledToPart(playlistId, it)) }
                // This device may not have known a track was already in the playlist; SoundCloud does.
                added = added.filterTo(HashSet()) { it in plan.added }
                if (plan.rejected.isNotEmpty()) {
                    plan.rejected.forEach { dao.removeTrackFromPlaylist(playlistId, it) }
                    com.alananasss.kittytune.ui.library.PlaylistDetailCache.songsChanged(playlistId)
                    Log.i("DownloadManager", "playlist $playlistId is full: ${plan.rejected.size} tracks not added")
                    _playlistEditEvents.tryEmit(PlaylistEditEvent.Full(playlistId, plan.rejected.size))
                }
                val current = dao.getPlaylist(playlistId)
                if (current != null) {
                    dao.updatePlaylist(
                        current.copy(
                            title = onlinePlaylist.title.takeIf { !it.isNullOrBlank() } ?: current.title,
                            artworkUrl = onlinePlaylist.fullResArtwork.takeIf { it.isNotBlank() } ?: current.artworkUrl,
                            artist = onlinePlaylist.user?.username ?: current.artist,
                            // Tracks from other services stay here too, so count this device's list.
                            trackCount = dao.memberCount(playlistId),
                            permalinkUrl = onlinePlaylist.permalinkUrl ?: current.permalinkUrl,
                            isAlbum = onlinePlaylist.isRealAlbum
                        )
                    )
                }
            }.onFailure { e ->
                Log.e("DownloadManager", "could not add ${trackIds.size} tracks to playlist $playlistId", e)
                addedLocally.forEach { dao.removeTrackFromPlaylist(playlistId, it) }
                com.alananasss.kittytune.ui.library.PlaylistDetailCache.songsChanged(playlistId)
                added = emptySet()
                dao.getPlaylist(playlistId)?.let { current ->
                    dao.updatePlaylist(current.copy(trackCount = dao.memberCount(playlistId)))
                }
                _playlistEditEvents.tryEmit(PlaylistEditEvent.SyncFailed(playlistId))
            }
        } finally {
            if (playlistId > 0) PlaylistTrackEdits.finishAdding(playlistId, trackIds)
        }
        return added
    }

    /**
     * Drops this device's refs to tracks an owned SoundCloud playlist no longer holds (issue #171).
     *
     * [remoteTrackIds] is the list the caller read at [fetchedAtMs]. Nothing is dropped if an edit of
     * the playlist ran since — the list may predate it — or for a track being added right now.
     * Returns the ids dropped.
     */
    suspend fun reconcileOwnedPlaylistRefs(playlistId: Long, remoteTrackIds: List<Long>, fetchedAtMs: Long): Set<Long> {
        if (playlistId <= 0 || PlaylistTrackEdits.editedSince(playlistId, fetchedAtMs)) return emptySet()
        val dao = database.downloadDao()
        // Tracks from other services are never on SoundCloud: they are not stale, just local.
        val local = dao.getTracksForPlaylistSync(playlistId)
            .filter { PlaylistTrackEdits.isSoundCloudTrack(it.id, it.source) }
            .map { it.id }
        val stale = PlaylistTrackEdits.staleLocalRefs(local, remoteTrackIds, PlaylistTrackEdits.pendingAdds(playlistId))
        stale.forEach { dao.removeTrackFromPlaylist(playlistId, it) }
        dao.getPlaylist(playlistId)?.let { current ->
            val count = dao.memberCount(playlistId)
            if (current.trackCount != count) dao.updatePlaylist(current.copy(trackCount = count))
        }
        if (stale.isNotEmpty()) {
            Log.i("DownloadManager", "playlist $playlistId: dropped ${stale.size} local refs SoundCloud does not hold")
            _libraryUpdated.tryEmit(Unit)
        }
        return stale
    }

    /** Only tracks SoundCloud holds are reordered there: the others live on this device only. */
    private fun mergeReorderedTrackIds(remoteTrackIds: List<Long>, reorderedTrackIds: List<Long>): List<Long> {
        val remoteSet = remoteTrackIds.toHashSet()
        val orderedIds = reorderedTrackIds.filter { it > 0 && it in remoteSet }.distinct()
        val orderedSet = orderedIds.toSet()
        return orderedIds + remoteTrackIds.filter { it > 0 && it !in orderedSet }
    }

    private fun playlistUpdateRequest(
        playlist: Playlist,
        trackIds: List<Long>,
        title: String = playlist.title.orEmpty(),
        description: String = playlist.description.orEmpty(),
        genre: String = playlist.genre.orEmpty(),
        tagList: String = playlist.tagList.orEmpty(),
        isPublic: Boolean = playlist.sharing == "public"
    ): PlaylistUpdateRequest {
        return PlaylistUpdateRequest(
            trackUrns = trackUrns(trackIds),
            title = title,
            description = description,
            genre = genre,
            tagList = tagList,
            isPublic = isPublic
        )
    }

    private suspend fun updateRemotePlaylist(playlistId: Long, request: PlaylistUpdateRequest) {
        val response = api.updatePlaylist(playlistId, request)
        if (!response.isSuccessful) {
            val errorBody = runCatching { response.errorBody()?.string() }.getOrNull()
            throw Exception("SoundCloud playlist update failed (${response.code()}): ${errorBody ?: response.message()}")
        }
        SoundCloudPlaylistRepository.invalidate(playlistId)
        AutoDownloadLibrary.playlistChanged(playlistId)
        com.alananasss.kittytune.ui.library.PlaylistDetailCache.invalidate(playlistId.toString())
    }

    private val _downloadProgress = MutableStateFlow<Map<Long, Int>>(emptyMap())
    val downloadProgress = _downloadProgress.asStateFlow()

    private val _batches = MutableStateFlow<Map<Long, DownloadBatch>>(emptyMap())

    /** The lists being downloaded, paused ones included, oldest first. */
    val batches = _batches.asStateFlow()

    private val _singleDownloads = MutableStateFlow<Map<Long, Track>>(emptyMap())

    /** The songs being downloaded on their own rather than from a list. */
    val singleDownloads = _singleDownloads.asStateFlow()

    private val _storageTrigger = MutableStateFlow(0)
    val storageTrigger = _storageTrigger.asStateFlow()

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val debouncedStorageTrigger = _storageTrigger.debounce(500)

    private val _libraryUpdated = MutableSharedFlow<Unit>(replay = 1)
    val libraryUpdated = _libraryUpdated.asSharedFlow()

    private val _trackRemovedFromPlaylist = MutableSharedFlow<Pair<Long, Long>>(extraBufferCapacity = 64)
    val trackRemovedFromPlaylist = _trackRemovedFromPlaylist.asSharedFlow()

    private val _trackPutBack = MutableSharedFlow<TrackPutBack>(extraBufferCapacity = 64)

    /** Tracks whose removal was undone. */
    val trackPutBack = _trackPutBack.asSharedFlow()

    private val _deletedPlaylistIds = MutableStateFlow<Set<Long>>(emptySet())
    val deletedPlaylistIds = _deletedPlaylistIds.asStateFlow()

    lateinit var downloadedIds: StateFlow<Set<Long>>

    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private val activePlaylistJobs = ConcurrentHashMap<Long, Job>()

    fun init(ctx: Context) {
        initialization.initialize {
            context = ctx.applicationContext
            database = AppDatabase.getDatabase(context)
            prefs = PlayerPreferences(context)
            PlaylistPartsStore.init(context)

            downloadedIds = database.downloadDao().getDownloadedTrackIds()
                .map { ids -> ids.toSet() }
                .distinctUntilChanged()
                .stateIn(scope = scope, started = SharingStarted.Eagerly, initialValue = emptySet())
        }
        refreshStoredLibrary()
        OfflineDrmLicenses.scheduleSweep(context)
        PublicDownloadMigration.schedule(context)
    }

    internal suspend fun repairMissingArtwork(rows: List<LocalTrack>, keepResults: Boolean = true): Map<Long, Track> {
        val repaired = HashMap<Long, Track>()
        val dao = database.downloadDao()
        for (batch in rows.asSequence().chunked(150)) {
            val online = fetchTrackBatches<Track>(batch.map { it.id }, { it.id }) { api.fetchTracksByIdStringMobile(it) }
            if (online.isEmpty()) continue
            database.withTransaction {
                for (row in batch) {
                    val track = online[row.id] ?: continue
                    val url = track.fullResArtwork
                    if (url.startsWith("http") &&
                        dao.repairArtwork(row.id, row.artworkUrl, row.localArtworkPath, url) == 1 && keepResults
                    ) repaired[row.id] = track
                }
            }
        }
        return repaired
    }

    private fun refreshStoredLibrary() {
        // Keep the original per-entry integrity/metadata checks, coalescing overlapping
        // Activity/service requests instead of accumulating concurrent repair passes.
        maintenance.launch {
            try {
                val dao = database.downloadDao()
                dao.fixNegativeIdPlaylistsUserCreated()

                val storedTracks = dao.artworkRepairCandidates()
                val brokenTracks = storedTracks.filter { track ->
                    track.id > 0 && (track.source.isBlank() || track.source == "soundcloud") &&
                    !com.alananasss.kittytune.domain.hasExternalIdentity(null, track.permalinkUrl) &&
                    !track.artworkUrl.startsWith("http") &&
                    (track.localArtworkPath.isEmpty() || !File(track.localArtworkPath).exists() || File(track.localArtworkPath).length() == 0L)
                }

                if (brokenTracks.isNotEmpty()) {
                    repairMissingArtwork(brokenTracks, keepResults = false)
                    _libraryUpdated.tryEmit(Unit)
                }

                val allPlaylists = dao.getAllPlaylists().first()
                val currentLiked = LikeRepository.likedPlaylists.value
                // One-time migration: detail-screen legacy ids (B) -> provider-canonical ids (A).
                // Without this, one Spotify/Deezer/... playlist lives under two ids and the
                // like flag depends on where it was liked from.
                try {
                    allPlaylists.forEach { local ->
                        val canonical = com.alananasss.kittytune.data.local.ExternalPlaylists.canonicalIdForLocal(
                            local.id, local.permalinkUrl, local.isAlbum
                        ) ?: return@forEach
                        if (dao.getPlaylist(canonical) != null) {
                            // Both ids exist (liked once from home, once from detail):
                            // keep the canonical row, move refs, drop the legacy row.
                            val legacyRefs = dao.getTracksForPlaylistSync(local.id)
                            legacyRefs.forEach { track ->
                                try {
                                    dao.insertPlaylistTrackRef(
                                        com.alananasss.kittytune.data.local.PlaylistTrackCrossRef(
                                            playlistId = canonical,
                                            trackId = track.id,
                                            addedAt = System.currentTimeMillis()
                                        )
                                    )
                                } catch (_: Exception) { }
                            }
                            dao.deletePlaylist(local.id)
                            dao.deletePlaylistRefs(local.id)
                            if (currentLiked.contains(local.id)) {
                                LikeRepository.applyRemotePlaylistLike(canonical, true, local.permalinkUrl, null)
                                LikeRepository.applyRemotePlaylistLike(local.id, false, local.permalinkUrl, null)
                            }
                        } else {
                            val refs = dao.getTracksForPlaylistSync(local.id)
                            dao.insertPlaylist(
                                local.copy(id = canonical)
                            )
                            refs.forEach { track ->
                                try {
                                    dao.insertPlaylistTrackRef(
                                        com.alananasss.kittytune.data.local.PlaylistTrackCrossRef(
                                            playlistId = canonical,
                                            trackId = track.id,
                                            addedAt = System.currentTimeMillis()
                                        )
                                    )
                                } catch (_: Exception) { }
                            }
                            dao.deletePlaylist(local.id)
                            dao.deletePlaylistRefs(local.id)
                            if (currentLiked.contains(local.id)) {
                                LikeRepository.applyRemotePlaylistLike(canonical, true, local.permalinkUrl, null)
                                LikeRepository.applyRemotePlaylistLike(local.id, false, local.permalinkUrl, null)
                            } else {
                                // Preserve downloaded flag visibility even when unliked.
                                if (local.isDownloaded) {
                                    LikeRepository.applyRemotePlaylistLike(canonical, false, local.permalinkUrl, null)
                                }
                            }
                            try {
                                val oldCover = java.io.File(context.filesDir, "playlist_cover_${local.id}.jpg")
                                val newCover = java.io.File(context.filesDir, "playlist_cover_${canonical}.jpg")
                                if (oldCover.exists() && !newCover.exists()) {
                                    oldCover.copyTo(newCover, overwrite = false)
                                }
                            } catch (_: Exception) { }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("DownloadManager", "Failed to migrate external playlist ids", e)
                }
                val refreshedPlaylists = try { dao.getAllPlaylistsList() } catch (_: Exception) { allPlaylists }
                val soundCloudUrns = refreshedPlaylists.mapNotNull { localPlaylist ->
                    val isExternal = com.alananasss.kittytune.data.local.ExternalPlaylists.isExternalPermalink(localPlaylist.permalinkUrl)
                    if (localPlaylist.id > 0 && !isExternal) {
                        PlaylistSecretTokenStore.rememberFromUrl(localPlaylist.id, localPlaylist.permalinkUrl)
                        playlistUrnForId(localPlaylist.id)
                    } else null
                }
                val batchedMetadata = if (soundCloudUrns.isNotEmpty()) {
                    try {
                        api.fetchPlaylistsMetadataMobile(soundCloudUrns)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e("DownloadManager", "Failed to batch-sync playlist metadata", e)
                        emptyMap()
                    }
                } else emptyMap()
                refreshedPlaylists.forEachMaintenanceItem { localPlaylist ->
                    val isExternal =
                        com.alananasss.kittytune.data.local.ExternalPlaylists.isExternalPermalink(
                            localPlaylist.permalinkUrl
                        )
                    val isSpotify = localPlaylist.permalinkUrl?.contains("spotify") == true
                    val isLiked = LikeRepository.likedPlaylists.value.contains(localPlaylist.id)
                    if (LikeRepository.isReady && !localPlaylist.isUserCreated && localPlaylist.id > 0 && !isSpotify && !isExternal && !isLiked) {
                        if (!dao.hasDownloadedPlaylistTrack(localPlaylist.id)) {
                            dao.deletePlaylist(localPlaylist.id)
                            dao.deletePlaylistRefs(localPlaylist.id)
                            return@forEachMaintenanceItem
                        }
                    }

                    if (localPlaylist.id > 0 && !isExternal) {
                        val isBroken = localPlaylist.title == context.getString(R.string.untitled_track) || localPlaylist.title == "Untitled Track" || localPlaylist.artworkUrl.isBlank()
                        val online = batchedMetadata[playlistUrnForId(localPlaylist.id)]
                        if (online != null) {
                            val realCount = online.trackCount ?: online.tracks?.size ?: localPlaylist.trackCount
                            val realTitle = online.title.takeIf { !it.isNullOrBlank() } ?: localPlaylist.title
                            val realArt = online.fullResArtwork.takeIf { it.isNotBlank() } ?: localPlaylist.artworkUrl
                            val realArtist = online.user?.username ?: localPlaylist.artist
                            if (isBroken || localPlaylist.trackCount != realCount || localPlaylist.title != realTitle || localPlaylist.artworkUrl != realArt) {
                                dao.updatePlaylist(
                                    localPlaylist.copy(
                                        title = realTitle,
                                        artworkUrl = realArt,
                                        artist = realArtist,
                                        trackCount = realCount,
                                        permalinkUrl = online.permalinkUrl ?: localPlaylist.permalinkUrl,
                                        isAlbum = online.isRealAlbum
                                    )
                                )
                            }
                        }
                    }
                }

                val missing = dao.fileDownloads().filter { track ->
                    track.id > 0 && !track.isUserLocalMedia && !isTrackDownloading(track.id) &&
                        !File(track.localAudioPath).exists()
                }
                if (missing.isNotEmpty()) {
                    val changed = database.withTransaction {
                        val count = missing.sumOf { track ->
                            dao.clearMissingDownload(track.id, track.localAudioPath, track.downloadedAt, track.localArtworkPath)
                        }
                        if (count > 0) dao.cleanUnreferencedEmptyTracks()
                        count
                    }
                    if (changed > 0) _storageTrigger.update { it + 1 }
                }

                AudioScannerManager.scanDownloadedTracks(context)
            } catch (e: Exception) {
                Log.e("DownloadManager", "Failed to cleanup legacy cached playlists or verify integrity", e)
            }
        }
    }

    private fun sanitizeFilename(name: String): String {
        return name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
    }

    private fun storeDownloadFile(
        source: File,
        fileName: String,
        mimeType: String,
        subDir: String? = null
    ): String {
        val customUriStr = prefs.getDownloadLocation()

        if (customUriStr != null) {
            try {
                val treeUri = Uri.parse(customUriStr)
                val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                    ?: throw Exception(context.getString(R.string.error_access_external_dir))

                val targetDir = if (subDir != null) {
                    rootDoc.findFile(subDir) ?: rootDoc.createDirectory(subDir)
                    ?: throw Exception("Impossible de créer le dossier de playlist")
                } else {
                    rootDoc
                }

                val targetDoc = targetDir.createFile(mimeType, fileName)
                    ?: throw Exception(context.getString(R.string.error_create_external_file))

                var complete = false
                try {
                    source.inputStream().use { input ->
                        val stream = context.contentResolver.openOutputStream(targetDoc.uri)
                            ?: throw Exception(context.getString(R.string.error_open_external_stream))
                        stream.use { output -> input.copyTo(output) }
                    }
                    complete = true
                    return targetDoc.uri.toString()
                } finally {
                    if (!complete) try { targetDoc.delete() } catch (_: Throwable) {}
                }
            } catch (e: Exception) {
                e.printStackTrace(); throw e
            }
        } else {
            if (PublicMusicDownloads.available(context)) {
                return PublicMusicDownloads.store(context, source, fileName, mimeType, subDir)
            }
            // Android 8/9: preserve functionality and old data when storage permission was denied.
            val parentDir = if (subDir != null) {
                File(context.filesDir, subDir)
            } else {
                context.filesDir
            }

            return DownloadFiles.store(source, parentDir, fileName).absolutePath
        }
    }

    private fun deleteFileByPath(path: String) {
        if (path.isEmpty()) return
        try {
            if (path.startsWith("exo_cache://")) {
                val parts = path.removePrefix("exo_cache://").split("::", limit = 3)
                val streamUrl = parts.getOrNull(1)
                if (streamUrl != null) {
                    val cache = ExoCacheManager.getCache(context)
                    cache.keys.forEach { key ->
                        if (key.contains(streamUrl.substringBeforeLast("/"))) {
                            cache.removeResource(key)
                        }
                    }
                }
                return
            }
            if (path.startsWith("content://")) {
                val uri = Uri.parse(path)
                if (uri.authority == android.provider.MediaStore.AUTHORITY) {
                    context.contentResolver.delete(uri, null, null)
                } else DocumentFile.fromSingleUri(context, uri)?.delete()
            } else {
                val file = File(path)
                if (file.exists()) file.delete()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun removeAllContent(includeAudio: Boolean, includeImages: Boolean) {
        if (includeAudio) AutoDownloadLibrary.turnOff()
        withContext(Dispatchers.IO) {
            val allTracks = database.downloadDao().getAllStoredTracksList()
            allTracks.forEach { track ->
                if (!track.isUserLocalMedia) {
                    var updatedTrack = track
                    var changed = false
                    if (includeAudio && track.localAudioPath.isNotEmpty()) {
                        deleteFileByPath(track.localAudioPath)
                        updatedTrack = updatedTrack.copy(localAudioPath = "")
                        changed = true
                    }
                    if (includeImages && track.localArtworkPath.isNotEmpty()) {
                        deleteFileByPath(track.localArtworkPath)
                        updatedTrack = updatedTrack.copy(localArtworkPath = "")
                        changed = true
                    }
                    if (changed) database.downloadDao().updateTrack(updatedTrack)
                }
            }
            _storageTrigger.update { it + 1 }
        }
    }

    suspend fun createUserPlaylist(name: String): Long {
        val tokenManager = TokenManager(context)
        var serverId: Long? = null
        if (!tokenManager.isGuestMode()) {
            try {
                val req = com.alananasss.kittytune.domain.PlaylistCreateRequest(
                    com.alananasss.kittytune.domain.PlaylistCreatePayload(title = name, isPublic = true)
                )
                val response = api.createPlaylist(req)
                if (response.isSuccessful) {
                    val body = response.body()?.asJsonObject
                    var extractedId = 0L

                    if (body != null) {
                        if (body.has("id")) extractedId = body.get("id").asLong
                        else if (body.has("playlist")) {
                            val pObj = body.getAsJsonObject("playlist")
                            if (pObj.has("id")) extractedId = pObj.get("id").asLong
                            if (extractedId == 0L && pObj.has("urn")) {
                                extractedId = pObj.get("urn").asString.split(":").lastOrNull()?.toLongOrNull() ?: 0L
                            }
                        }
                        if (extractedId == 0L && body.has("urn")) {
                            extractedId = body.get("urn").asString.split(":").lastOrNull()?.toLongOrNull() ?: 0L
                        }
                    }

                    if (extractedId > 0L) {
                        serverId = extractedId
                    }
                } else {
                    Log.e(
                        "DownloadManager",
                        "Failed to create playlist. Code: ${response.code()}, errorBody: ${
                            response.errorBody()?.string()
                        }"
                    )
                }
            } catch (e: Exception) {
                Log.e("DownloadManager", "Exception creating playlist on SoundCloud", e)
            }
        }
        val finalId = serverId ?: -(System.currentTimeMillis())
        val playlist = LocalPlaylist(
            id = finalId,
            title = name,
            artist = context.getString(R.string.me_artist),
            artworkUrl = "",
            trackCount = 0,
            isUserCreated = true
        )
        database.downloadDao().insertPlaylist(playlist)
        _libraryUpdated.emit(Unit)
        return finalId
    }

    /**
     * Puts [trackIds], what a copy could not hold past SoundCloud's 500 songs, in parts of it (issue #128). They are made
     * straight away rather than appended: a copy with songs SoundCloud has since withdrawn reads back short, and nothing
     * is ever appended to a list read short (issue #171).
     *
     * @param always the original is in parts too, so its copy is, whatever the setting says of new ones.
     */
    internal suspend fun addPartsToCopy(copyId: Long, title: String, isPublic: Boolean, trackIds: List<Long>, always: Boolean) {
        if (trackIds.isEmpty()) return
        if (!always && !com.alananasss.kittytune.data.local.PlayerPreferences(context).getPlaylistOverflowPartsEnabled()) {
            _playlistEditEvents.tryEmit(PlaylistEditEvent.Full(copyId, trackIds.size))
            return
        }
        val head = Playlist(
            id = copyId, title = title, artworkUrl = null, calculatedArtworkUrl = null, trackCount = null, user = null,
            sharing = if (isPublic) "public" else "private",
        )
        // Not in the caller's scope: leaving the page must not stop halfway.
        scope.async {
            try {
                trackIds.chunked(PlaylistTrackEdits.MAX_TRACKS).forEachIndexed { i, chunk -> createPart(head, i + 2, chunk) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e("DownloadManager", "could not make the parts of copy $copyId", e)
                _playlistEditEvents.tryEmit(PlaylistEditEvent.SyncFailed(copyId))
            }
            _libraryUpdated.tryEmit(Unit)
        }.await()
    }

    /** A playlist SoundCloud just made as a copy ([PlaylistCopy]), in the library like one created here. */
    internal suspend fun keepCopiedPlaylist(id: Long, title: String, artworkUrl: String, trackCount: Int) {
        database.downloadDao().insertPlaylist(
            LocalPlaylist(
                id = id,
                title = title,
                artist = context.getString(R.string.me_artist),
                artworkUrl = artworkUrl,
                trackCount = trackCount,
                isUserCreated = true,
            )
        )
        _libraryUpdated.emit(Unit)
    }

    internal suspend fun updateStubTrackIfNeeded(dao: com.alananasss.kittytune.data.local.DownloadDao, existingTrack: LocalTrack, track: Track): LocalTrack {
        var updated: LocalTrack = existingTrack
        var needsUpdate = false
        if ((existingTrack.duration <= 0L && track.actualDurationMs > 0L) ||
            (existingTrack.duration in 1..45000L && track.actualDurationMs > existingTrack.duration) ||
            (existingTrack.duration != track.actualDurationMs && track.actualDurationMs > 45000L)) {
            updated = updated.copy(duration = track.actualDurationMs)
            needsUpdate = true
        }
        if (existingTrack.title.isBlank() || existingTrack.title == context.getString(R.string.untitled_track)) {
            track.title?.takeIf { it.isNotBlank() }?.let {
                updated = updated.copy(title = it)
                needsUpdate = true
            }
        }
        if (existingTrack.artist.isBlank() || existingTrack.artist == context.getString(R.string.unknown_artist)) {
            val newArtist = track.displayArtist.ifBlank { track.user?.username ?: "" }
            if (newArtist.isNotBlank()) {
                updated = updated.copy(artist = newArtist)
                needsUpdate = true
            }
        }
        if (existingTrack.artworkUrl.isBlank() && track.catalogArtwork.isNotBlank()) {
            updated = updated.copy(artworkUrl = track.catalogArtwork)
            needsUpdate = true
        }
        if (needsUpdate) {
            dao.updateTrackMetadata(updated.id, updated.title, updated.artist, updated.duration, updated.artworkUrl)
        }
        return updated
    }

    suspend fun isTrackInPlaylist(playlistId: Long, trackId: Long): Boolean =
        database.downloadDao().getRef(playlistId, trackId) != null

    /**
     * Adds [track] to a playlist, here at once and on SoundCloud behind it.
     *
     * @return the ids this call put in the playlist, once SoundCloud has answered: empty when the track was already
     *   there, or was taken back out.
     */
    fun addTrackToPlaylist(playlistId: Long, track: Track): Deferred<Set<Long>> {
        // Marked before the launch: a playlist screen reconciling right now must not drop it (issue #171).
        // Only SoundCloud tracks go to SoundCloud, and only they count against its 500.
        val toSoundCloud = playlistId > 0 && track.isSoundCloudCatalogTrack
        if (toSoundCloud) PlaylistTrackEdits.startAdding(playlistId, listOf(track.id))
        return scope.async {
            val trackToSave = if (track.isSoundCloudCatalogTrack &&
                (track.title.isNullOrBlank() || track.user == null || ((track.isGoPlus || track.isSnipped || (track.durationMs != null && track.durationMs in 1..45000L)) && track.fullDuration == null))) {
                try {
                    api.fetchTrackByIdMobile(track.id, track.secretToken) ?: track
                } catch (_: Exception) { track }
            } else track

            val dao = database.downloadDao()
            val existingTrack = dao.getTrack(trackToSave.id)
            if (existingTrack == null) {
                val localTrack = LocalTrack(
                    id = trackToSave.id,
                    title = trackToSave.title ?: context.getString(R.string.untitled_track),
                    artist = trackToSave.displayArtist.ifBlank { trackToSave.user?.username ?: context.getString(R.string.unknown_artist) },
                    artworkUrl = trackToSave.fullResArtwork,
                    duration = trackToSave.actualDurationMs,
                    localAudioPath = "",
                    localArtworkPath = "",
                    source = trackToSave.source ?: "soundcloud",
                    permalinkUrl = trackToSave.permalinkUrl,
                    ownerId = trackToSave.user?.id ?: 0L,
                    secretToken = trackToSave.secretToken
                )
                dao.insertTrack(localTrack)
            } else {
                updateStubTrackIfNeeded(dao, existingTrack, trackToSave)
            }
            var playlist = dao.getPlaylist(playlistId)
            if (playlist == null) {
                playlist = LocalPlaylist(
                    id = playlistId,
                    title = context.getString(R.string.untitled_track),
                    artist = context.getString(R.string.me_artist),
                    artworkUrl = "",
                    trackCount = 0,
                    isUserCreated = true
                )
                dao.insertPlaylist(playlist)
            }
            val addedLocally = if (dao.getRef(playlistId, track.id) == null) listOf(track.id) else emptyList()
            dao.insertPlaylistTrackRef(PlaylistTrackCrossRef(playlistId, track.id))
            com.alananasss.kittytune.ui.library.PlaylistDetailCache.songsChanged(playlistId)
            val updatedCount = dao.memberCount(playlistId)
            dao.updatePlaylist(playlist.copy(trackCount = updatedCount))
            _libraryUpdated.tryEmit(Unit)

            SyncPlaylists.added(playlistId, addedLocally)
            val added = if (toSoundCloud) appendOnSoundCloud(playlistId, listOf(track.id), addedLocally) else addedLocally.toSet()
            _storageTrigger.update { it + 1 }
            _libraryUpdated.tryEmit(Unit)
            added
        }
    }

    /** The account's playlist [id] with its parts, exactly as SoundCloud holds it, or null when it cannot all be read. */
    internal suspend fun readOwnPlaylist(id: Long): Playlist? = try {
        // SoundCloud may still answer with what came before an edit made here a moment ago.
        if (PlaylistTrackEdits.editedSince(id, System.currentTimeMillis() - 60_000L) || PlaylistTrackEdits.pendingAdds(id).isNotEmpty()) null
        else {
            val head = fetchPlaylistForEdit(id)
            val tracks = (head.tracks.orEmpty() + fetchPartsForEdit(id).flatMap { it.tracks.orEmpty() }).distinctBy { it.id }
            val nameless = tracks.filter { it.title.isNullOrBlank() || it.user == null }.map { it.id }
            val named = if (nameless.isEmpty()) emptyMap() else api.fetchTracksByIdsMobile(nameless).associateBy { it.id }
            head.copy(tracks = tracks.map { named[it.id] ?: it })
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: Long, syncToCloud: Boolean = true): TrackRemoval {
        val removal = TrackRemoval(playlistId, trackId)
        _trackRemovedFromPlaylist.tryEmit(playlistId to trackId)
        removal.job = scope.launch {
            val dao = database.downloadDao()
            removal.localOrder = dao.getTracksForPlaylistSync(playlistId).map { it.id }
            val ref = dao.getRef(playlistId, trackId)
            dao.removeTrackFromPlaylist(playlistId, trackId)
            com.alananasss.kittytune.ui.library.PlaylistDetailCache.songsChanged(playlistId)
            val playlist = dao.getPlaylist(playlistId)
            if (playlist != null) dao.updatePlaylist(
                playlist.copy(
                    trackCount = (playlist.trackCount - 1).coerceAtLeast(
                        0
                    )
                )
            )

            // Before an undo can start: the song put back must be the last word.
            SyncPlaylists.removed(playlistId, trackId)
            removal.localRef.complete(ref)

            if (syncToCloud && playlistId > 0 && !TokenManager(context).isGuestMode()) {
                try {
                    PlaylistTrackEdits.withPlaylistLock(playlistId) {
                        val onlinePlaylist = fetchPlaylistForEdit(playlistId)
                        val trackIds = onlinePlaylist.remoteTrackIds().toMutableList()
                        if (trackIds.remove(trackId)) {
                            removal.remoteId = playlistId
                            removal.remoteOrder = onlinePlaylist.remoteTrackIds()
                            updateRemotePlaylist(playlistId, playlistUpdateRequest(onlinePlaylist, trackIds))
                        } else {
                            // Not in the head: in one of its parts (issue #128). An emptied part goes.
                            for (part in fetchPartsForEdit(playlistId)) {
                                val partIds = part.remoteTrackIds().toMutableList()
                                if (!partIds.remove(trackId)) continue
                                removal.remoteId = part.id
                                removal.remoteOrder = part.remoteTrackIds()
                                if (partIds.isEmpty()) {
                                    api.deletePlaylist(part.id)
                                    PlaylistPartsStore.removePart(playlistId, part.id)
                                    SoundCloudPlaylistRepository.invalidate(part.id)
                                } else {
                                    updateRemotePlaylist(part.id, playlistUpdateRequest(part, partIds))
                                }
                                break
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("DownloadManager", "could not remove track $trackId from playlist $playlistId", e)
                    _playlistEditEvents.tryEmit(PlaylistEditEvent.SyncFailed(playlistId))
                }
            }
            _storageTrigger.update { it + 1 }
            _libraryUpdated.tryEmit(Unit)
        }
        removal.job.invokeOnCompletion { removal.localRef.complete(null) }
        return removal
    }

    /**
     * Puts [track] back where [removal] took it from: here at once, and on SoundCloud once the removal itself is over
     * there. What changed in the playlist in between stays.
     */
    fun undoTrackRemoval(removal: TrackRemoval, track: Track) {
        val playlistId = removal.playlistId
        // Marked at once: a playlist page reading SoundCloud right now must not drop it again (issue #171).
        PlaylistTrackEdits.startAdding(playlistId, listOf(track.id))
        scope.launch {
            try {
                val dao = database.downloadDao()
                removal.localRef.await()?.let { dao.insertPlaylistTrackRef(it) }
                SyncPlaylists.added(playlistId, listOf(track.id))
                dao.getPlaylist(playlistId)?.let { dao.updatePlaylist(it.copy(trackCount = it.trackCount + 1)) }
                com.alananasss.kittytune.ui.library.PlaylistDetailCache.songsChanged(playlistId)
                _trackPutBack.tryEmit(TrackPutBack(playlistId, track, removal.localOrder))
                _libraryUpdated.tryEmit(Unit)

                removal.job.join()
                val remoteId = removal.remoteId
                if (remoteId == 0L) return@launch
                val isThere = PlaylistTrackEdits.withPlaylistLock(playlistId) {
                    // An emptied part was deleted, and another one may have been filled up since.
                    if (remoteId != playlistId && remoteId !in PlaylistPartsStore.partsOf(playlistId)) return@withPlaylistLock false
                    val online = fetchPlaylistForEdit(remoteId)
                    val current = online.remoteTrackIds()
                    val ids = PlaylistTrackEdits.putBack(current, track.id, removal.remoteOrder)
                    if (ids.size > PlaylistTrackEdits.MAX_TRACKS) return@withPlaylistLock false
                    if (ids != current) {
                        updateRemotePlaylist(remoteId, playlistUpdateRequest(online, ids))
                    }
                    true
                }
                if (!isThere) addTrackToPlaylist(playlistId, track).await()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("DownloadManager", "could not put track ${track.id} back in playlist $playlistId", e)
                _playlistEditEvents.tryEmit(PlaylistEditEvent.SyncFailed(playlistId))
            } finally {
                PlaylistTrackEdits.finishAdding(playlistId, listOf(track.id))
                _storageTrigger.update { it + 1 }
                _libraryUpdated.tryEmit(Unit)
            }
        }
    }

    fun swapTrackOrder(playlistId: Long, trackId1: Long, trackId2: Long) {
        scope.launch {
            val dao = database.downloadDao()
            val ref1 = dao.getRef(playlistId, trackId1);
            val ref2 = dao.getRef(playlistId, trackId2)
            if (ref1 != null && ref2 != null) {
                dao.updatePlaylistTrackRef(ref1.copy(addedAt = ref2.addedAt)); dao.updatePlaylistTrackRef(
                    ref2.copy(
                        addedAt = ref1.addedAt
                    )
                )
                SyncPlaylists.reordered(playlistId)
            }
        }
    }

    fun reorderPlaylistTracks(playlistId: Long, orderedTrackIds: List<Long>) {
        scope.launch {
            val dao = database.downloadDao()
            val baseTime = System.currentTimeMillis()
            orderedTrackIds.forEachIndexed { index, trackId ->
                val ref = dao.getRef(playlistId, trackId)
                if (ref != null) {
                    dao.updatePlaylistTrackRef(ref.copy(addedAt = baseTime + index))
                }
            }
            SyncPlaylists.reordered(playlistId)
            com.alananasss.kittytune.ui.library.PlaylistDetailCache.songsChanged(playlistId)
        }
    }

    fun syncPlaylistOrderOnline(playlistId: Long, newOrderIds: List<Long>) {
        scope.launch {
            if (playlistId > 0 && !TokenManager(context).isGuestMode()) {
                try {
                    PlaylistTrackEdits.withPlaylistLock(playlistId) {
                        val onlinePlaylist = fetchPlaylistForEdit(playlistId)
                        val parts = fetchPartsForEdit(playlistId)
                        if (parts.isEmpty()) {
                            val finalTrackIds = mergeReorderedTrackIds(onlinePlaylist.remoteTrackIds(), newOrderIds)
                            updateRemotePlaylist(playlistId, playlistUpdateRequest(onlinePlaylist, finalTrackIds))
                        } else {
                            // The order runs across the head and its parts: lay the chain out again, 500 a list,
                            // and write only the lists that changed (issue #128).
                            val targets = listOf(onlinePlaylist) + parts
                            val lists = targets.map { it.remoteTrackIds() }
                            val repacked = PlaylistParts.repack(lists, newOrderIds)
                                ?: throw Exception("playlist $playlistId: the new order does not fit its parts")
                            targets.forEachIndexed { i, target ->
                                if (repacked[i] != lists[i]) {
                                    updateRemotePlaylist(target.id, playlistUpdateRequest(target, repacked[i]))
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("DownloadManager", "could not reorder playlist $playlistId", e)
                    _playlistEditEvents.tryEmit(PlaylistEditEvent.SyncFailed(playlistId))
                }
            }
        }
    }

    fun updatePlaylistCover(
        playlistId: Long,
        uri: Uri,
        title: String? = null,
        artist: String? = null
    ) {
        scope.launch(Dispatchers.IO) {
            try {
                val inputStream = context.contentResolver.openInputStream(uri)
                val file = File(context.filesDir, "playlist_cover_${playlistId}.jpg")
                inputStream?.use { input -> FileOutputStream(file).use { output -> input.copyTo(output) } }

                try {
                    coil.Coil.imageLoader(context).memoryCache?.clear()
                } catch (_: Exception) {}

                val playlist = database.downloadDao().getPlaylist(playlistId)
                if (playlist != null) {
                    database.downloadDao().updatePlaylist(playlist.copy(localCoverPath = file.absolutePath))
                } else {
                    val newLocal = LocalPlaylist(
                        id = playlistId,
                        title = title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.untitled_track),
                        artist = artist?.takeIf { it.isNotBlank() } ?: context.getString(R.string.me_artist),
                        artworkUrl = file.absolutePath,
                        localCoverPath = file.absolutePath,
                        trackCount = 0,
                        isUserCreated = true
                    )
                    database.downloadDao().insertPlaylist(newLocal)
                }
                database.downloadDao().updateHistoryItemImageUrl("playlist:$playlistId", file.absolutePath)

                if (playlistId > 0 && !TokenManager(context).isGuestMode()) {
                    try {
                        val bitmap = android.graphics.BitmapFactory.decodeFile(file.absolutePath)
                        if (bitmap != null) {
                            val baos = ByteArrayOutputStream()
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                            val base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                            val artworkReq = ArtworkUploadRequest(imageData = base64)
                            val artResponse = api.uploadPlaylistArtwork(
                                "soundcloud:playlists:$playlistId",
                                artworkReq
                            )
                            if (artResponse.isSuccessful) {
                                SoundCloudPlaylistRepository.invalidate(playlistId)
                                com.alananasss.kittytune.ui.library.PlaylistDetailCache.invalidate(playlistId.toString())
                                Log.d("DownloadManager", "Successfully uploaded playlist artwork to SoundCloud for $playlistId")
                                // The parts get the same cover (issue #128).
                                syncPartsWithHead(playlistId, base64)
                            } else {
                                Log.w(
                                    "DownloadManager",
                                    "Failed to upload playlist artwork to SoundCloud: ${artResponse.code()} - ${artResponse.errorBody()?.string()}"
                                )
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("DownloadManager", "Exception uploading playlist artwork to SoundCloud", e)
                    }
                }

                _storageTrigger.update { it + 1 }
                _libraryUpdated.tryEmit(Unit)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun updatePlaylistCover(
        playlistId: Long,
        bitmap: Bitmap,
        title: String? = null,
        artist: String? = null
    ) {
        scope.launch(Dispatchers.IO) {
            try {
                val file = File(context.filesDir, "playlist_cover_${playlistId}.jpg")
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }

                try {
                    coil.Coil.imageLoader(context).memoryCache?.clear()
                } catch (_: Exception) {}

                val playlist = database.downloadDao().getPlaylist(playlistId)
                if (playlist != null) {
                    database.downloadDao().updatePlaylist(playlist.copy(localCoverPath = file.absolutePath))
                } else {
                    val newLocal = LocalPlaylist(
                        id = playlistId,
                        title = title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.untitled_track),
                        artist = artist?.takeIf { it.isNotBlank() } ?: context.getString(R.string.me_artist),
                        artworkUrl = file.absolutePath,
                        localCoverPath = file.absolutePath,
                        trackCount = 0,
                        isUserCreated = true
                    )
                    database.downloadDao().insertPlaylist(newLocal)
                }
                database.downloadDao().updateHistoryItemImageUrl("playlist:$playlistId", file.absolutePath)

                if (playlistId > 0 && !TokenManager(context).isGuestMode()) {
                    try {
                        val baos = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                        val base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                        val artworkReq = ArtworkUploadRequest(imageData = base64)
                        val artResponse = api.uploadPlaylistArtwork(
                            "soundcloud:playlists:$playlistId",
                            artworkReq
                        )
                        if (artResponse.isSuccessful) {
                            SoundCloudPlaylistRepository.invalidate(playlistId)
                            com.alananasss.kittytune.ui.library.PlaylistDetailCache.invalidate(playlistId.toString())
                            Log.d("DownloadManager", "Successfully uploaded playlist artwork to SoundCloud for $playlistId")
                            // The parts get the same cover (issue #128).
                            syncPartsWithHead(playlistId, base64)
                        } else {
                            Log.w(
                                "DownloadManager",
                                "Failed to upload playlist artwork to SoundCloud: ${artResponse.code()} - ${artResponse.errorBody()?.string()}"
                            )
                        }
                    } catch (e: Exception) {
                        Log.e("DownloadManager", "Exception uploading playlist artwork to SoundCloud", e)
                    }
                }

                _storageTrigger.update { it + 1 }
                _libraryUpdated.tryEmit(Unit)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun editPlaylistMetadata(
        playlistId: Long,
        newTitle: String,
        newDescription: String? = null,
        newSharing: String? = null,
        newTagList: String? = null,
        newPermalink: String? = null,
        newGenre: String? = null,
        newSetType: String? = null,
        newReleaseDate: String? = null,
        syncToCloud: Boolean = true
    ) {
        scope.launch {
            database.downloadDao().updatePlaylistTitle(playlistId, newTitle)
            SyncPlaylists.renamed(playlistId, newTitle)
            if (syncToCloud && playlistId > 0 && !TokenManager(context).isGuestMode()) {
                try {
                    PlaylistTrackEdits.withPlaylistLock(playlistId) {
                        val onlinePlaylist = fetchPlaylistForEdit(playlistId)
                        val request = playlistUpdateRequest(
                            playlist = onlinePlaylist,
                            trackIds = onlinePlaylist.remoteTrackIds(),
                            title = newTitle,
                            description = newDescription ?: onlinePlaylist.description.orEmpty(),
                            genre = newGenre ?: onlinePlaylist.genre.orEmpty(),
                            tagList = newTagList ?: onlinePlaylist.tagList.orEmpty(),
                            isPublic = newSharing?.let { it == "public" } ?: (onlinePlaylist.sharing == "public")
                        )
                        updateRemotePlaylist(playlistId, request)
                    }
                    // Its parts follow its title and sharing (issue #128).
                    syncPartsWithHead(playlistId)
                } catch (e: Exception) {
                    Log.e("DownloadManager", "could not edit playlist $playlistId", e)
                    _playlistEditEvents.tryEmit(PlaylistEditEvent.SyncFailed(playlistId))
                }
            }
            _storageTrigger.update { it + 1 }
            _libraryUpdated.tryEmit(Unit)
        }
    }

    fun getAllPlaylistsFlow() = database.downloadDao().getAllPlaylists()
    /** The account's own playlists, parts of longer ones included (issue #128). */
    fun getOwnedPlaylistsWithPartsFlow() = database.downloadDao().getUserPlaylists()

    /** The account's own playlists, without the parts of longer ones: those read as their head (issue #128). */
    fun getUserPlaylistsFlow() = kotlinx.coroutines.flow.combine(
        database.downloadDao().getUserPlaylists(),
        PlaylistPartsStore.chains,
    ) { playlists, chains ->
        val parts = chains.values.flatten().toHashSet()
        if (parts.isEmpty()) playlists else playlists.filter { it.id !in parts }
    }
    fun isPlaylistInLibraryFlow(playlistId: Long) = database.downloadDao().getPlaylistFlow(playlistId)

    /**
     * The name of a playlist in the local library, or null when it is not known.
     *
     * The notification's "Add to last playlist" action uses it to name its destination when the
     * bookmark does not carry a name - the id is what identifies the playlist, the name is only
     * there to be shown.
     */
    suspend fun getPlaylistTitle(playlistId: Long): String? =
        database.downloadDao().getPlaylist(playlistId)?.title

    fun importPlaylistToLibrary(
        playlist: Playlist,
        tracks: List<Track>,
        syncToCloud: Boolean = true,
        isDownloaded: Boolean? = null,
        isUserCreated: Boolean? = null,
        likePlaylist: Boolean = false
    ) {
        scope.launch {
            persistPlaylistToLibrary(
                playlist = playlist,
                tracks = tracks,
                isDownloaded = isDownloaded,
                isUserCreated = isUserCreated,
                likePlaylist = likePlaylist,
                syncToCloud = syncToCloud
            )
        }
    }

    /**
     * Blocking variant for screens that need to know the playlist is in the
     * database before navigating to it (the portable TXT/CSV import).
     */
    suspend fun importPlaylistToLibrarySync(
        playlist: Playlist,
        tracks: List<Track>,
        isDownloaded: Boolean? = null,
        isUserCreated: Boolean? = null,
        likePlaylist: Boolean = false
    ) = withContext(Dispatchers.IO) {
        persistPlaylistToLibrary(
            playlist = playlist,
            tracks = tracks,
            isDownloaded = isDownloaded,
            isUserCreated = isUserCreated,
            likePlaylist = likePlaylist
        )
    }

    private suspend fun persistPlaylistToLibrary(
        playlist: Playlist,
        tracks: List<Track>,
        isDownloaded: Boolean? = null,
        isUserCreated: Boolean? = null,
        likePlaylist: Boolean = false,
        syncToCloud: Boolean = false
    ) {
        // Radio cards created by home/history carry their own track id, which is
        // not the id the radio route resolves to. Normalize every save to the
        // route id so one radio is one library row and its liked flag survives.
        val libraryId = com.alananasss.kittytune.data.local.ExternalPlaylists.libraryIdFor(
            playlist.permalinkUrl,
            playlist.id
        )
        val targetPlaylist = if (libraryId != playlist.id) playlist.copy(id = libraryId) else playlist

        if (likePlaylist && libraryId != 0L) {
            LikeRepository.togglePlaylistLike(
                playlistId = libraryId,
                isLiked = true,
                permalink = targetPlaylist.permalinkUrl,
                urn = targetPlaylist.urn
            )
        }

        val dao = database.downloadDao()
        val existing = dao.getPlaylist(libraryId)
        val prefs = PlayerPreferences(context)
        val currentUserId = prefs.getCachedUserId()
        val currentUsername = prefs.getCachedUsername()

        val isOwner = (targetPlaylist.user?.id != null && targetPlaylist.user?.id != 0L && targetPlaylist.user?.id == currentUserId) ||
            (!currentUsername.isNullOrBlank() && (targetPlaylist.user?.username?.equals(currentUsername, ignoreCase = true) == true || existing?.artist?.equals(currentUsername, ignoreCase = true) == true))

        // Another service's list says so through syncToCloud when its link and urn do not.
        val isOnSoundCloud = (syncToCloud || targetPlaylist.urn?.startsWith("soundcloud:") == true) &&
            LocalPlaylistCopy.isOnSoundCloud(libraryId, targetPlaylist.permalinkUrl, targetPlaylist.urn)
        if (isOnSoundCloud && LikeRepository.isPlaylistLiked(libraryId)) {
            LikeRepository.rememberPlaylistLike(targetPlaylist)
            if (isDownloaded != true && isUserCreated != true && !isOwner &&
                LocalPlaylistCopy.isNeedlessForLike(targetPlaylist, existing, TokenManager(context).isGuestMode())
            ) return
        }
        val hydratedTracks = hydrateTracksIfNeeded(tracks)

        val isUserCreatedFinal = isUserCreated ?: (libraryId < 0 || (existing?.isUserCreated == true) || isOwner)
        val localCover = existing?.localCoverPath ?: (if (libraryId < 0) targetPlaylist.calculatedArtworkUrl ?: targetPlaylist.artworkUrl else null)
        val isDownloadedFinal = isDownloaded ?: (existing?.isDownloaded ?: false)
        val baseTime = System.currentTimeMillis()

        val localPlaylist = LocalPlaylist(
            id = libraryId,
            title = targetPlaylist.title ?: context.getString(R.string.untitled_track),
            artist = targetPlaylist.user?.username ?: context.getString(R.string.unknown_artist),
            artworkUrl = targetPlaylist.fullResArtwork,
            localCoverPath = localCover,
            // The tracks may not be loaded yet.
            trackCount = maxOf(hydratedTracks.size, targetPlaylist.trackCount ?: 0),
            isUserCreated = isUserCreatedFinal,
            permalinkUrl = targetPlaylist.permalinkUrl,
            isAlbum = targetPlaylist.isRealAlbum,
            isDownloaded = isDownloadedFinal
        )
        dao.insertPlaylist(localPlaylist)

        insertPlaylistMembers(dao, libraryId, hydratedTracks, baseTime)
        _libraryUpdated.tryEmit(Unit)
    }

    /**
     * Forgets this device's copies of the account's own playlists that SoundCloud no longer has.
     *
     * A playlist deleted on the website, or on another device, used to stay in the library here for good: nothing
     * dropped the copy of an owned playlist. [listedIds] is the account's complete list; a copy missing from it is
     * only forgotten once SoundCloud answers 404 for it, so a playlist made a moment ago (not listed yet) or a
     * network hiccup never costs one. Downloaded copies stay: their files are the user's.
     */
    suspend fun forgetPlaylistsGoneFromSoundCloud(listedIds: Set<Long>) {
        if (TokenManager(context).isGuestMode()) return
        val dao = database.downloadDao()
        val candidates = dao.getAllPlaylistsList().filter {
            it.id > 0 && it.isUserCreated && !it.isDownloaded && it.id !in listedIds &&
                System.currentTimeMillis() - it.addedAt > 10 * 60_000L
        }.take(10)
        for (local in candidates) {
            val gone = try {
                api.getPlaylistMobile(local.id, forceRefresh = true)
                false
            } catch (e: retrofit2.HttpException) {
                e.code() == 404
            } catch (_: Exception) {
                false
            }
            if (!gone) continue
            Log.i("DownloadManager", "playlist ${local.id} is gone from SoundCloud, forgetting it here")
            SyncPlaylists.deleted(local.id)
            PlaylistPartsStore.headOf(local.id)?.let { PlaylistPartsStore.removePart(it, local.id) }
            PlaylistPartsStore.removeHead(local.id)
            dao.deletePlaylist(local.id)
            dao.deletePlaylistRefs(local.id)
            _deletedPlaylistIds.update { it + local.id }
        }
        if (candidates.isNotEmpty()) {
            dao.cleanUnreferencedEmptyTracks()
            _libraryUpdated.tryEmit(Unit)
        }
    }

    /** Drops the copies older versions made of liked playlists, for those the account does list. */
    suspend fun dropNeedlessPlaylistCopies(listedOnline: Set<Long>) {
        val dao = database.downloadDao()
        val isGuest = TokenManager(context).isGuestMode()
        val needless = dao.getAllPlaylistsList().filter {
            it.id in listedOnline && LocalPlaylistCopy.isNeedless(it, isGuest) &&
                // A station or a mix is filed in its folder under the key of its copy.
                it.permalinkUrl?.let { link -> "-stations" in link || "discover/sets/" in link || "your-playback" in link } != true
        }
        if (needless.isEmpty()) return
        needless.forEach { if (dao.deleteLikedPlaylistCopy(it.id) > 0) dao.deletePlaylistRefs(it.id) }
        dao.cleanUnreferencedEmptyTracks()
    }

    fun deletePlaylist(
        playlistId: Long,
        syncToCloud: Boolean = true,
        forceUserCreated: Boolean? = null,
        forcePermalink: String? = null
    ) {
        AutoDownloadLibrary.setPlaylist(playlistId, on = false)
        scope.launch {
            val dao = database.downloadDao()
            val playlistToDelete = dao.getPlaylist(playlistId)

            val tokenManager = TokenManager(context)
            if (syncToCloud && playlistId > 0 && !tokenManager.isGuestMode()) {
                val token = tokenManager.getAccessToken()
                if (!token.isNullOrEmpty()) {
                    try {
                        val permalink = forcePermalink ?: playlistToDelete?.permalinkUrl ?: ""
                        val targetUrn = com.alananasss.kittytune.data.network.likeTargetUrn(playlistId, permalink)

                        val isUserCreated = forceUserCreated ?: playlistToDelete?.isUserCreated ?: false

                        if (isUserCreated) {
                            // A head's parts are the rest of the same playlist: they go with it (issue #128).
                            for (partId in PlaylistPartsStore.partsOf(playlistId)) {
                                runCatching { api.deletePlaylist(partId) }
                                    .onFailure { Log.w("DownloadManager", "could not delete part $partId of $playlistId", it) }
                                SoundCloudPlaylistRepository.invalidate(partId)
                                dao.deletePlaylist(partId)
                                dao.deletePlaylistRefs(partId)
                            }
                            PlaylistPartsStore.removeHead(playlistId)
                            val response = api.deletePlaylist(playlistId)
                            if (response.code() == 401) {
                                SessionManager.requestSessionRefresh(context, force = true)
                            } else if (response.isSuccessful) {
                                SoundCloudPlaylistRepository.invalidate(playlistId)
                                com.alananasss.kittytune.ui.library.PlaylistDetailCache.invalidate(playlistId.toString())
                            }
                            Log.d("DownloadManager", "Deleted user playlist on SoundCloud: ${response.code()}")
                        } else {
                            val payload = com.alananasss.kittytune.data.network.PlaylistLikeRequest(
                                likes = listOf(com.alananasss.kittytune.data.network.PlaylistLikeItem(targetUrn))
                            )
                            val response = api.unlikePlaylist(payload)
                            if (response.code() == 401) {
                                SessionManager.requestSessionRefresh(context, force = true)
                            }
                            Log.d(
                                "DownloadManager",
                                "Direct playlist unlike success status: ${response.code()} for $targetUrn"
                            )
                        }
                    } catch (e: Exception) {
                        Log.e("DownloadManager", "Failed to sync playlist deletion to server", e)
                    }
                }
            }

            val playlistTracks = dao.getTracksForPlaylistSync(playlistId)
            // First: an exchange running right now would otherwise bring the playlist back.
            if (syncToCloud || playlistId < 0) SyncPlaylists.deleted(playlistId)
            dao.deletePlaylist(playlistId)
            dao.deletePlaylistRefs(playlistId)
            if (syncToCloud) {
                HistoryRepository.removeFromHistory(playlistId)
                _deletedPlaylistIds.update { it + playlistId }
            }

            playlistTracks.forEach { track ->
                if (track.isUserLocalMedia) return@forEach
                val remainingRefCount = dao.getPlaylistRefCount(track.id)
                val remainingDownloadedRefCount = dao.getDownloadedPlaylistRefCount(track.id, excludePlaylistId = playlistId)
                if (remainingRefCount == 0 && track.id != 0L) {
                    deleteFileByPath(track.localAudioPath)
                    deleteFileByPath(track.localArtworkPath)
                    dao.deleteTrack(track.id)
                } else if (remainingDownloadedRefCount == 0 && track.id != 0L) {
                    val local = dao.getTrack(track.id)
                    if (local != null) {
                        deleteFileByPath(local.localAudioPath)
                        dao.updateTrack(local.copy(localAudioPath = ""))
                    }
                }
            }
            dao.cleanUnreferencedEmptyTracks()

            _storageTrigger.update { it + 1 }
            _libraryUpdated.tryEmit(Unit)
            MusicManager.notifyPlaylistDeleted(playlistId)

        }
    }

    fun addDeletedPlaylistId(playlistId: Long) {
        _deletedPlaylistIds.update { it + playlistId }
        _libraryUpdated.tryEmit(Unit)
    }

    fun clearDeletedPlaylistId(playlistId: Long) {
        _deletedPlaylistIds.update { it - playlistId }
        _libraryUpdated.tryEmit(Unit)
    }

    fun clearDeletedPlaylistIds(ids: Set<Long>) {
        _deletedPlaylistIds.update { it - ids }
        _libraryUpdated.tryEmit(Unit)
    }

    fun notifyLibraryUpdated() {
        _libraryUpdated.tryEmit(Unit)
    }

    internal fun notifyStorageChanged() {
        _storageTrigger.update { it + 1 }
        _libraryUpdated.tryEmit(Unit)
    }

    fun removePlaylistDownloads(playlistId: Long, tracks: List<Track>? = null) {
        AutoDownloadLibrary.setPlaylist(playlistId, on = false)
        scope.launch {
            val dao = database.downloadDao()
            val playlist = dao.getPlaylist(playlistId)
            if (playlist != null) {
                dao.setPlaylistDownloaded(playlistId, false)
            }

            val dbTracks = dao.getTracksForPlaylistSync(playlistId)
            val allTrackIds = (dbTracks.map { it.id } + (tracks?.map { it.id } ?: emptyList())).toSet()
            val isUserOrLiked = playlist?.isUserCreated == true || playlistId < 0L || LikeRepository.isPlaylistLiked(playlistId)

            if (!isUserOrLiked) {
                dao.deletePlaylistRefs(playlistId)
            }

            allTrackIds.forEach { trackId ->
                if (trackId != 0L) {
                    val otherDownloadedRefs = dao.getDownloadedPlaylistRefCount(trackId, excludePlaylistId = playlistId)
                    if (otherDownloadedRefs == 0 && !AutoDownloadLibrary.keeps(trackId)) {
                        val local = dao.getTrack(trackId)
                        if (local != null && !local.isUserLocalMedia) {
                            deleteFileByPath(local.localAudioPath)
                            val refCount = dao.getPlaylistRefCount(trackId)
                            if (refCount > 0 || isUserOrLiked) {
                                dao.updateTrack(local.copy(localAudioPath = ""))
                            } else {
                                deleteFileByPath(local.localArtworkPath)
                                dao.deleteTrack(trackId)
                            }
                        }
                    }
                }
            }

            if (!isUserOrLiked) {
                if (playlist != null) {
                    dao.deletePlaylist(playlistId)
                }
                MusicManager.notifyPlaylistDeleted(playlistId)
            }

            dao.cleanUnreferencedEmptyTracks()
            _storageTrigger.update { it + 1 }
            _libraryUpdated.tryEmit(Unit)
        }
    }

    /** Removes the likes' downloads, which are then not kept up by themselves any more either. */
    fun removeDownloads(tracks: List<Track>) {
        AutoDownloadLibrary.setLikes(false)
        scope.launch { dropDownloads(tracks.map { it.id }) }
    }

    /** Deletes the files of [ids], except the songs a downloaded playlist holds. */
    internal suspend fun dropDownloads(ids: List<Long>) {
        val dao = database.downloadDao()
        ids.forEach { trackId ->
            if (trackId != 0L) {
                val downloadedRefs = dao.getDownloadedPlaylistRefCount(trackId, excludePlaylistId = -1L)
                if (downloadedRefs == 0) {
                    val local = dao.getTrack(trackId)
                    if (local != null && !local.isUserLocalMedia) {
                        deleteFileByPath(local.localAudioPath)
                        val refCount = dao.getPlaylistRefCount(trackId)
                        if (refCount > 0) {
                            dao.updateTrack(local.copy(localAudioPath = ""))
                        } else {
                            deleteFileByPath(local.localArtworkPath)
                            dao.deleteTrack(trackId)
                        }
                    }
                }
            }
        }
        dao.cleanUnreferencedEmptyTracks()
        _storageTrigger.update { it + 1 }
        _libraryUpdated.tryEmit(Unit)
    }

    fun toggleSaveArtist(user: User) {
        scope.launch {
            val dao = database.downloadDao()
            val userId = user.numericId
            val isSpotifyArtist = user.urn?.startsWith("spotify") == true || user.permalink?.length == 22
            val isOtherExternalArtist = user.urn?.let {
                it.startsWith("deezer:") || it.startsWith("tidal:") || it.startsWith("qobuz:") || it.startsWith("vk:")
            } == true
            if (isOtherExternalArtist) return@launch
            val isSaved = dao.getArtist(userId) != null
            val spotifyId = if (isSpotifyArtist) user.permalink ?: user.urn?.removePrefix("spotify:artist:") else null
            val playerPrefs = spotifyId?.takeIf { it.isNotBlank() }?.let {
                com.alananasss.kittytune.data.local.PlayerPreferences(context)
            }
            // Publish the catalogue mapping before the saved-artist row becomes observable.
            if (!isSaved && spotifyId != null) playerPrefs?.saveSpotifyArtistMapping(userId, spotifyId)
            if (isSaved) {
                dao.deleteArtist(userId)
            } else {
                dao.insertArtist(
                    LocalArtist(
                        userId,
                        user.username ?: context.getString(R.string.menu_go_artist),
                        user.avatarUrl ?: "",
                        user.trackCount
                    )
                )
            }

            if (isSpotifyArtist) {
                if (spotifyId != null && playerPrefs != null) {
                    if (isSaved) {
                        playerPrefs.removeSpotifyArtistMapping(userId)
                        if (playerPrefs.isSpotifyArtistLiked(spotifyId)) {
                            playerPrefs.toggleLikeSpotifyArtist(spotifyId)
                        }
                    } else {
                        if (!playerPrefs.isSpotifyArtistLiked(spotifyId)) {
                            playerPrefs.toggleLikeSpotifyArtist(spotifyId)
                        }
                    }
                }
                _libraryUpdated.tryEmit(Unit)
                return@launch
            }

            val tokenManager = TokenManager(context)
            if (!tokenManager.isGuestMode()) {
                try {
                    if (isSaved) {
                        api.unfollowUser(userId)
                    } else {
                        val answer = api.followUser(userId)
                        // Refused (they blocked this account, or an age limit): not left in the library as followed.
                        if (!answer.followed(user.username) && answer.code() in 400..499) dao.deleteArtist(userId)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            _libraryUpdated.tryEmit(Unit)
        }
    }

    fun isArtistSavedFlow(artistId: Long) = database.downloadDao().getArtistFlow(artistId)
    fun getSavedArtists() = database.downloadDao().getAllSavedArtists()

    suspend fun isArtistSaved(artistId: Long): Boolean {
        return database.downloadDao().getArtist(artistId) != null
    }

    suspend fun saveArtist(user: User) {
        database.downloadDao().insertArtist(
            com.alananasss.kittytune.data.local.LocalArtist(
                user.numericId,
                user.username ?: "",
                user.avatarUrl ?: "",
                user.trackCount
            )
        )
    }

    suspend fun deleteArtist(artistId: Long) {
        database.downloadDao().deleteArtist(artistId)
    }

    private val followingsSyncMutex = Mutex()
    @Volatile
    private var lastFollowingsSyncCheckMs: Long = 0L

    private const val FOLLOWINGS_SYNC_PREFS = "kittytune_followings_sync_v1"
    private const val FOLLOWINGS_CHECK_COOLDOWN_MS = 2 * 60 * 1000L
    private const val FOLLOWINGS_PROFILE_TTL_MS = 6 * 60 * 60 * 1000L
    private const val FOLLOWINGS_FETCH_BATCH_SIZE = 100
    private const val FOLLOWINGS_FETCH_CONCURRENCY = 4
    private const val PREF_FOLLOWINGS_PROFILE_REFRESH_MS = "last_profile_refresh_ms"
    private const val PREF_FOLLOWINGS_USER_ID = "last_user_id"

    fun resetFollowingsSyncCache(ctx: Context? = if (::context.isInitialized) context else null) {
        lastFollowingsSyncCheckMs = 0L
        ctx?.getSharedPreferences(FOLLOWINGS_SYNC_PREFS, Context.MODE_PRIVATE)?.edit()?.clear()?.apply()
    }

    fun refreshFollowings(force: Boolean = false) {
        scope.launch {
            refreshFollowingsNow(force)
        }
    }

    suspend fun refreshFollowingsNow(force: Boolean = false) {
        if (!::context.isInitialized) return
        followingsSyncMutex.withLock {
            try {
                val tokenManager = TokenManager(context)
                if (tokenManager.isGuestMode()) return@withLock
                val now = System.currentTimeMillis()
                if (!force && now - lastFollowingsSyncCheckMs < FOLLOWINGS_CHECK_COOLDOWN_MS) {
                    return@withLock
                }

                val syncedViaMobile = runCatching {
                    syncFollowingsViaMobile(force = force, now = now)
                }.onFailure { e ->
                    if (e is CancellationException) throw e
                }.getOrDefault(false)

                if (syncedViaMobile) {
                    lastFollowingsSyncCheckMs = now
                    return@withLock
                }

                syncFollowingsViaGraphQl(now = now)
                lastFollowingsSyncCheckMs = now
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private suspend fun syncFollowingsViaMobile(force: Boolean, now: Long): Boolean {
        val followedIds = LinkedHashSet<Long>()
        val firstPage = api.getMyFollowingUrnsMobile()
        firstPage.collection.forEach { item ->
            com.alananasss.kittytune.data.network.parseSoundCloudUrnId(item.targetUrn)
                .takeIf { it > 0L }
                ?.let(followedIds::add)
        }
        var nextUrl = firstPage.nextUrl
        var pageCount = 0
        while (!nextUrl.isNullOrBlank() && pageCount < 20) {
            val nextPage = api.getMobileFollowingsNextPage(nextUrl)
            nextPage.collection.forEach { item ->
                com.alananasss.kittytune.data.network.parseSoundCloudUrnId(item.targetUrn)
                    .takeIf { it > 0L }
                    ?.let(followedIds::add)
            }
            nextUrl = nextPage.nextUrl
            pageCount++
        }

        val orderedIds = followedIds.toList()
        if (orderedIds.isEmpty()) return true

        val dao = database.downloadDao()
        val existingById = dao.getAllSavedArtists().first().associateBy { it.id }
        val prefs = context.getSharedPreferences(FOLLOWINGS_SYNC_PREFS, Context.MODE_PRIVATE)
        val lastProfileRefreshMs = prefs.getLong(PREF_FOLLOWINGS_PROFILE_REFRESH_MS, 0L)
        val cachedUserId = prefs.getLong(PREF_FOLLOWINGS_USER_ID, 0L)
        val currentUserId = LikeRepository.lastSyncedUserId() ?: 0L
        val userChanged = currentUserId > 0L && cachedUserId > 0L && currentUserId != cachedUserId
        val missingIds = orderedIds.filter { it !in existingById }
        val shouldRefreshAll = force ||
            existingById.isEmpty() ||
            userChanged ||
            (now - lastProfileRefreshMs >= FOLLOWINGS_PROFILE_TTL_MS)

        if (!shouldRefreshAll && missingIds.isEmpty()) {
            return true
        }

        val idsToFetch = if (shouldRefreshAll) orderedIds else missingIds
        val fetchedUsers = fetchMobileUsersByIds(idsToFetch)
        val artistsToInsert = idsToFetch.mapIndexedNotNull { index, id ->
            val user = fetchedUsers[id] ?: return@mapIndexedNotNull null
            com.alananasss.kittytune.data.local.LocalArtist(
                id = id,
                username = user.username ?: "",
                avatarUrl = user.avatarUrl ?: "",
                trackCount = user.trackCount,
                savedAt = now - (index * 1000L)
            )
        }
        if (artistsToInsert.isNotEmpty()) {
            dao.insertArtists(artistsToInsert)
        }

        if (shouldRefreshAll) {
            prefs.edit().apply {
                putLong(PREF_FOLLOWINGS_PROFILE_REFRESH_MS, now)
                if (currentUserId > 0L) {
                    putLong(PREF_FOLLOWINGS_USER_ID, currentUserId)
                }
            }.apply()
        }
        return true
    }

    private suspend fun fetchMobileUsersByIds(ids: List<Long>): Map<Long, User> = coroutineScope {
        if (ids.isEmpty()) return@coroutineScope emptyMap()
        val semaphore = Semaphore(FOLLOWINGS_FETCH_CONCURRENCY)
        val chunks = ids.chunked(FOLLOWINGS_FETCH_BATCH_SIZE)
        val fetched = chunks.map { chunk ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val urns = chunk.map { "soundcloud:users:$it" }
                    api.fetchUsersMobile(
                        com.alananasss.kittytune.data.network.MobileUrnsFetchRequest(urns)
                    ).collection.map { it.toDomainUser() }
                }
            }
        }.awaitAll().flatten()
        fetched.filter { it.numericId != 0L }.associateBy { it.numericId }
    }

    private suspend fun syncFollowingsViaGraphQl(now: Long) {
        val me = api.getMePreferMobile()
        val allFollowings = mutableListOf<User>()

        var nextCursor: String? = null
        val userSchema =
            "urn permalink username avatarUrl firstName lastName city country countryCode tracksCount playlistCount followersCount followingsCount verified isPro description userAvatarUrlTemplate visualUrlTemplate stationUrns createdAt badges"
        val followingsQuery =
            "query UserFollowingsQuery(\$input: UserFollowsInput!) { userFollowings(input: \$input) { pageInfo { endCursor } items { user { $userSchema } } } }"

        val req = GraphQlFollowsRequest(
            operationName = "UserFollowingsQuery",
            query = followingsQuery,
            variables = GraphQlFollowsVariables(
                input = GraphQlFollowsInput(
                    urn = "soundcloud:users:${me.id}",
                    first = 200,
                    after = null
                )
            )
        )
        val firstPage = api.getUserFollowingsGraphQL(req)
        val result = firstPage.data?.userFollowings
        result?.items?.forEach { it.user?.let { u -> allFollowings.add(u) } }
        nextCursor = result?.pageInfo?.endCursor

        var safetyCount = 0
        while (nextCursor != null && safetyCount < 20) {
            val nextReq = req.copy(
                variables = GraphQlFollowsVariables(
                    input = GraphQlFollowsInput(
                        urn = "soundcloud:users:${me.id}",
                        first = 200,
                        after = nextCursor
                    )
                )
            )
            val page = api.getUserFollowingsGraphQL(nextReq)
            val pageResult = page.data?.userFollowings
            pageResult?.items?.forEach { it.user?.let { u -> allFollowings.add(u) } }
            nextCursor = pageResult?.pageInfo?.endCursor
            safetyCount++
        }

        val dao = database.downloadDao()
        val artistsToInsert = allFollowings.filter { it.numericId != 0L }.mapIndexed { index, user ->
            com.alananasss.kittytune.data.local.LocalArtist(
                id = user.numericId,
                username = user.username ?: "",
                avatarUrl = user.avatarUrl ?: "",
                trackCount = user.trackCount,
                savedAt = now - (index * 1000L)
            )
        }
        if (artistsToInsert.isNotEmpty()) {
            dao.insertArtists(artistsToInsert)
        }
        context.getSharedPreferences(FOLLOWINGS_SYNC_PREFS, Context.MODE_PRIVATE)
            .edit().putLong(PREF_FOLLOWINGS_PROFILE_REFRESH_MS, now).apply()
    }

    suspend fun hydrateTracksIfNeeded(tracks: List<Track>): List<Track> {
        val incompleteIds = tracks.filter {
            it.isSoundCloudCatalogTrack &&
            (it.title.isNullOrBlank() || it.user == null || it.media == null ||
             (it.durationMs != null && it.durationMs in 1..45000L && it.fullDuration == null) ||
             ((it.isGoPlus || it.isSnipped) && it.fullDuration == null))
        }.map { it.id }.distinct()

        if (incompleteIds.isEmpty()) return tracks

        val fetchedMap = fetchTrackBatches<Track>(incompleteIds, { it.id }) { api.fetchTracksByIdStringMobile(it) }
        return if (fetchedMap.isNotEmpty()) {
            tracks.map { fetchedMap[it.id] ?: it }
        } else {
            tracks
        }
    }

    /** Saves [playlist] with all its [tracks] in the library and downloads the [chosen] ones. */
    fun downloadPlaylist(playlist: Playlist, tracks: List<Track>, chosen: List<Track> = tracks) {
        val folderName = sanitizeFilename(playlist.title ?: "Playlist_${playlist.id}")
        downloadBatch(chosen, playlist.id, playlist.title.orEmpty(), playlist.artworkUrl ?: playlist.calculatedArtworkUrl, folderName) {
            importPlaylistToLibrary(playlist, hydrateTracksIfNeeded(tracks), isDownloaded = true)
        }
    }

    /** Downloads [tracks] in their order. [prepare] runs first, inside the download, so stopping it stops that too. */
    fun downloadBatch(
        tracks: List<Track>,
        batchId: Long,
        title: String,
        cover: String? = null,
        subFolderName: String? = null,
        prepare: suspend () -> Unit = {},
    ) {
        val chosen = tracks.distinctBy { it.id }
        if (chosen.isEmpty() || isPlaylistDownloading(batchId)) return
        AutoDownloadLibrary.takenByHand(chosen.map { it.id })
        _batches.update { it + (batchId to DownloadBatch(batchId, title, cover, chosen.size)) }

        val batchJob = scope.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext[Job]!!
            try {
                prepare()
                runDownloads(
                    items = hydrateTracksIfNeeded(chosen),
                    workers = CONCURRENT_DOWNLOAD_LIMIT,
                    gate = downloadSemaphore,
                    isPaused = {
                        // One message and a pause, rather than one failure for every song left.
                        if (!hasEnoughFreeStorage() && _batches.value[batchId]?.paused == false) {
                            pauseBatch(batchId)
                            launch(Dispatchers.Main) { showMessage(context.getString(R.string.error_not_enough_space)) }
                        }
                        _batches.value[batchId]?.paused == true
                    },
                    awaitResumed = { _batches.first { it[batchId]?.paused != true } },
                ) { track ->
                    if (!isTrackSaved(track.id) && !DownloadStorageLimit.hasRoom(track)) {
                        if (_batches.value[batchId]?.paused == false) {
                            pauseBatch(batchId)
                            withContext(Dispatchers.Main) { showMessage(context.getString(R.string.download_limit_reached)) }
                        }
                        return@runDownloads false
                    }
                    updateBatch(batchId, self) { it.copy(running = it.running + track.id) }
                    if (!isTrackSaved(track.id)) {
                        coroutineScope {
                            val download = startDownloadJob(track, subFolderName, this, quiet = true)
                            try {
                                download.join()
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                // Stopped just as this one began: cancelBatch() may not have seen it.
                                download.cancel()
                                throw e
                            }
                        }
                    }
                    val saved = isTrackSaved(track.id)
                    val offline = !saved && !com.alananasss.kittytune.utils.NetworkUtils.isInternetAvailable(context)
                    updateBatch(batchId, self) {
                        it.copy(
                            running = it.running - track.id,
                            done = it.done + if (saved) 1 else 0,
                            failed = it.failed + if (saved || offline) 0 else 1,
                            paused = it.paused || offline,
                        )
                    }
                    !offline
                }

                val result = _batches.value[batchId]
                if (batchId != LIKES_BATCH_ID && (result?.done ?: 0) > 0) database.downloadDao().setPlaylistDownloaded(batchId, true)
                val failed = result?.failed ?: 0
                if (failed > 0) withContext(Dispatchers.Main) { showMessage(context.getString(R.string.download_failed_count, failed)) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // cancelBatch() cancels the batch job; swallowing it here made the batch finish
                // "normally" with half the tracks missing. Rethrown so cancellation is honoured.
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                // A stopped batch can end after the next one for the same list has begun; that one is not its to clear.
                if (activePlaylistJobs.remove(batchId, self)) _batches.update { it - batchId }
                _storageTrigger.update { it + 1 }
                _libraryUpdated.tryEmit(Unit)
            }
        }
        activePlaylistJobs[batchId] = batchJob
        batchJob.start()
    }

    /**
     * The run of [AutoDownloadLibrary], shown and paused like any other list. Slower than one asked for, to leave the
     * network to the music being played. Returns when it is over or [endBatch] cut it short.
     */
    internal suspend fun downloadAutomatically(
        tracks: List<AutoTrack>,
        mayStart: suspend (Track) -> Boolean,
        onDone: suspend (Track, Boolean) -> Unit,
    ) {
        val batchId = AutoDownloadLibrary.BATCH_ID
        if (tracks.isEmpty() || isPlaylistDownloading(batchId)) return
        val title = context.getString(R.string.auto_download_title)
        _batches.update { it + (batchId to DownloadBatch(batchId, title, tracks.first().track.artworkUrl, tracks.size)) }
        val run = scope.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext[Job]!!
            try {
                // A few at a time: the whole library's details at once would be a lot to ask before the first song.
                for (part in tracks.chunked(50)) {
                    if (!mayStart(part.first().track)) break
                    val folders = part.associate { it.track.id to it.folder }
                    runDownloads(
                        items = hydrateTracksIfNeeded(part.map { it.track }),
                        workers = 2,
                        gate = downloadSemaphore,
                        isPaused = { _batches.value[batchId]?.paused == true },
                        awaitResumed = { _batches.first { it[batchId]?.paused != true } },
                    ) { track ->
                        // Someone is fetching it by hand, or the run is over.
                        if (isTrackDownloading(track.id) || !hasEnoughFreeStorage() || !mayStart(track)) return@runDownloads true
                        updateBatch(batchId, self) { it.copy(running = it.running + track.id) }
                        if (!isTrackSaved(track.id)) {
                            val download = startDownloadJob(track, folders[track.id], quiet = true)
                            try {
                                download.join()
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                cancelDownload(track.id)
                                throw e
                            }
                        }
                        val saved = isTrackSaved(track.id)
                        updateBatch(batchId, self) {
                            it.copy(running = it.running - track.id, done = it.done + if (saved) 1 else 0, failed = it.failed + if (saved) 0 else 1)
                        }
                        onDone(track, saved)
                        true
                    }
                }
            } finally {
                if (activePlaylistJobs.remove(batchId, self)) _batches.update { it - batchId }
                _storageTrigger.update { it + 1 }
                _libraryUpdated.tryEmit(Unit)
            }
        }
        activePlaylistJobs[batchId] = run
        run.start()
        try {
            run.join()
        } catch (e: kotlinx.coroutines.CancellationException) {
            endBatch(batchId)
            throw e
        }
    }

    /** Keeps this device's copy of an automatically downloaded playlist like the playlist itself. */
    internal suspend fun storeAutomaticPlaylist(playlist: Playlist, tracks: List<Track>, complete: Boolean) {
        val dao = database.downloadDao()
        persistPlaylistToLibrary(playlist, tracks, isDownloaded = true)
        if (complete) {
            val held = tracks.mapTo(HashSet()) { it.id }
            dao.getTracksForPlaylistSync(playlist.id).filter { it.id !in held && PlaylistTrackEdits.isSoundCloudTrack(it.id, it.source) }.forEach { dao.removeTrackFromPlaylist(playlist.id, it.id) }
        }
    }

    internal fun folderOf(playlist: Playlist): String = sanitizeFilename(playlist.title ?: "Playlist_${playlist.id}")

    private fun updateBatch(batchId: Long, job: Job, change: (DownloadBatch) -> DownloadBatch) {
        if (activePlaylistJobs[batchId] !== job) return
        _batches.update { all -> all[batchId]?.let { all + (batchId to change(it)) } ?: all }
    }

    private fun setBatchPaused(batchId: Long, paused: Boolean) =
        _batches.update { all -> all[batchId]?.let { all + (batchId to it.copy(paused = paused)) } ?: all }

    /** Lets the songs in flight finish and starts no other until [resumeBatch]. */
    fun pauseBatch(batchId: Long) = setBatchPaused(batchId, true)
    fun resumeBatch(batchId: Long) = setBatchPaused(batchId, false)

    private suspend fun isTrackSaved(trackId: Long) = !database.downloadDao().getTrack(trackId)?.localAudioPath.isNullOrEmpty()

    private fun showMessage(message: String) = android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()

    fun hasEnoughFreeStorage(minBytes: Long = 25L * 1024 * 1024): Boolean {
        return try {
            val freeSpace = context.cacheDir.usableSpace
            freeSpace > minBytes
        } catch (e: Exception) {
            true
        }
    }

    fun downloadTrack(track: Track) {
        AutoDownloadLibrary.takenByHand(listOf(track.id))
        if (activeJobs.containsKey(track.id)) return
        scope.launch {
            val existing = database.downloadDao().getTrack(track.id)
            if (existing != null && existing.localAudioPath.isNotEmpty()) {
                return@launch
            }
            val trackToDownload = hydrateTracksIfNeeded(listOf(track)).firstOrNull() ?: track
            _singleDownloads.update { it + (track.id to trackToDownload) }
            startDownloadJob(trackToDownload).invokeOnCompletion { _singleDownloads.update { it - track.id } }
        }
    }

    /**
     * Downloads [track] again because its file cannot be played, once per session and without saying anything: the
     * song is being streamed meanwhile. The damaged file stays until there is something to replace it.
     */
    internal fun repairDownload(track: Track) {
        if (!com.alananasss.kittytune.utils.NetworkUtils.isInternetAvailable(context) || isTrackDownloading(track.id)) return
        scope.launch {
            val saved = database.downloadDao().getTrack(track.id) ?: return@launch
            if (saved.localAudioPath.isEmpty() || saved.isUserLocalMedia || !DownloadHealth.claimRepair(track.id)) return@launch
            Log.w("DownloadManager", "Download of ${track.id} cannot be played; fetching it again")
            val trackToDownload = hydrateTracksIfNeeded(listOf(track)).firstOrNull() ?: track
            startDownloadJob(trackToDownload, repair = true)
        }
    }

    private fun startDownloadJob(
        track: Track,
        subFolderName: String? = null,
        parentScope: CoroutineScope? = null,
        repair: Boolean = false,
        quiet: Boolean = repair,
    ): Job {
        val launchScope = parentScope ?: scope
        val job = launchScope.launch {
            if (!hasEnoughFreeStorage()) {
                Log.e("DownloadManager", "Not enough storage space to download track: ${track.title}")
                if (!quiet) withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.error_not_enough_space),
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
                return@launch
            }
            if (!repair && !DownloadStorageLimit.reserve(track)) {
                if (!quiet) withContext(Dispatchers.Main) { showMessage(context.getString(R.string.download_limit_reached)) }
                return@launch
            }

            var tempAudioFile: File? = null
            var tempImageFile: File? = null
            var taggedAudioFile: File? = null

            try {
                _downloadProgress.update { it + (track.id to 0) }

                val resolvedStream = StreamResolver.resolveStreamWithDrm(context, track, forDownload = true)
                val streamUrl = resolvedStream?.url
                val licenseAuthToken = resolvedStream?.licenseAuthToken

                if (streamUrl == null) {
                    Log.e("DownloadManager", "Failed to resolve stream URL for track: ${track.title}")
                    throw Exception("Cannot resolve stream URL for download")
                }

                val isHlsStream = streamUrl.contains(".m3u8") || streamUrl.contains("hls")

                if (isHlsStream) {
                    val internalArtFile = File(context.filesDir, "art_${track.id}.jpg")
                    tempImageFile = File(context.cacheDir, "temp_art_${track.id}.jpg")
                    val resolvedArtUrl = saveArtworkForTrack(track, tempImageFile, internalArtFile)

                    val cache = ExoCacheManager.getCache(context)
                    val upstreamFactory = androidx.media3.datasource.DefaultHttpDataSource.Factory()
                        .setUserAgent(com.alananasss.kittytune.utils.Config.USER_AGENT)
                        .setAllowCrossProtocolRedirects(true)

                    val cacheDataSourceFactory = androidx.media3.datasource.cache.CacheDataSource.Factory()
                        .setCache(cache)
                        .setUpstreamDataSourceFactory(upstreamFactory)
                        .setFlags(androidx.media3.datasource.cache.CacheDataSource.FLAG_BLOCK_ON_CACHE)

                    // The license comes first: without it the audio could be stored but never opened, and
                    // the track would be listed as downloaded while refusing to play.
                    val storedLicense = when {
                        licenseAuthToken.isNullOrEmpty() -> null
                        resolvedStream.source == "local" -> licenseAuthToken
                        else -> OfflineDrmLicenses.acquire(
                            context = context,
                            manifestUrl = streamUrl,
                            dataSource = upstreamFactory,
                            authorization = StreamResolver.drmAuthorization(
                                context, licenseAuthToken, resolvedStream.transcodingUrl
                            ),
                        )
                    }

                    // The new audio is stored under the same folder of the cache as the old, so the old goes first.
                    // Everything that can be refused has been granted by now.
                    if (repair) {
                        database.downloadDao().getTrack(track.id)?.localAudioPath
                            ?.takeIf { it.startsWith(HlsDownload.SCHEME) }?.let(::deleteFileByPath)
                    }

                    val downloader = androidx.media3.exoplayer.hls.offline.HlsDownloader(
                        androidx.media3.common.MediaItem.fromUri(streamUrl),
                        cacheDataSourceFactory,
                        Dispatchers.IO.asExecutor()
                    )
                    activeHlsDownloaders[track.id] = downloader

                    try {
                        downloader.download { contentLength, bytesDownloaded, percentDownloaded ->
                            if (isActive) {
                                _downloadProgress.update { c -> c + (track.id to percentDownloaded.toInt()) }
                            }
                        }
                    } finally {
                        activeHlsDownloaders.remove(track.id)
                    }

                    val existingTrack = database.downloadDao().getTrack(track.id)
                    val creationTimestamp = existingTrack?.downloadedAt ?: System.currentTimeMillis()

                    val exoPath = HlsDownload(track.id, streamUrl, storedLicense).toPath()
                    val finalLocalArtworkPath = if (internalArtFile.exists() && internalArtFile.length() > 0) internalArtFile.absolutePath else ""
                    val finalArtworkUrl = if (resolvedArtUrl.startsWith("http")) resolvedArtUrl else (existingTrack?.artworkUrl?.takeIf { it.startsWith("http") } ?: track.artworkUrl ?: "")

                    val localTrack = LocalTrack(
                        id = track.id,
                        title = track.title ?: context.getString(R.string.untitled_track),
                        artist = track.displayArtist.ifBlank { track.user?.username ?: context.getString(R.string.unknown_artist) },
                        artworkUrl = finalArtworkUrl,
                        duration = track.actualDurationMs,
                        localAudioPath = exoPath,
                        localArtworkPath = finalLocalArtworkPath,
                        downloadedAt = creationTimestamp,
                        source = track.source ?: "soundcloud",
                        permalinkUrl = track.permalinkUrl,
                        ownerId = track.user?.id ?: 0L,
                        secretToken = track.secretToken
                    )

                    val dao = database.downloadDao()
                    if (existingTrack == null) {
                        dao.insertTrack(localTrack)
                    } else {
                        dao.updateTrack(localTrack)
                    }

                    OfflineDrmLicenses.onDownloaded(track.id)
                    DownloadHealth.onDownloaded(track.id)
                    existingTrack?.localAudioPath?.takeIf {
                        !it.startsWith(HlsDownload.SCHEME) && !existingTrack.isUserLocalMedia
                    }?.let(::deleteFileByPath)

                    _storageTrigger.update { it + 1 }
                    AudioScannerManager.scanDownloadedTracks(context)
                    if (!repair) withContext(Dispatchers.Main) {
                        AchievementManager.increment("download_100")
                        AchievementManager.increment("download_1000")
                    }

                    try {
                        tempImageFile.delete()
                    } catch (e: Exception) {
                    }

                    _downloadProgress.update { it - track.id }
                    activeJobs.remove(track.id)
                    return@launch
                }

                val isDeezerStream = streamUrl.startsWith("deezer-audio://") || streamUrl.startsWith("metrofuse-deezer://")
                val isDeezerFlac = isDeezerStream && (streamUrl.contains("format=FLAC", ignoreCase = true) || streamUrl.contains(".flac", ignoreCase = true) || streamUrl.contains("quality=FLAC", ignoreCase = true))
                val isYoutubeStream = resolvedStream?.source == "youtube" || streamUrl.contains("googlevideo.com") || track.source == "youtube"
                val ext = when {
                    isDeezerFlac -> "flac"
                    isYoutubeStream -> "m4a"
                    else -> "mp3"
                }
                val mime = when {
                    isDeezerFlac -> "audio/flac"
                    isYoutubeStream -> "audio/mp4"
                    else -> "audio/mpeg"
                }

                tempAudioFile = File(context.cacheDir, "temp_${track.id}.$ext")
                tempImageFile = File(context.cacheDir, "temp_art_${track.id}.jpg")
                taggedAudioFile = File(context.cacheDir, "tagged_${track.id}.$ext")
                val internalArtFile = File(context.filesDir, "art_${track.id}.jpg")

                FileOutputStream(tempAudioFile).use { fos ->
                    if (isDeezerStream) {
                        com.alananasss.kittytune.audio.providers.deezer.DeezerAudioProvider.downloadDecryptedStream(
                            android.net.Uri.parse(streamUrl),
                            fos,
                        ) { p ->
                            if (isActive) {
                                _downloadProgress.update { c -> c + (track.id to p) }
                            }
                        }
                    } else {
                        downloadFileToStream(streamUrl, fos) { p ->
                            if (isActive) {
                                _downloadProgress.update { c -> c + (track.id to p) }
                            }
                        }
                    }
                }
                if (!DownloadHealth.canPlay(context, tempAudioFile.absolutePath)) {
                    throw java.io.IOException("The downloaded audio of ${track.id} cannot be played")
                }
                val resolvedArtUrl = saveArtworkForTrack(track, tempImageFile, internalArtFile)

                if (ext == "mp3") {
                    try {
                        val mp3file = Mp3File(tempAudioFile)
                        val id3v2Tag = if (mp3file.hasId3v2Tag()) mp3file.id3v2Tag else ID3v24Tag()
                        mp3file.id3v2Tag = id3v2Tag
                        id3v2Tag.title = track.title ?: context.getString(R.string.untitled_track)
                        id3v2Tag.artist = track.displayArtist.ifBlank { track.user?.username ?: context.getString(R.string.unknown_artist) }
                        id3v2Tag.album =
                            if (subFolderName != null) subFolderName else context.getString(R.string.app_name)
                        id3v2Tag.comment = context.getString(R.string.download_comment)
                        if (tempImageFile.exists() && tempImageFile.length() > 0) {
                            val imageBytes = tempImageFile.readBytes()
                            id3v2Tag.setAlbumImage(imageBytes, "image/jpeg")
                        }
                        mp3file.save(taggedAudioFile.absolutePath)
                    } catch (e: Exception) {
                        tempAudioFile.copyTo(taggedAudioFile, overwrite = true)
                    }
                } else {
                    tempAudioFile.copyTo(taggedAudioFile, overwrite = true)
                }

                val finalFileName = DownloadFiles.name(
                    track.id,
                    track.displayArtist.ifBlank { track.user?.username ?: context.getString(R.string.generic_artist) },
                    track.title ?: context.getString(R.string.generic_title),
                    ext,
                )
                val audioPath = storeDownloadFile(taggedAudioFile, finalFileName, mime, subFolderName)

                val existingTrack = database.downloadDao().getTrack(track.id)
                val creationTimestamp = existingTrack?.downloadedAt ?: System.currentTimeMillis()
                val finalLocalArtworkPath = if (internalArtFile.exists() && internalArtFile.length() > 0) internalArtFile.absolutePath else ""
                val finalArtworkUrl = if (resolvedArtUrl.startsWith("http")) resolvedArtUrl else (existingTrack?.artworkUrl?.takeIf { it.startsWith("http") } ?: track.artworkUrl ?: "")

                val fileDuration = try {
                    val mmr = android.media.MediaMetadataRetriever()
                    mmr.setDataSource(taggedAudioFile.absolutePath)
                    val durStr = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                    mmr.release()
                    durStr?.toLongOrNull() ?: 0L
                } catch (_: Exception) { 0L }

                val effectiveDuration = if (fileDuration > 0L) {
                    fileDuration
                } else {
                    track.actualDurationMs
                }

                val localTrack = LocalTrack(
                    id = track.id,
                    title = track.title ?: context.getString(R.string.untitled_track),
                    artist = track.displayArtist.ifBlank { track.user?.username ?: context.getString(R.string.unknown_artist) },
                    artworkUrl = finalArtworkUrl,
                    duration = effectiveDuration,
                    localAudioPath = audioPath,
                    localArtworkPath = finalLocalArtworkPath,
                    downloadedAt = creationTimestamp,
                    source = track.source ?: "soundcloud",
                    permalinkUrl = track.permalinkUrl,
                    ownerId = track.user?.id ?: 0L,
                    secretToken = track.secretToken
                )

                val dao = database.downloadDao()
                if (existingTrack == null) {
                    dao.insertTrack(localTrack)
                } else {
                    dao.updateTrack(localTrack)
                }
                OfflineDrmLicenses.onDownloaded(track.id)
                DownloadHealth.onDownloaded(track.id)
                existingTrack?.localAudioPath?.takeIf { it != audioPath && !existingTrack.isUserLocalMedia }
                    ?.let(::deleteFileByPath)

                _storageTrigger.update { it + 1 }
                AudioScannerManager.scanDownloadedTracks(context)

                if (!repair) withContext(Dispatchers.Main) {
                    AchievementManager.increment("download_100")
                    AchievementManager.increment("download_1000")
                }

            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                try {
                    tempAudioFile?.let { if (it.exists()) it.delete() }
                    tempImageFile?.let { if (it.exists()) it.delete() }
                    taggedAudioFile?.let { if (it.exists()) it.delete() }
                } catch (e: Exception) {
                }

                _downloadProgress.update { it - track.id }
                activeJobs.remove(track.id)
            }
        }
        activeJobs[track.id] = job
        job.invokeOnCompletion { DownloadStorageLimit.release(track.id) }
        return job
    }

    private suspend fun saveArtworkForTrack(track: Track, tempImageFile: File, internalArtFile: File): String {
        var url = track.catalogArtwork.ifBlank { track.artworkUrl ?: "" }
        if (url.startsWith("/") || url.startsWith("file://")) {
            val localFile = File(url.removePrefix("file://"))
            if (!localFile.exists() || localFile.length() == 0L) {
                url = ""
            }
        }
        if (url.contains("picsum.photos")) {
            url = ""
        }

        if (url.isEmpty() && track.isSoundCloudCatalogTrack) {
            try {
                val online = api.fetchTrackByIdMobile(track.id, track.secretToken)
                if (online != null) {
                    url = online.fullResArtwork
                }
            } catch (e: Exception) {
                Log.e("DownloadManager", "Failed to fetch online artwork for ${track.id}", e)
            }
        }

        if (url.startsWith("http://") || url.startsWith("https://")) {
            try {
                FileOutputStream(tempImageFile).use { fos ->
                    downloadFileToStream(url, fos) { _ -> }
                }
                if (tempImageFile.exists() && tempImageFile.length() > 0) {
                    tempImageFile.copyTo(internalArtFile, overwrite = true)
                }
            } catch (e: Exception) {
                Log.e("DownloadManager", "Failed to download artwork from $url", e)
            }
        } else if (url.isNotEmpty()) {
            try {
                val cleanPath = url.removePrefix("file://")
                val srcFile = File(cleanPath)
                if (srcFile.exists() && srcFile.length() > 0) {
                    srcFile.copyTo(tempImageFile, overwrite = true)
                    srcFile.copyTo(internalArtFile, overwrite = true)
                }
            } catch (e: Exception) {
                Log.e("DownloadManager", "Failed to copy local artwork from $url", e)
            }
        }
        return url
    }

    private suspend fun downloadFileToStream(url: String, outputStream: OutputStream, onProgress: (Int) -> Unit) {
        if (YoutubeAudioResolver.download(url, client, outputStream, onProgress)) return
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", com.alananasss.kittytune.utils.Config.USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw Exception("HTTP Error ${response.code}")
            val body = response.body ?: throw Exception(context.getString(R.string.error_empty_body))
            val total = body.contentLength()

            body.byteStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                var copied = 0L
                var read: Int
                var lastReportedProgress = -1
                while (input.read(buffer).also { read = it } >= 0) {
                    outputStream.write(buffer, 0, read)
                    copied += read
                    if (total > 0) {
                        val progress = ((copied * 100) / total).toInt()
                        // Only report progress if it changed by at least 1% to reduce emissions
                        if (progress != lastReportedProgress) {
                            onProgress(progress)
                            lastReportedProgress = progress
                        }
                    }
                }
                outputStream.flush()
            }
        }
    }

    /** The playlists this device knows [trackId] is in. */
    suspend fun playlistsHolding(trackId: Long): Set<Long> = database.downloadDao().playlistsWithTrack(trackId).toSet()

    /**
     * Deletes the download of [trackId]. The song itself is still there, so the queue keeps it and streams it from
     * now on; only a file of the user's own, which plays from nowhere else, leaves the queue with its row.
     */
    fun deleteTrack(trackId: Long) {
        AutoDownloadLibrary.deletedByHand(trackId)
        // A download still running, a repair for one, would bring back what is being deleted.
        if (isTrackDownloading(trackId)) cancelDownload(trackId)
        _trackRemovedFromPlaylist.tryEmit(-2L to trackId)
        scope.launch {
            if (trackId == 0L) return@launch
            val dao = database.downloadDao()
            val track = dao.getTrack(trackId)
            if (track != null) {
                if (!track.isUserLocalMedia) {
                    deleteFileByPath(track.localAudioPath)
                    deleteFileByPath(track.localArtworkPath)
                }
                val refCount = dao.getPlaylistRefCount(trackId)
                if (refCount > 0) {
                    dao.updateTrack(track.copy(localAudioPath = "", localArtworkPath = ""))
                    dao.cleanEmptyDownloadedPlaylists()
                } else {
                    dao.deleteTrack(trackId)
                }
                if (track.isUserLocalMedia) MusicManager.notifyTrackDeleted(trackId)
            }
            dao.cleanUnreferencedEmptyTracks()
            _storageTrigger.update { it + 1 }
            _libraryUpdated.tryEmit(Unit)
        }
    }

    fun cancelDownload(trackId: Long) {
        activeJobs[trackId]?.cancel()
        activeJobs.remove(trackId)
        activeHlsDownloaders.remove(trackId)?.cancel()
        _downloadProgress.update { it - trackId }
        try {
            context.cacheDir.listFiles { file -> DownloadTemporaryFiles.belongsTo(file.name, trackId) }?.forEach { it.delete() }
        } catch (e: Exception) {
        }
        _storageTrigger.update { it + 1 }
        _libraryUpdated.tryEmit(Unit)
    }

    fun isPlaylistDownloading(playlistId: Long): Boolean = _batches.value.containsKey(playlistId)
    fun isTrackDownloading(trackId: Long): Boolean = activeJobs.containsKey(trackId)
    suspend fun getLocalTrack(id: Long): LocalTrack? = database.downloadDao().getTrack(id)

    private suspend fun insertPlaylistMembers(
        dao: DownloadDao,
        playlistId: Long,
        tracks: List<Track>,
        baseTime: Long? = null,
    ) = database.withTransaction {
        val existing = tracks.map { it.id }.distinct().chunked(900)
            .flatMap { dao.playlistTracksById(it) }.associateByTo(HashMap()) { it.id }
        val missing = ArrayList<LocalTrack>()
        val repeated = ArrayList<Track>()
        val added = HashSet<Long>()
        val refs = ArrayList<PlaylistTrackCrossRef>(tracks.size)
        tracks.forEachIndexed { index, track ->
            val saved = existing[track.id]
            if (!added.add(track.id)) {
                repeated.add(track)
            } else if (saved == null) {
                val row = LocalTrack(
                    id = track.id,
                    title = track.title ?: context.getString(R.string.untitled_track),
                    artist = track.displayArtist.ifBlank { track.user?.username ?: context.getString(R.string.unknown_artist) },
                    artworkUrl = track.fullResArtwork,
                    duration = track.actualDurationMs,
                    localAudioPath = "",
                    localArtworkPath = "",
                    source = track.source ?: "soundcloud",
                    permalinkUrl = track.permalinkUrl,
                    ownerId = track.user?.id ?: 0L,
                    secretToken = track.secretToken
                )
                missing.add(row)
                existing[track.id] = row
            } else {
                existing[track.id] = updateStubTrackIfNeeded(dao, saved, track)
            }
            refs.add(if (baseTime == null) PlaylistTrackCrossRef(playlistId, track.id)
                else PlaylistTrackCrossRef(playlistId, track.id, addedAt = baseTime + index))
        }
        if (missing.isNotEmpty()) dao.insertMissingTracks(missing)
        for (track in repeated) {
            existing[track.id] = updateStubTrackIfNeeded(dao, existing.getValue(track.id), track)
        }
        if (refs.isNotEmpty()) {
            dao.insertMissingRefs(refs)
            com.alananasss.kittytune.ui.library.PlaylistDetailCache.songsChanged(playlistId)
        }
    }

    fun addTracksToPlaylistBulk(playlistId: Long, tracks: List<Track>) {
        // Only SoundCloud tracks go to SoundCloud, and only they count against its 500.
        val soundCloudIds = tracks.filter { it.isSoundCloudCatalogTrack }.map { it.id }.distinct()
        if (playlistId > 0) PlaylistTrackEdits.startAdding(playlistId, soundCloudIds)
        scope.launch {
            val hydratedTracks = hydrateTracksIfNeeded(tracks)
            val dao = database.downloadDao()
            val alreadyLocal = dao.memberIds(playlistId).toHashSet()
            // One millisecond apart: the list is read back in the order of these times.
            insertPlaylistMembers(dao, playlistId, hydratedTracks, baseTime = System.currentTimeMillis())

            var playlist = dao.getPlaylist(playlistId)
            val finalTrackCount = dao.memberCount(playlistId)
            if (playlist != null) {
                dao.updatePlaylist(playlist.copy(trackCount = finalTrackCount))
            } else {
                playlist = LocalPlaylist(
                    id = playlistId,
                    title = context.getString(R.string.untitled_track),
                    artist = context.getString(R.string.me_artist),
                    artworkUrl = "",
                    trackCount = finalTrackCount,
                    isUserCreated = true
                )
                dao.insertPlaylist(playlist)
            }
            _libraryUpdated.tryEmit(Unit)

            SyncPlaylists.added(playlistId, hydratedTracks.map { it.id }.filter { it !in alreadyLocal })
            appendOnSoundCloud(playlistId, soundCloudIds, soundCloudIds.filter { it !in alreadyLocal })
            _storageTrigger.update { it + 1 }
            _libraryUpdated.tryEmit(Unit)
        }
    }

    /** Stops the download of a list. The songs already saved stay. */
    /** Stops a list's download, for the automatic one until the app starts again. */
    fun cancelBatch(batchId: Long) {
        if (batchId == AutoDownloadLibrary.BATCH_ID) AutoDownloadLibrary.stoppedByHand()
        endBatch(batchId)
    }

    internal fun endBatch(batchId: Long) {
        activePlaylistJobs.remove(batchId)?.cancel()
        // Only the few that are running: cancelling each song of a long list went through the cache folder every time.
        val running = _batches.value[batchId]?.running.orEmpty()
        _batches.update { it - batchId }
        running.forEach(::cancelDownload)
        scope.launch {
            // Stopped before the first song was saved, a playlist is not a downloaded one.
            database.downloadDao().cleanEmptyDownloadedPlaylists()
            _storageTrigger.update { it + 1 }
            _libraryUpdated.tryEmit(Unit)
        }
    }
}
