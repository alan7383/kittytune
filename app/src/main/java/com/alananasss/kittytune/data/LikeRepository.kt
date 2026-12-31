package com.alananasss.kittytune.data

import android.content.Context
import android.content.SharedPreferences
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.getMePreferMobile
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.data.network.TrackLikeItem
import com.alananasss.kittytune.data.network.TrackLikeRequest
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.collections.immutable.persistentHashSetOf
import kotlinx.collections.immutable.toPersistentHashSet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileReader
import java.io.BufferedReader
import java.lang.reflect.Type

object LikeRepository {
    private val initialization = com.alananasss.kittytune.core.ProcessInitializer()
    private val readySignal = CompletableDeferred<Unit>()
    @Volatile
    private var loadStarted = false
    private const val PREF_NAME = "soundtune_likes_v3"
    private const val KEY_LIKED_TRACKS = "liked_tracks_full"
    private const val JUST_LIKED_MS = 2 * 60_000L
    private const val KEY_LIKED_PLAYLISTS = "liked_playlists_ids"
    private const val KEY_LOCALLY_UNLIKED_IDS = "locally_unliked_ids"
    private const val LIKED_TRACKS_FILE = "liked_tracks_v1.json"
    private val fileLock = Any()

    private lateinit var prefs: SharedPreferences
    private lateinit var api: com.alananasss.kittytune.data.network.SoundCloudApi
    private lateinit var appContext: Context
    private val gson = com.alananasss.kittytune.utils.AppUtils.gson
    private var cachedUserId: Long? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fileWrites = FavoriteWriteQueue(scope)

    private val _likedTracks = MutableStateFlow<List<Track>>(emptyList())
    val likedTracks = _likedTracks.asStateFlow()

    /** A playlist liked here, until the account's own list comes back with it. */
    data class RecentPlaylistLike(val playlist: com.alananasss.kittytune.domain.Playlist, val likedAt: Long)

    private val _recentPlaylistLikes = MutableStateFlow<List<RecentPlaylistLike>>(emptyList())

    /** Changes whenever [recentPlaylistLikes] may have. */
    val recentPlaylistLikesFlow = _recentPlaylistLikes.asStateFlow()

    /** What the library shows of a like at once, without a copy in the database (see [LocalPlaylistCopy]). */
    val recentPlaylistLikes: List<RecentPlaylistLike>
        get() = _recentPlaylistLikes.value.filter { it.playlist.id in _likedPlaylists.value }

    fun rememberPlaylistLike(playlist: com.alananasss.kittytune.domain.Playlist) {
        val like = RecentPlaylistLike(playlist.copy(tracks = null), System.currentTimeMillis())
        _recentPlaylistLikes.update { recent -> recent.filter { it.playlist.id != playlist.id } + like }
    }

    private val _likedTrackIds = MutableStateFlow(persistentHashSetOf<Long>())
    val likedTrackIds: kotlinx.coroutines.flow.StateFlow<Set<Long>> = _likedTrackIds.asStateFlow()

    private val likesLock = Any()

    private fun updateLikedTracks(block: (List<Track>) -> List<Track>) = synchronized(likesLock) {
        val current = _likedTracks.value
        val result = block(current)
        if (result !== current) {
            _likedTrackIds.value = result.map { it.id }.toPersistentHashSet()
            _likedTracks.value = result
            if (isReady && ::appContext.isInitialized) {
                com.alananasss.kittytune.ui.widget.LikesWidget.onLikesChanged(appContext)
            }
        }
    }

    private val _likedPlaylists = MutableStateFlow<Set<Long>>(emptySet())
    val likedPlaylists = _likedPlaylists.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing = _isSyncing.asStateFlow()

    private val blacklistLock = Any()

    private fun updateBlacklist(ids: Collection<Long>, liked: Boolean) = synchronized(blacklistLock) {
        updateLikeBlacklist(ids, liked,
            read = { prefs.getStringSet(KEY_LOCALLY_UNLIKED_IDS, emptySet()).orEmpty() },
            write = { prefs.edit().putStringSet(KEY_LOCALLY_UNLIKED_IDS, it).apply() },
        )
    }

    private fun addToBlacklist(trackId: Long) = updateBlacklist(listOf(trackId), liked = false)

    private fun removeFromBlacklist(trackId: Long) = updateBlacklist(listOf(trackId), liked = true)

