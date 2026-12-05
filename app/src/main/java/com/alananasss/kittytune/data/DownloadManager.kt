package com.alananasss.kittytune.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.*
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.domain.*
import com.mpatric.mp3agic.ID3v24Tag
import com.mpatric.mp3agic.Mp3File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.sync.Semaphore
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
        val playlist = api.getPlaylist(playlistId)
        if (!PlaylistTrackEdits.isComplete(playlist.trackCount, playlist.tracks)) {
            throw IncompletePlaylistException(playlistId, playlist.tracks?.size ?: 0, playlist.trackCount)
        }
        return playlist
    }

    private fun Playlist.remoteTrackIds(): List<Long> = tracks.orEmpty().map { it.id }

    /**
     * Writes an append to SoundCloud after the local playlist already shows it (issue #171).
     *
     * One locked read-modify-write, capped at what SoundCloud keeps. Tracks that did not fit, or a
     * write that failed, are taken back out of the local playlist and reported on
     * [playlistEditEvents]: this device must never show a playlist SoundCloud, and so every other
     * device, does not have. Before, a 503rd track stayed here while SoundCloud kept 500.
     */
    private suspend fun appendOnSoundCloud(playlistId: Long, trackIds: List<Long>, addedLocally: List<Long>) {
        val dao = database.downloadDao()
        try {
            if (playlistId <= 0 || trackIds.isEmpty() || TokenManager(context).isGuestMode()) return
            val outcome = runCatching {
                PlaylistTrackEdits.withPlaylistLock(playlistId) {
                    val onlinePlaylist = fetchPlaylistForEdit(playlistId)
                    val plan = PlaylistTrackEdits.planAppend(onlinePlaylist.remoteTrackIds(), trackIds)
                    if (plan.added.isNotEmpty()) {
                        updateRemotePlaylist(playlistId, playlistUpdateRequest(onlinePlaylist, plan.trackIds))
                    }
                    onlinePlaylist to plan
                }
            }
            outcome.onSuccess { (onlinePlaylist, plan) ->
                if (plan.rejected.isNotEmpty()) {
                    plan.rejected.forEach { dao.removeTrackFromPlaylist(playlistId, it) }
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
                            trackCount = dao.getTracksForPlaylistSync(playlistId).size,
                            permalinkUrl = onlinePlaylist.permalinkUrl ?: current.permalinkUrl,
                            isAlbum = onlinePlaylist.isRealAlbum
                        )
                    )
                }
            }.onFailure { e ->
                Log.e("DownloadManager", "could not add ${trackIds.size} tracks to playlist $playlistId", e)
                addedLocally.forEach { dao.removeTrackFromPlaylist(playlistId, it) }
                dao.getPlaylist(playlistId)?.let { current ->
                    dao.updatePlaylist(current.copy(trackCount = dao.getTracksForPlaylistSync(playlistId).size))
                }
                _playlistEditEvents.tryEmit(PlaylistEditEvent.SyncFailed(playlistId))
            }
        } finally {
            if (playlistId > 0) PlaylistTrackEdits.finishAdding(playlistId, trackIds)
        }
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
            val count = dao.getTracksForPlaylistSync(playlistId).size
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
        var response = api.updatePlaylist(playlistId, request)
        if (!response.isSuccessful) {
            var errorBody = runCatching { response.errorBody()?.string() }.getOrNull()
            val captchaUrl = SessionManager.extractDataDomeCaptchaUrl(errorBody)
            if (response.code() == 403 && captchaUrl != null) {
                val solved = SessionManager.awaitDataDomeChallenge(context, captchaUrl)
                if (solved) {
                    response = api.updatePlaylist(playlistId, request)
                    if (response.isSuccessful) return
                    errorBody = runCatching { response.errorBody()?.string() }.getOrNull()
                }
            }
            throw Exception("SoundCloud playlist update failed (${response.code()}): ${errorBody ?: response.message()}")
        }
    }

    private val _downloadProgress = MutableStateFlow<Map<Long, Int>>(emptyMap())
    val downloadProgress = _downloadProgress.asStateFlow()

    private val _playlistDownloadProgress = MutableStateFlow<Map<Long, Float>>(emptyMap())
    val playlistDownloadProgress = _playlistDownloadProgress.asStateFlow()

    private val _storageTrigger = MutableStateFlow(0)
    val storageTrigger = _storageTrigger.asStateFlow()

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val debouncedStorageTrigger = _storageTrigger.debounce(500)

    private val _libraryUpdated = MutableSharedFlow<Unit>(replay = 1)
    val libraryUpdated = _libraryUpdated.asSharedFlow()

    private val _trackRemovedFromPlaylist = MutableSharedFlow<Pair<Long, Long>>(extraBufferCapacity = 64)
    val trackRemovedFromPlaylist = _trackRemovedFromPlaylist.asSharedFlow()

    private val _deletedPlaylistIds = MutableStateFlow<Set<Long>>(emptySet())
    val deletedPlaylistIds = _deletedPlaylistIds.asStateFlow()

    lateinit var downloadedIds: StateFlow<Set<Long>>

    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private val activePlaylistJobs = ConcurrentHashMap<Long, Job>()
    private val batchTrackIds = ConcurrentHashMap<Long, Set<Long>>()

    fun init(ctx: Context) {
        initialization.initialize {
            context = ctx.applicationContext
            database = AppDatabase.getDatabase(context)
            prefs = PlayerPreferences(context)

            downloadedIds = database.downloadDao().getDownloadedTrackIds()
                .map { ids -> ids.toSet() }
                .distinctUntilChanged()
                .stateIn(scope = scope, started = SharingStarted.Eagerly, initialValue = emptySet())
        }
        refreshStoredLibrary()
    }

    private fun refreshStoredLibrary() {
        // Keep the original per-entry integrity/metadata checks, coalescing overlapping
        // Activity/service requests instead of accumulating concurrent repair passes.
        maintenance.launch {
            try {
                val dao = database.downloadDao()
                dao.fixNegativeIdPlaylistsUserCreated()

                val storedTracks = dao.getAllStoredTracksList()
                val brokenTracks = storedTracks.filter { track ->
                    track.id > 0 && (track.source.isBlank() || track.source == "soundcloud") &&
                    !com.alananasss.kittytune.domain.hasExternalIdentity(null, track.permalinkUrl) &&
                    !track.artworkUrl.startsWith("http") &&
                    (track.localArtworkPath.isEmpty() || !File(track.localArtworkPath).exists() || File(track.localArtworkPath).length() == 0L)
                }

                if (brokenTracks.isNotEmpty()) {
                    val chunks = brokenTracks.chunked(50)
                    chunks.forEach { chunk ->
                        try {
                            val idsStr = chunk.map { it.id }.joinToString(",")
                            val onlineTracks = api.getTracksByIds(idsStr)
                            val onlineMap = onlineTracks.associateBy { it.id }
                            chunk.forEach { localTrack ->
                                val online = onlineMap[localTrack.id]
                                if (online != null && online.fullResArtwork.startsWith("http")) {
                                    dao.updateTrack(localTrack.copy(artworkUrl = online.fullResArtwork))
                                }
                            }
                        } catch (e: Exception) {
                            Log.e("DownloadManager", "Failed to repair track artworks", e)
                        }
                    }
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
                refreshedPlaylists.forEach { localPlaylist ->
                    val isExternal =
                        com.alananasss.kittytune.data.local.ExternalPlaylists.isExternalPermalink(
                            localPlaylist.permalinkUrl
                        )
                    if (localPlaylist.id > 0 && !isExternal) {
                        val isBroken = localPlaylist.title == context.getString(R.string.untitled_track) || localPlaylist.title == "Untitled Track" || localPlaylist.artworkUrl.isBlank()
                        try {
                            val online = api.getPlaylist(localPlaylist.id)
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
                        } catch (e: Exception) {
                            Log.e("DownloadManager", "Failed to sync playlist metadata for ${localPlaylist.id}", e)
                        }
                    }

                    val isSpotify = localPlaylist.permalinkUrl?.contains("spotify") == true
                    val isLiked = LikeRepository.likedPlaylists.value.contains(localPlaylist.id)
                    if (!localPlaylist.isUserCreated && localPlaylist.id > 0 && !isSpotify && !isExternal && !isLiked) {
                        val tracks = dao.getTracksForPlaylistSync(localPlaylist.id)
                        val hasDownloadedTracks = tracks.any { it.localAudioPath.isNotEmpty() }
                        if (!hasDownloadedTracks) {
                            dao.deletePlaylist(localPlaylist.id)
                            dao.deletePlaylistRefs(localPlaylist.id)
                        }
                    }
                }

                val allDownloadedTracks = dao.getAllTracksList()
                var cleanedAny = false
                allDownloadedTracks.forEach { track ->
                    if (track.id > 0 && track.localAudioPath.isNotEmpty() && !track.localAudioPath.startsWith("content://") && !track.localAudioPath.startsWith(
                            "exo_cache://"
                        )
                    ) {
                        if (!File(track.localAudioPath).exists()) {
                            val refCount = dao.getPlaylistRefCount(track.id)
                            if (refCount > 0) {
                                dao.updateTrack(track.copy(localAudioPath = "", localArtworkPath = ""))
                            } else {
                                dao.deleteTrack(track.id)
                            }
                            cleanedAny = true
                        }
                    }
                }
                if (cleanedAny) {
                    dao.cleanUnreferencedEmptyTracks()
                    _storageTrigger.update { it + 1 }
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
                DocumentFile.fromSingleUri(context, Uri.parse(path))?.delete()
            } else {
                val file = File(path)
                if (file.exists()) file.delete()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun removeAllContent(includeAudio: Boolean, includeImages: Boolean) {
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

    internal suspend fun updateStubTrackIfNeeded(dao: com.alananasss.kittytune.data.local.DownloadDao, existingTrack: LocalTrack, track: Track) {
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
            dao.updateTrack(updated)
        }
    }

    fun addTrackToPlaylist(playlistId: Long, track: Track) {
        // Marked before the launch: a playlist screen reconciling right now must not drop it (issue #171).
        // Only SoundCloud tracks go to SoundCloud, and only they count against its 500.
        val toSoundCloud = playlistId > 0 && track.isSoundCloudCatalogTrack
        if (toSoundCloud) PlaylistTrackEdits.startAdding(playlistId, listOf(track.id))
        scope.launch {
            val trackToSave = if (track.isSoundCloudCatalogTrack &&
                (track.title.isNullOrBlank() || track.user == null || ((track.isGoPlus || track.isSnipped || (track.durationMs != null && track.durationMs in 1..45000L)) && track.fullDuration == null))) {
                try {
                    val fetched = api.getTracksByIds(track.id.toString())
                    if (fetched.isNotEmpty()) fetched[0] else track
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
            val updatedCount = dao.getTracksForPlaylistSync(playlistId).size
            dao.updatePlaylist(playlist.copy(trackCount = updatedCount))
            _libraryUpdated.tryEmit(Unit)

            if (toSoundCloud) appendOnSoundCloud(playlistId, listOf(track.id), addedLocally)
            _storageTrigger.update { it + 1 }
            _libraryUpdated.tryEmit(Unit)
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: Long, syncToCloud: Boolean = true) {
        _trackRemovedFromPlaylist.tryEmit(playlistId to trackId)
        scope.launch {
            val dao = database.downloadDao()
            dao.removeTrackFromPlaylist(playlistId, trackId)
            val playlist = dao.getPlaylist(playlistId)
            if (playlist != null) dao.updatePlaylist(
                playlist.copy(
                    trackCount = (playlist.trackCount - 1).coerceAtLeast(
                        0
                    )
                )
            )

            if (syncToCloud && playlistId > 0 && !TokenManager(context).isGuestMode()) {
                try {
                    PlaylistTrackEdits.withPlaylistLock(playlistId) {
                        val onlinePlaylist = fetchPlaylistForEdit(playlistId)
                        val trackIds = onlinePlaylist.remoteTrackIds().toMutableList()
                        if (trackIds.remove(trackId)) {
                            updateRemotePlaylist(playlistId, playlistUpdateRequest(onlinePlaylist, trackIds))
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
        }
    }

    fun syncPlaylistOrderOnline(playlistId: Long, newOrderIds: List<Long>) {
        scope.launch {
            if (playlistId > 0 && !TokenManager(context).isGuestMode()) {
                try {
                    PlaylistTrackEdits.withPlaylistLock(playlistId) {
                        val onlinePlaylist = fetchPlaylistForEdit(playlistId)
                        val finalTrackIds = mergeReorderedTrackIds(onlinePlaylist.remoteTrackIds(), newOrderIds)
                        updateRemotePlaylist(playlistId, playlistUpdateRequest(onlinePlaylist, finalTrackIds))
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
                                Log.d("DownloadManager", "Successfully uploaded playlist artwork to SoundCloud for $playlistId")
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
                            Log.d("DownloadManager", "Successfully uploaded playlist artwork to SoundCloud for $playlistId")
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
    fun getUserPlaylistsFlow() = database.downloadDao().getUserPlaylists()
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
                likePlaylist = likePlaylist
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
        likePlaylist: Boolean = false
    ) {
        val hydratedTracks = hydrateTracksIfNeeded(tracks)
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
            trackCount = hydratedTracks.size,
            isUserCreated = isUserCreatedFinal,
            permalinkUrl = targetPlaylist.permalinkUrl,
            isAlbum = targetPlaylist.isRealAlbum,
            isDownloaded = isDownloadedFinal
        )
        dao.insertPlaylist(localPlaylist)

        hydratedTracks.forEachIndexed { index, track ->
            val existingTrack = dao.getTrack(track.id)

            if (existingTrack == null) {
                val localTrack = LocalTrack(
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
                dao.insertTrack(localTrack)
            } else {
                updateStubTrackIfNeeded(dao, existingTrack, track)
            }

            dao.insertPlaylistTrackRef(
                PlaylistTrackCrossRef(
                    playlistId = libraryId,
                    trackId = track.id,
                    addedAt = baseTime + index
                )
            )
        }
        _libraryUpdated.tryEmit(Unit)
    }

    fun deletePlaylist(
        playlistId: Long,
        syncToCloud: Boolean = true,
        forceUserCreated: Boolean? = null,
        forcePermalink: String? = null
    ) {
        scope.launch {
            val dao = database.downloadDao()
            val playlistToDelete = dao.getPlaylist(playlistId)

            val tokenManager = TokenManager(context)
            if (syncToCloud && playlistId > 0 && !tokenManager.isGuestMode()) {
                val token = tokenManager.getAccessToken()
                if (!token.isNullOrEmpty()) {
                    try {
                        val permalink = forcePermalink ?: playlistToDelete?.permalinkUrl ?: ""
                        val targetUrn = when {
                            permalink.contains("artist-stations") -> "soundcloud:system-playlists:artist-stations:$playlistId"
                            permalink.contains("track-stations") -> "soundcloud:system-playlists:track-stations:$playlistId"
                            else -> "soundcloud:playlists:$playlistId"
                        }

                        val isUserCreated = forceUserCreated ?: playlistToDelete?.isUserCreated ?: false

                        if (isUserCreated) {
                            val response = api.deletePlaylist(playlistId)
                            if (response.code() == 401) {
                                SessionManager.requestSessionRefresh(context, force = true)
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
                    MusicManager.notifyTrackDeleted(track.id)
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

    fun removePlaylistDownloads(playlistId: Long, tracks: List<Track>? = null) {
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
                    if (otherDownloadedRefs == 0) {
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
                            MusicManager.notifyTrackDeleted(trackId)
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

    fun removeDownloads(tracks: List<Track>) {
        scope.launch {
            val dao = database.downloadDao()
            tracks.forEach { track ->
                if (track.id != 0L) {
                    val downloadedRefs = dao.getDownloadedPlaylistRefCount(track.id, excludePlaylistId = -1L)
                    if (downloadedRefs == 0) {
                        val local = dao.getTrack(track.id)
                        if (local != null && !local.isUserLocalMedia) {
                            deleteFileByPath(local.localAudioPath)
                            val refCount = dao.getPlaylistRefCount(track.id)
                            if (refCount > 0) {
                                dao.updateTrack(local.copy(localAudioPath = ""))
                            } else {
                                deleteFileByPath(local.localArtworkPath)
                                dao.deleteTrack(track.id)
                            }
                            MusicManager.notifyTrackDeleted(track.id)
                        }
                    }
                }
            }
            dao.cleanUnreferencedEmptyTracks()
            _storageTrigger.update { it + 1 }
            _libraryUpdated.tryEmit(Unit)
        }
    }

    fun toggleSaveArtist(user: User) {
        scope.launch {
            val dao = database.downloadDao()
            val userId = user.numericId
            val isSpotifyArtist = user.urn?.startsWith("spotify") == true || user.permalink?.length == 22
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
                        api.followUser(userId)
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

    fun refreshFollowings() {
        scope.launch {
            try {
                val tokenManager = TokenManager(context)
                if (tokenManager.isGuestMode()) return@launch

                val me = api.getMe()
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
                val now = System.currentTimeMillis()
                val artistsToInsert = allFollowings.filter { it.numericId != 0L }.mapIndexed { index, user ->
                    com.alananasss.kittytune.data.local.LocalArtist(
                        id = user.numericId,
                        username = user.username ?: "",
                        avatarUrl = user.avatarUrl ?: "",
                        trackCount = user.trackCount,
                        savedAt = now - (index * 1000L)
                    )
                }
                dao.insertArtists(artistsToInsert)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    suspend fun hydrateTracksIfNeeded(tracks: List<Track>): List<Track> {
        val incompleteIds = tracks.filter {
            it.isSoundCloudCatalogTrack &&
            (it.title.isNullOrBlank() || it.user == null || it.media == null ||
             (it.durationMs != null && it.durationMs in 1..45000L && it.fullDuration == null) ||
             ((it.isGoPlus || it.isSnipped) && it.fullDuration == null))
        }.map { it.id }.distinct()

        if (incompleteIds.isEmpty()) return tracks

        val fetchedMap = mutableMapOf<Long, Track>()
        val chunks = incompleteIds.chunked(50)
        for (chunk in chunks) {
            try {
                val fetched = api.getTracksByIds(chunk.joinToString(","))
                for (t in fetched) {
                    fetchedMap[t.id] = t
                }
            } catch (e: Exception) {
                Log.w("DownloadManager", "Failed hydrating chunk of ${chunk.size} tracks: ${e.message}")
            }
        }
        return if (fetchedMap.isNotEmpty()) {
            tracks.map { fetchedMap[it.id] ?: it }
        } else {
            tracks
        }
    }

    fun downloadPlaylist(playlist: Playlist, tracks: List<Track>) {
        scope.launch {
            val hydrated = hydrateTracksIfNeeded(tracks)
            importPlaylistToLibrary(playlist, hydrated, isDownloaded = true)
            val folderName = sanitizeFilename(playlist.title ?: "Playlist_${playlist.id}")
            downloadBatch(hydrated, playlist.id, folderName)
        }
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    fun downloadBatch(tracks: List<Track>, batchId: Long, subFolderName: String? = null) {
        val existingJob = activePlaylistJobs[batchId]
        if (existingJob != null && existingJob.isActive) return

        val batchJob = scope.launch {
            val hydratedTracks = hydrateTracksIfNeeded(tracks)
            val trackIdsToDownload = hydratedTracks.map { it.id }.toSet()
            batchTrackIds[batchId] = trackIdsToDownload
            try {
                _playlistDownloadProgress.update { it + (batchId to 0f) }

                supervisorScope {
                    val individualJobs = hydratedTracks.map { track ->
                        launch {
                            downloadSemaphore.withPermit {
                                val existing = database.downloadDao().getTrack(track.id)
                                if (existing == null || existing.localAudioPath.isEmpty()) {
                                    startDownloadJob(track, subFolderName, this).join()
                                }
                            }
                        }
                    }

                    val progressJob = launch {
                        combine(_downloadProgress, downloadedIds) { progressMap, downloadedSet ->
                            var totalPercent = 0L
                            trackIdsToDownload.forEach { id ->
                                val currentProgress = progressMap[id]
                                when {
                                    currentProgress != null -> totalPercent += currentProgress.toLong()
                                    downloadedSet.contains(id) -> totalPercent += 100L
                                    else -> totalPercent += 0L
                                }
                            }
                            val count = trackIdsToDownload.size.coerceAtLeast(1)
                            (totalPercent.toFloat() / (count * 100f)).coerceIn(0f, 1f)
                        }
                        .debounce(300L)
                        .collect { overallPercentage ->
                            _playlistDownloadProgress.update { it + (batchId to overallPercentage) }
                        }
                    }

                    individualJobs.joinAll()
                    progressJob.cancel()
                }

                if (batchId > 0 || (batchId < 0 && batchId != LIKES_BATCH_ID)) {
                    database.downloadDao().setPlaylistDownloaded(batchId, true)
                }

                _playlistDownloadProgress.update { it + (batchId to 1f) }
                delay(500)
                _storageTrigger.update { it + 1 }

            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                _playlistDownloadProgress.update { it - batchId }
                activePlaylistJobs.remove(batchId)
                _storageTrigger.update { it + 1 }
            }
        }
        activePlaylistJobs[batchId] = batchJob
    }

    fun hasEnoughFreeStorage(minBytes: Long = 25L * 1024 * 1024): Boolean {
        return try {
            val freeSpace = context.cacheDir.usableSpace
            freeSpace > minBytes
        } catch (e: Exception) {
            true
        }
    }

    fun downloadTrack(track: Track) {
        if (activeJobs.containsKey(track.id)) return
        scope.launch {
            val existing = database.downloadDao().getTrack(track.id)
            if (existing != null && existing.localAudioPath.isNotEmpty()) {
                return@launch
            }
            val trackToDownload = hydrateTracksIfNeeded(listOf(track)).firstOrNull() ?: track
            startDownloadJob(trackToDownload, null, null)
        }
    }

    private fun startDownloadJob(
        track: Track,
        subFolderName: String? = null,
        parentScope: CoroutineScope? = null
    ): Job {
        val launchScope = parentScope ?: scope
        val job = launchScope.launch {
            if (!hasEnoughFreeStorage()) {
                Log.e("DownloadManager", "Not enough storage space to download track: ${track.title}")
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.error_not_enough_space),
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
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

                    var persistableToken = licenseAuthToken

                    if (!licenseAuthToken.isNullOrEmpty()) {
                        try {
                            val callback = SoundCloudDrmCallback(licenseAuthToken, isOffline = true)
                            val drmSessionManagerProvider =
                                androidx.media3.exoplayer.drm.DefaultDrmSessionManagerProvider()
                            drmSessionManagerProvider.setDrmHttpDataSourceFactory(androidx.media3.datasource.DefaultHttpDataSource.Factory())

                            val formatBuilder = androidx.media3.common.Format.Builder()

                            val dataSource = upstreamFactory.createDataSource()
                            val dataSpec = androidx.media3.datasource.DataSpec(android.net.Uri.parse(streamUrl))
                            val parser = androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser()
                            val playlist = androidx.media3.datasource.DataSourceInputStream(dataSource, dataSpec)
                                .use { inputStream ->
                                    parser.parse(dataSpec.uri, inputStream)
                                }

                            val mediaPlaylist = if (playlist is androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist) {
                                val primaryMediaUri = playlist.variants.firstOrNull()?.url
                                if (primaryMediaUri != null) {
                                    val mediaDataSpec = androidx.media3.datasource.DataSpec(primaryMediaUri)
                                    androidx.media3.datasource.DataSourceInputStream(dataSource, mediaDataSpec).use { s ->
                                        parser.parse(primaryMediaUri, s) as? androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
                                    }
                                } else null
                            } else {
                                playlist as? androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
                            }

                            val firstSegment = mediaPlaylist?.segments?.firstOrNull()
                            if (firstSegment != null && firstSegment.drmInitData != null) {
                                formatBuilder.setDrmInitData(firstSegment.drmInitData)
                            }

                            val format = formatBuilder.build()

                            if (format.drmInitData != null) {
                                val drmSessionManager = androidx.media3.exoplayer.drm.DefaultDrmSessionManager.Builder()
                                    .setUuidAndExoMediaDrmProvider(
                                        androidx.media3.common.C.WIDEVINE_UUID,
                                        androidx.media3.exoplayer.drm.FrameworkMediaDrm.DEFAULT_PROVIDER
                                    )
                                    .build(callback)

                                val offlineLicenseHelper = androidx.media3.exoplayer.drm.OfflineLicenseHelper(
                                    drmSessionManager,
                                    androidx.media3.exoplayer.drm.DrmSessionEventListener.EventDispatcher()
                                )
                                val keySetId = offlineLicenseHelper.downloadLicense(format)
                                if (keySetId != null) {
                                    persistableToken =
                                        android.util.Base64.encodeToString(keySetId, android.util.Base64.NO_WRAP)
                                    Log.d(
                                        "DownloadManager",
                                        "Offline Widevine License downloaded and stored successfully! keySetId=$persistableToken"
                                    )
                                }
                                offlineLicenseHelper.release()
                            } else {
                                Log.w(
                                    "DownloadManager",
                                    "Could not extract DRM format from manifest for offline license"
                                )
                            }
                        } catch (e: Exception) {
                            Log.e("DownloadManager", "Failed to download offline DRM license: ${e.message}")
                        }
                    }

                    val exoPath = "exo_cache://${track.id}::${streamUrl}::${persistableToken ?: ""}"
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

                    _storageTrigger.update { it + 1 }
                    AudioScannerManager.scanDownloadedTracks(context)
                    withContext(Dispatchers.Main) {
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

                _storageTrigger.update { it + 1 }
                AudioScannerManager.scanDownloadedTracks(context)

                withContext(Dispatchers.Main) {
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
                val onlineList = api.getTracksByIds(track.id.toString())
                val online = onlineList.firstOrNull()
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

    fun deleteTrack(trackId: Long) {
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
                MusicManager.notifyTrackDeleted(trackId)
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
            context.cacheDir.listFiles { file -> file.name.contains("${trackId}") }?.forEach { it.delete() }
        } catch (e: Exception) {
        }
        _storageTrigger.update { it + 1 }
        _libraryUpdated.tryEmit(Unit)
    }

    fun isPlaylistDownloading(playlistId: Long): Boolean = activePlaylistJobs.containsKey(playlistId)
    fun isTrackDownloading(trackId: Long): Boolean = activeJobs.containsKey(trackId)
    suspend fun getLocalTrack(id: Long): LocalTrack? = database.downloadDao().getTrack(id)

    fun addTracksToPlaylistBulk(playlistId: Long, tracks: List<Track>) {
        // Only SoundCloud tracks go to SoundCloud, and only they count against its 500.
        val soundCloudIds = tracks.filter { it.isSoundCloudCatalogTrack }.map { it.id }.distinct()
        if (playlistId > 0) PlaylistTrackEdits.startAdding(playlistId, soundCloudIds)
        scope.launch {
            val hydratedTracks = hydrateTracksIfNeeded(tracks)
            val dao = database.downloadDao()
            val alreadyLocal = dao.getTracksForPlaylistSync(playlistId).mapTo(HashSet()) { it.id }

            hydratedTracks.forEach { track ->
                val existingTrack = dao.getTrack(track.id)
                if (existingTrack == null) {
                    val localTrack = LocalTrack(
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
                    dao.insertTrack(localTrack)
                } else {
                    updateStubTrackIfNeeded(dao, existingTrack, track)
                }
                dao.insertPlaylistTrackRef(PlaylistTrackCrossRef(playlistId, track.id))
            }

            var playlist = dao.getPlaylist(playlistId)
            val finalTrackCount = dao.getTracksForPlaylistSync(playlistId).size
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

            appendOnSoundCloud(playlistId, soundCloudIds, soundCloudIds.filter { it !in alreadyLocal })
            _storageTrigger.update { it + 1 }
            _libraryUpdated.tryEmit(Unit)
        }
    }

    fun cancelBatch(batchId: Long) {
        val job = activePlaylistJobs[batchId]
        if (job != null) {
            job.cancel()
            activePlaylistJobs.remove(batchId)
            _playlistDownloadProgress.update { it - batchId }
        }
        batchTrackIds[batchId]?.forEach { trackId ->
            cancelDownload(trackId)
        }
        batchTrackIds.remove(batchId)
        _storageTrigger.update { it + 1 }
        _libraryUpdated.tryEmit(Unit)
    }
}