    private fun getBlacklist(): Set<Long> {
        return prefs.getStringSet(KEY_LOCALLY_UNLIKED_IDS, emptySet())?.mapNotNull { it.toLongOrNull() }?.toSet()
            ?: emptySet()
    }

    private lateinit var playerPrefs: com.alananasss.kittytune.data.local.PlayerPreferences

    /** Whether [init] ran in this process (likes loaded from storage). */
    val isReady: Boolean get() = initialization.isInitialized

    suspend fun awaitReady() {
        if (isReady || !loadStarted) return
        withTimeoutOrNull(5_000L) {
            readySignal.await()
        }
    }

    /** Whether SoundCloud's whole list has been read since the app started or the account changed. */
    @Volatile
    internal var isInStepWithSoundCloud = false
        private set

    /** Brings the likes up to date without the library being open. False if that did not work, or is being done already. */
    internal suspend fun refreshFromSoundCloud(): Boolean {
        if (TokenManager(appContext).isGuestMode() || TokenManager(appContext).getAccessToken().isNullOrEmpty() || _isSyncing.value) return false
        awaitReady()
        _isSyncing.value = true
        return try {
            val userId = getUserId() ?: return false
            val slimmer = LibraryTrackSlimmer()
            val outcome = LikesDeltaSync.sync(
                api = api,
                localTracks = likedTracks.value,
                blacklist = snapshotBlacklist(),
                previousSyncedUserId = lastSyncedUserId(),
                currentUserId = userId,
                onSlimTrack = slimmer::slim,
            )
            applyDeltaLikes(outcome, currentUserId = userId)
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("LikeRepository", "Could not refresh the likes: ${e.message}")
            false
        } finally {
            _isSyncing.value = false
        }
    }

    internal fun lastSyncedUserId(): Long? =
        if (::prefs.isInitialized) prefs.getLong("last_synced_user_id", -1L).takeIf { it > 0L } else null

    internal fun snapshotBlacklist(): Set<Long> =
        if (::prefs.isInitialized) getBlacklist() else emptySet()

    fun init(context: Context) {
        loadStarted = true
        initialization.initialize {
            appContext = context.applicationContext
            prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            api = RetrofitClient.create(context)
            playerPrefs = com.alananasss.kittytune.data.local.PlayerPreferences(context)
            try {
                loadFromStorage()
            } finally {
                readySignal.complete(Unit)
            }
            scope.launch {
                com.alananasss.kittytune.data.sync.SyncLikes.seedAllMissing()
            }
        }
    }

    /** Prewarm without exposing partially loaded likes to callers of init. */
    fun preload(context: Context) {
        loadStarted = true
        scope.launch { init(context.applicationContext) }
    }

    private val serviceCommands = kotlinx.coroutines.sync.Mutex()

    internal suspend fun awaitTracks(context: Context): List<Track> {
        if (!isReady) kotlinx.coroutines.withContext(Dispatchers.IO) { init(context.applicationContext) }
        return likedTracks.value
    }

    // Widget and Media3 commands may arrive before the first activity is created.
    internal suspend fun toggleFromService(context: Context, track: Track) = serviceCommands.withLock {
        awaitTracks(context)
        if (isTrackLiked(track.id)) removeLike(track.id) else addLike(track)
    }

    private suspend fun getUserId(): Long? {
        if (cachedUserId != null) return cachedUserId
        return try {
            val me = api.getMePreferMobile()
            cachedUserId = me.id
            me.id
        } catch (e: Exception) {
            null
        }
    }

    fun addLike(track: Track) {
        removeFromBlacklist(track.id)

        val added = synchronized(likesLock) {
            val ids = _likedTrackIds.value
            if (track.id in ids) false else {
                val newTrack = track.copy(isLiked = true, source = track.source ?: "soundcloud", likedAt = System.currentTimeMillis())
                val updated = insertLike(_likedTracks.value, newTrack) { it.likedAt ?: 0L }
                _likedTrackIds.value = ids.add(track.id)
                _likedTracks.value = updated
                true
            }
        }
        if (added) saveLikedTracks()
        com.alananasss.kittytune.data.sync.SyncLikes.record(track.id, liked = true, track = track)

        scope.launch {
            if (track.source == "vk") {
                val vkTokenManager = com.alananasss.kittytune.data.vk.VkTokenManager(appContext)
                if (vkTokenManager.isLoggedIn()) {
                    try {
                        val vkRepo = com.alananasss.kittytune.data.vk.VkRepository.getInstance(appContext)
                        vkRepo.likeTrack(track)
                    } catch (e: Exception) {
                        android.util.Log.e("LikeRepository", "VK track like failed", e)
                    }
                }
                return@launch
            }
            if (com.alananasss.kittytune.data.ytmusic.YtmSync.isYoutube(track)) {
                // Its id is a hash of the video id: sending it to SoundCloud would like some unrelated track.
                com.alananasss.kittytune.data.ytmusic.YtmSync.pushLike(appContext, track, like = true)
                return@launch
            }
            if (track.source == "spotify" || track.user?.urn?.startsWith("spotify") == true || (track.permalinkUrl != null && track.permalinkUrl!!.contains("spotify"))) return@launch
            if (!playerPrefs.getSyncLikesEnabled()) return@launch
            val tokenManager = TokenManager(appContext)
            if (tokenManager.isGuestMode()) return@launch
            val token = tokenManager.getAccessToken()
            if (!token.isNullOrEmpty()) {
                try {
                    val payload = TrackLikeRequest(
                        likes = listOf(TrackLikeItem("soundcloud:tracks:${track.id}"))
                    )
                    val response = api.likeTrack(payload)
                    if (response.code() == 401) {
                        com.alananasss.kittytune.data.SessionManager.requestSessionRefresh(appContext, force = true)
                    }
                    android.util.Log.d("LikeRepository", "Direct track like success status: ${response.code()}")
                } catch (e: Exception) {
                    android.util.Log.e("LikeRepository", "Direct track like failed", e)
                }
            }
        }
    }

    /**
     * Bulk-like passes run one after another. A pass that arrived while another was sending used to be
     * dropped outright — its tracks already showed as liked here but never reached SoundCloud.
     */
    private val bulkLikeMutex = kotlinx.coroutines.sync.Mutex()

    /** Same batch size and pacing the guest-transfer path has always used successfully. */
    private const val BULK_LIKE_BATCH_SIZE = 25
    private const val BULK_LIKE_BATCH_DELAY_MS = 350L
    private const val BULK_LIKE_RATE_LIMIT_WAIT_MS = 2_000L

    /**
     * Likes every track in [tracks] in one pass: a single local update and disk write, then the
     * SoundCloud call batched 25-per-POST with a pause between batches — never one request per
     * track, so a whole album cannot look like a burst. VK tracks keep their individual path.
     * Returns how many tracks were newly liked.
     */
    fun addLikesBulk(tracks: List<Track>): Int {
        val toLike = tracks.filter { !isTrackLiked(it.id) }
        if (toLike.isEmpty()) return 0

        val now = System.currentTimeMillis()
        updateBlacklist(toLike.map { it.id }, liked = true)
        updateLikedTracks { current ->
            val byId = current.associateBy { it.id }.toMutableMap()
            for (track in toLike) {
                val safeSource = track.source ?: "soundcloud"
                byId[track.id] = track.copy(isLiked = true, source = safeSource, likedAt = now)
            }
            byId.values.sortedByDescending { it.likedAt ?: 0L }
        }
        saveLikedTracks()
        com.alananasss.kittytune.data.sync.SyncLikes.recordBulk(toLike, now)

        val soundCloudLikeable = toLike.filter { track ->
            track.id > 0 &&
                track.source != "spotify" &&
                track.source != "vk" &&
                !com.alananasss.kittytune.data.ytmusic.YtmSync.isYoutube(track) &&
                track.user?.urn?.startsWith("spotify") != true &&
                track.permalinkUrl?.contains("spotify") != true
        }
        val vkLikeable = toLike.filter { it.source == "vk" }
        if (soundCloudLikeable.isEmpty() && vkLikeable.isEmpty()) return toLike.size

        scope.launch {
            if (!playerPrefs.getSyncLikesEnabled()) return@launch
            val tokenManager = TokenManager(appContext)
            if (tokenManager.isGuestMode()) return@launch
            val token = tokenManager.getAccessToken()
            if (token.isNullOrEmpty() && vkLikeable.isEmpty()) return@launch
            bulkLikeMutex.withLock {
                if (!token.isNullOrEmpty()) {
                    for (batch in soundCloudLikeable.chunked(BULK_LIKE_BATCH_SIZE)) {
                        val payload = TrackLikeRequest(
                            likes = batch.map { TrackLikeItem("soundcloud:tracks:${it.id}") }
                        )
                        try {
                            var response = api.likeTrack(payload)
                            if (response.code() == 401) {
                                // Refreshing alone left this batch unsent; send it again on the new session.
                                com.alananasss.kittytune.data.SessionManager.requestSessionRefresh(appContext, force = true)
                                delay(BULK_LIKE_RATE_LIMIT_WAIT_MS)
                                response = api.likeTrack(payload)
                            }
                            if (response.code() == 429) {
                                delay(BULK_LIKE_RATE_LIMIT_WAIT_MS)
                                response = api.likeTrack(payload)
                                if (response.code() == 429) break
                            }
                        } catch (e: Exception) {
                            android.util.Log.e("LikeRepository", "Bulk like batch failed", e)
                        }
                        delay(BULK_LIKE_BATCH_DELAY_MS)
                    }
                }

                if (vkLikeable.isNotEmpty()) {
                    val vkTokenManager = com.alananasss.kittytune.data.vk.VkTokenManager(appContext)
                    if (vkTokenManager.isLoggedIn()) {
                        val vkRepo = com.alananasss.kittytune.data.vk.VkRepository.getInstance(appContext)
                        for (track in vkLikeable) {
                            try {
                                vkRepo.likeTrack(track)
                            } catch (e: Exception) {
                                android.util.Log.e("LikeRepository", "VK bulk track like failed", e)
                            }
                            delay(BULK_LIKE_BATCH_DELAY_MS)
                        }
                    }
                }
            }
        }
        return toLike.size
    }

    fun removeLike(trackId: Long) {
        val targetTrack = _likedTracks.value.find { it.id == trackId }
        val isVk = targetTrack?.source == "vk"
        val isSpotify = targetTrack?.source == "spotify" || targetTrack?.user?.urn?.startsWith("spotify") == true
                || (targetTrack?.permalinkUrl != null && targetTrack.permalinkUrl!!.contains("spotify")) || trackId > 1000000000000000L

        addToBlacklist(trackId)

        updateLikedTracks { it.filterNot { t -> t.id == trackId } }

        saveLikedTracks()
        com.alananasss.kittytune.data.sync.SyncLikes.record(trackId, liked = false, track = targetTrack)

        if (isVk) {
            scope.launch {
                val vkTokenManager = com.alananasss.kittytune.data.vk.VkTokenManager(appContext)
                if (vkTokenManager.isLoggedIn() && targetTrack != null) {
                    try {
                        val vkRepo = com.alananasss.kittytune.data.vk.VkRepository.getInstance(appContext)
                        vkRepo.unlikeTrack(targetTrack)
                    } catch (e: Exception) {
                        android.util.Log.e("LikeRepository", "VK track unlike failed", e)
                    }
                }
            }
            return
        }

        if (isSpotify) return
        if (targetTrack != null && com.alananasss.kittytune.data.ytmusic.YtmSync.isYoutube(targetTrack)) {
            scope.launch { com.alananasss.kittytune.data.ytmusic.YtmSync.pushLike(appContext, targetTrack, like = false) }
            return
        }

        scope.launch {
            if (!playerPrefs.getSyncLikesEnabled()) return@launch
            val tokenManager = TokenManager(appContext)
            if (tokenManager.isGuestMode()) return@launch
            val token = tokenManager.getAccessToken()
            if (!token.isNullOrEmpty()) {
                try {
                    val payload = TrackLikeRequest(
                        likes = listOf(TrackLikeItem("soundcloud:tracks:$trackId"))
                    )
                    val response = api.unlikeTrack(payload)
                    if (response.code() == 401) {
                        com.alananasss.kittytune.data.SessionManager.requestSessionRefresh(appContext, force = true)
                    }
                    android.util.Log.d("LikeRepository", "Direct track unlike success status: ${response.code()}")
                } catch (e: Exception) {
                    android.util.Log.e("LikeRepository", "Direct track unlike failed", e)
                }
            }
        }
    }

    fun isTrackLiked(trackId: Long): Boolean {
        return _likedTrackIds.value.contains(trackId)
    }

    fun isPlaylistLiked(playlistId: Long): Boolean {
        return _likedPlaylists.value.contains(playlistId)
    }

    suspend fun setLikedPlaylists(ids: Set<Long>) {
        val currentLiked = _likedPlaylists.value
        val preservedLocalIds = try {
            val db = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(appContext).downloadDao()
            val allLocal = db.getAllPlaylistsList()
            allLocal.filter { local ->
                currentLiked.contains(local.id) && (
                    com.alananasss.kittytune.data.local.ExternalPlaylists.isExternalPermalink(local.permalinkUrl) ||
                        local.id < 0 || local.isDownloaded
                    )
            }.map { it.id }.toSet()
        } catch (e: Exception) {
            (currentLiked - ids)
        }

        // SoundCloud takes a moment to list a like: one made just now is not gone because it is missing there.
        val justLiked = System.currentTimeMillis() - JUST_LIKED_MS
        _recentPlaylistLikes.update { recent ->
            recent.filter { it.playlist.id !in ids && it.playlist.id in currentLiked && it.likedAt > justLiked }
        }
        _likedPlaylists.value = ids + preservedLocalIds + _recentPlaylistLikes.value.map { it.playlist.id }
        saveLikedPlaylists()
    }

    fun togglePlaylistLike(playlistId: Long, isLiked: Boolean, permalink: String? = null, urn: String? = null) {
        val current = _likedPlaylists.value.toMutableSet()
        if (isLiked) {
            current.add(playlistId)
            DownloadManager.clearDeletedPlaylistId(playlistId)
        } else {
            current.remove(playlistId)
            // DB check must not block the UI thread (Room throws on main): decide the
            // deleted-marker asynchronously and correct it once the row is known.
            DownloadManager.addDeletedPlaylistId(playlistId)
            scope.launch {
                try {
                    val db = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(appContext).downloadDao()
                    val p = db.getPlaylist(playlistId)
                    if (p?.isUserCreated == true) {
                        DownloadManager.clearDeletedPlaylistId(playlistId)
                    }
                } catch (_: Exception) { }
            }
        }
        _likedPlaylists.value = current
        DownloadManager.notifyLibraryUpdated()
        saveLikedPlaylists()
        com.alananasss.kittytune.data.sync.SyncLikes.recordPlaylist(playlistId, isLiked, permalink, urn)

        scope.launch {
            if (!isLiked && playlistId > 0) {
                try {
                    val db = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(appContext)
                    val dao = db.downloadDao()
                    val p = dao.getPlaylist(playlistId)
                    if (p != null && !p.isDownloaded && !p.isUserCreated) {
                        dao.deletePlaylist(playlistId)
                        dao.deletePlaylistRefs(playlistId)
                        dao.cleanUnreferencedEmptyTracks()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            val safePermalink = permalink ?: ""
            val isExternal = com.alananasss.kittytune.data.local.ExternalPlaylists.isExternalProvider(
                permalink, urn
            ) || playlistId == 0L
            if (isExternal) {
                return@launch
            }

            val tokenManager = com.alananasss.kittytune.data.TokenManager(appContext)
            if (tokenManager.isGuestMode()) return@launch
            val token = tokenManager.getAccessToken()
            if (!token.isNullOrEmpty()) {
                try {
                    val targetUrn = urn ?: com.alananasss.kittytune.data.network.likeTargetUrn(playlistId, safePermalink)
                    val payload = com.alananasss.kittytune.data.network.PlaylistLikeRequest(
                        likes = listOf(com.alananasss.kittytune.data.network.PlaylistLikeItem(targetUrn))
                    )

                    val response = if (isLiked) api.likePlaylist(payload) else api.unlikePlaylist(payload)

                    if (response.code() == 401) {
                        com.alananasss.kittytune.data.SessionManager.requestSessionRefresh(appContext, force = true)
                    } else if (!response.isSuccessful) {
                        // Shown as done, it would only vanish at the next refresh.
                        android.util.Log.w("LikeRepository", "playlist like of $targetUrn refused: ${response.code()}")
                        _likedPlaylists.update { if (isLiked) it - playlistId else it + playlistId }
                        if (!isLiked) DownloadManager.clearDeletedPlaylistId(playlistId)
                        kotlinx.coroutines.withContext(Dispatchers.Main) {
                            android.widget.Toast.makeText(appContext, appContext.getString(com.alananasss.kittytune.R.string.playlist_like_refused), android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    fun replaceAllLikes(serverTracks: List<Track>, currentUserId: Long? = null) {
        syncUserBookkeeping(currentUserId)

        val maxAllowedTime = System.currentTimeMillis() + 86_400_000L
        updateLikedTracks { currentLocalList ->
            val blacklist = getBlacklist()

            val serverList = serverTracks
                .filter { !blacklist.contains(it.id) }
                .map { t ->
                    val validLikedAt = t.likedAt?.takeIf { it in 1..maxAllowedTime }
                    t.copy(isLiked = true, likedAt = validLikedAt)
                }

            val localNonSoundcloud = currentLocalList.filter {
                ((it.source != null && it.source != "soundcloud") || it.id <= 0L) && !blacklist.contains(it.id)
            }

            val combined = localNonSoundcloud + serverList

            val mergedAndDeduplicated = combined
                .groupBy { it.id }
                .map { (_, tracks) -> tracks.maxByOrNull { it.likedAt ?: 0L }!! }

            com.alananasss.kittytune.domain.TrackCompaction.compact(mergedAndDeduplicated)
                .sortedByDescending { it.likedAt ?: 0L }
        }

        saveLikedTracks()
        if (currentUserId != null) isInStepWithSoundCloud = true
        _isSyncing.value = false
        scope.launch {
            com.alananasss.kittytune.data.sync.SyncLikes.seedAllMissing()
        }
    }

    internal fun applyDeltaLikes(
        outcome: LikesDeltaSync.Outcome,
        currentUserId: Long,
    ) {
        val switchedAccount = syncUserBookkeeping(currentUserId)
        val fullReplace = switchedAccount || !outcome.baselineMatchedUser
        if (!fullReplace && !outcome.hasChanges) {
            isInStepWithSoundCloud = true
            _isSyncing.value = false
            return
        }

        val maxAllowedTime = System.currentTimeMillis() + 86_400_000L
        updateLikedTracks { currentLocalList ->
            val blacklist = getBlacklist()
            val addedClean = outcome.addedTracks
                .filter { !blacklist.contains(it.id) }
                .map { t ->
                    val validLikedAt = t.likedAt?.takeIf { it in 1..maxAllowedTime }
                    t.copy(isLiked = true, likedAt = validLikedAt)
                }

            val merged = if (fullReplace) {
                val addedIds = addedClean.mapTo(HashSet(addedClean.size)) { it.id }
                val foreignKept = currentLocalList.filter {
                    ((it.source != null && it.source != "soundcloud") || it.id <= 0L) &&
                        !blacklist.contains(it.id) &&
                        it.id !in addedIds
                }.map { t ->
                    t.copy(likedAt = t.likedAt?.takeIf { it in 1..maxAllowedTime })
                }
                foreignKept + addedClean
            } else {
                val slimmer = LibraryTrackSlimmer()
                val byId = LinkedHashMap<Long, Track>(currentLocalList.size + addedClean.size)
                for (existing in currentLocalList) {
                    val isForeign = (existing.source != null && existing.source != "soundcloud") || existing.id <= 0L
                    if (existing.id in blacklist) continue
                    if (!isForeign && outcome.canRemove(existing)) continue
                    val updatedTs = if (!isForeign) outcome.updatedTimestamps[existing.id] else null
                    val validTs = (updatedTs ?: existing.likedAt)?.takeIf { it in 1..maxAllowedTime }
                    val slimmed = if (!isForeign && (existing.media != null || existing.description != null || existing.tagList != null)) {
                        slimmer.slim(existing)
                    } else {
                        existing
                    }
                    byId[existing.id] = if (updatedTs != null) {
                        slimmed.copy(
                            isLiked = true,
                            source = if (!isForeign) (existing.source ?: "soundcloud") else existing.source,
                            likedAt = validTs,
                        )
                    } else if (validTs != slimmed.likedAt || slimmed !== existing) {
                        slimmed.copy(likedAt = validTs)
                    } else {
                        slimmed
                    }
                }
                for (added in addedClean) {
                    byId[added.id] = added
                }
                byId.values.toList()
            }

            com.alananasss.kittytune.domain.TrackCompaction.compact(merged)
                .sortedByDescending { it.likedAt ?: 0L }
        }

        saveLikedTracks()
        isInStepWithSoundCloud = true
        _isSyncing.value = false
        if (fullReplace || outcome.addedTracks.isNotEmpty()) {
            scope.launch {
                com.alananasss.kittytune.data.sync.SyncLikes.seedAllMissing()
            }
        }
    }

    private fun syncUserBookkeeping(currentUserId: Long?): Boolean {
        if (currentUserId == null) return false
        val lastUserId = prefs.getLong("last_synced_user_id", -1L)
        val switched = lastUserId != -1L && lastUserId != currentUserId
        if (switched) {
            prefs.edit().remove(KEY_LOCALLY_UNLIKED_IDS).apply()
        }
        prefs.edit().putLong("last_synced_user_id", currentUserId).apply()
        cachedUserId = currentUserId
        return switched
    }

    fun likedTrackIds(): Set<Long> = _likedTrackIds.value

    fun applyRemoteLike(track: Track, likedAtMs: Long) {
        removeFromBlacklist(track.id)
        updateLikedTracks { current ->
            val safeSource = track.source ?: "soundcloud"
            if (current.any { it.id == track.id }) {
                current.map {
                    if (it.id == track.id) {
                        it.copy(
                            isLiked = true,
                            source = safeSource,
                            likedAt = likedAtMs.takeIf { t -> t > 0 } ?: it.likedAt ?: System.currentTimeMillis()
                        )
                    } else it
                }.sortedByDescending { it.likedAt ?: 0L }
            } else {
                val newTrack = track.copy(
                    isLiked = true,
                    source = safeSource,
                    likedAt = likedAtMs.takeIf { it > 0 } ?: System.currentTimeMillis()
                )
                (listOf(newTrack) + current).sortedByDescending { it.likedAt ?: 0L }
            }
        }
        saveLikedTracks()
    }

    /**
     * Applies a batch of likes merged from a paired device in a single atomic update.
     * Writes to flash storage once at the end instead of once per track.
     */
    fun applyRemoteLikesBatch(tracks: List<Pair<Track, Long>>) {
        if (tracks.isEmpty()) return
        updateBlacklist(tracks.map { it.first.id }, liked = true)
        updateLikedTracks { current ->
            val trackMap = current.associateBy { it.id }.toMutableMap()
            val now = System.currentTimeMillis()
            for ((track, likedAtMs) in tracks) {
                val safeSource = track.source ?: "soundcloud"
                val existing = trackMap[track.id]
                if (existing != null) {
                    trackMap[track.id] = existing.copy(
                        isLiked = true,
                        title = track.title ?: existing.title,
                        artworkUrl = track.artworkUrl ?: existing.artworkUrl,
                        durationMs = track.durationMs ?: existing.durationMs,
                        user = track.user ?: existing.user,
                        publisherMetadata = track.publisherMetadata ?: existing.publisherMetadata,
                        artists = track.artists ?: existing.artists,
                        source = safeSource,
                        likedAt = likedAtMs.takeIf { t -> t > 0 } ?: existing.likedAt ?: now,
                    )
                } else {
                    trackMap[track.id] = track.copy(
                        isLiked = true,
                        source = safeSource,
                        likedAt = likedAtMs.takeIf { it > 0 } ?: now,
                    )
                }
            }
            trackMap.values.sortedByDescending { it.likedAt ?: 0L }
        }
        saveLikedTracks()
    }

    fun applyRemoteUnlike(trackId: Long) {
        addToBlacklist(trackId)
        updateLikedTracks { it.filterNot { t -> t.id == trackId } }
        saveLikedTracks()
    }

    /**
     * Applies a batch of unlikes merged from a paired device in a single atomic update.
     */
    fun applyRemoteUnlikesBatch(trackIds: Set<Long>) {
        if (trackIds.isEmpty()) return
        updateBlacklist(trackIds, liked = false)
        updateLikedTracks { it.filterNot { t -> t.id in trackIds } }
        saveLikedTracks()
    }

    fun applyRemotePlaylistLike(playlistId: Long, liked: Boolean, permalinkUrl: String? = null, urn: String? = null) {
        val current = _likedPlaylists.value.toMutableSet()
        if (liked) {
            current.add(playlistId)
            DownloadManager.clearDeletedPlaylistId(playlistId)
        } else {
            current.remove(playlistId)
            DownloadManager.addDeletedPlaylistId(playlistId)
            scope.launch {
                try {
                    val db = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(appContext).downloadDao()
                    val p = db.getPlaylist(playlistId)
                    if (p?.isUserCreated == true) {
                        DownloadManager.clearDeletedPlaylistId(playlistId)
                    }
                } catch (_: Exception) { }
            }
        }
        _likedPlaylists.value = current
        DownloadManager.notifyLibraryUpdated()
        saveLikedPlaylists()
    }

    fun clear() {
        isInStepWithSoundCloud = false
        com.alananasss.kittytune.data.sync.SyncLikes.discardPendingLikes()
        pendingSaves.request()
        cachedUserId = null
        _recentPlaylistLikes.value = emptyList()
        updateLikedTracks { emptyList() }
        com.alananasss.kittytune.ui.widget.CommunityWidgetRepo.clear(appContext)
        com.alananasss.kittytune.ui.widget.CommunityWidget.refresh(appContext, force = false)
        _likedPlaylists.value = emptySet()
        _isSyncing.value = false
        prefs.edit()
            .remove(KEY_LIKED_TRACKS)
            .remove(KEY_LIKED_PLAYLISTS)
            .remove(KEY_LOCALLY_UNLIKED_IDS)
            .remove("last_synced_user_id")
            .apply()
        fileWrites.enqueue {
            synchronized(fileLock) {
                try {
                    val file = File(appContext.filesDir, LIKED_TRACKS_FILE)
                    snapshot = FavoriteSnapshot()
                    if (file.exists()) file.delete()
                    val tmpFile = File(appContext.filesDir, "$LIKED_TRACKS_FILE.tmp")
                    if (tmpFile.exists()) tmpFile.delete()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    fun setSyncing(isSync: Boolean) {
        _isSyncing.value = isSync
    }

    /**
     * Replaces a temporary ~30s Go+ snippet duration on a liked track once ExoPlayer
     * resolves the real full duration (> 45s) so it never stays stuck at 0:30 (#85).
     */
    fun healSnippetDuration(trackId: Long, realDurationMs: Long) {
        if (realDurationMs <= 45_000L || !isReady) return
        val existing = _likedTracks.value.firstOrNull { it.id == trackId } ?: return
        if (existing.actualDurationMs > 45_000L) return
        val healed = existing.copy(
            fullDuration = realDurationMs,
            durationMs = realDurationMs,
        )
        updateLikedTracks { list ->
            list.map { if (it.id == trackId) healed else it }
        }
        saveLikedTracks()
    }

    private var snapshot = FavoriteSnapshot<Track>()
    private val pendingSaves = SaveGeneration()

    private fun saveLikedTracks() {
        val ticket = pendingSaves.request()
        fileWrites.enqueue {
            synchronized(fileLock) {
                if (!pendingSaves.isCurrent(ticket)) return@synchronized
                val tracks = _likedTracks.value
                try {
                    val file = File(appContext.filesDir, LIKED_TRACKS_FILE)
                    snapshot.save(file, tracks) { items, writer -> gson.toJson(items, writer) }
                    // Keep the legacy copy until its replacement has been committed.
                    if (prefs.contains(KEY_LIKED_TRACKS)) prefs.edit().remove(KEY_LIKED_TRACKS).apply()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    internal fun restorePlaylistLikes(ids: Set<Long>) {
        _likedPlaylists.value = _likedPlaylists.value + ids
        saveLikedPlaylists()
    }

    private fun saveLikedPlaylists() {
        prefs.edit()
            .putStringSet(KEY_LIKED_PLAYLISTS, _likedPlaylists.value.map { it.toString() }.toSet())
            .apply()
    }

    private fun loadFromStorage() {
        var loadedList: List<Track>? = null
        var loadedLegacyPreferences = false
        val file = File(appContext.filesDir, LIKED_TRACKS_FILE)
        if (file.exists()) {
            try {
                FileReader(file).use { fileReader ->
                    BufferedReader(fileReader).use { bufferedReader ->
                        loadedList = gson.fromJson<Array<Track>>(bufferedReader, Array<Track>::class.java)?.filterNotNull()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        if (loadedList == null) {
            val json = prefs.getString(KEY_LIKED_TRACKS, null)
            if (json != null) {
                try {
                    loadedList = gson.fromJson<Array<Track>>(json, Array<Track>::class.java)?.filterNotNull()
                    loadedLegacyPreferences = loadedList != null
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        if (loadedList != null) {
            val restored = prepareStoredLikes(loadedList, getBlacklist(), System.currentTimeMillis())
            updateLikedTracks { com.alananasss.kittytune.domain.TrackCompaction.compact(restored.tracks) }
            if (restored.changed || loadedLegacyPreferences) saveLikedTracks()
        }

        val savedPlaylistIds =
            prefs.getStringSet(KEY_LIKED_PLAYLISTS, emptySet())?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()
        _likedPlaylists.value = savedPlaylistIds
    }
}
