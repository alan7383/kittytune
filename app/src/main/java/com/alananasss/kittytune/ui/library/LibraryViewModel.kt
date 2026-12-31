package com.alananasss.kittytune.ui.library

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.LocalArtist
import com.alananasss.kittytune.data.local.LocalPlaylist
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.network.MyPlaylistsAndReposts
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.TimedPlaylist
import com.alananasss.kittytune.data.network.fetchMyLikedPlaylistsMobile
import com.alananasss.kittytune.data.network.fetchMyPlaylistsAndRepostsMobile
import com.alananasss.kittytune.data.network.getMePreferMobile
import com.alananasss.kittytune.data.network.parseSoundCloudTimestampMs
import com.alananasss.kittytune.data.network.parseSoundCloudUrnId
import com.alananasss.kittytune.domain.GraphQlFollowsInput
import com.alananasss.kittytune.domain.GraphQlFollowsRequest
import com.alananasss.kittytune.domain.GraphQlFollowsVariables
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.utils.NetworkUtils
import com.alananasss.kittytune.data.SessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

import com.alananasss.kittytune.data.local.LibraryFolder
import com.alananasss.kittytune.data.local.LibraryItemMeta
import com.alananasss.kittytune.data.local.toTrack

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application
    private val prefs = application.getSharedPreferences("library_prefs", Context.MODE_PRIVATE)
    private val tokenManager = TokenManager(application)

    val vkTokenManager = com.alananasss.kittytune.data.vk.VkTokenManager(application)
    private val vkRepository = com.alananasss.kittytune.data.vk.VkRepository.getInstance(application)
    var activeLibrarySource by mutableStateOf(LibrarySource.SOUNDCLOUD)
    val vkTracks = mutableStateListOf<Track>()
    val vkPlaylists = mutableStateListOf<com.alananasss.kittytune.data.vk.VkPlaylist>()
    var isVkLoading by mutableStateOf(false)

    var userProfile by mutableStateOf<User?>(null)
    val likedTracks = mutableStateListOf<Track>()
    var uploadedTracks by mutableStateOf<List<Track>>(emptyList(), referentialEqualityPolicy())
        private set
    private val uploadsState = LibraryUploadsState()
    private val gson = com.google.gson.Gson()
    private val uploadsCache = LibraryUploadsCache.get(application)
    private val rebuildRequests = Channel<LibraryBuildRequest>(Channel.CONFLATED)
    private var currentBuild: LibraryBuildRequest? = null

    private var onlineItemsCache = listOf<LibraryItem>()
    private var localItemsCache = listOf<LibraryItem>()
    private var savedArtistsCache = listOf<LibraryItem>()
    private var allFoldersCache = listOf<LibraryFolder>()
    private val _allItemMetas = MutableStateFlow<Map<String, LibraryItemMeta>>(emptyMap())
    val allItemMetas = _allItemMetas.asStateFlow()
    private var itemMetasState by mutableStateOf<Map<String, LibraryItemMeta>>(emptyMap())
    private var displayLikedPlaylistIds by mutableStateOf(LikeRepository.likedPlaylists.value)
    private var allItemMetasCache: Map<String, LibraryItemMeta>
        get() = itemMetasState
        set(value) {
            itemMetasState = value
            _allItemMetas.value = value
        }

    private var _allItems by mutableStateOf<List<LibraryItem>>(emptyList(), referentialEqualityPolicy())
    private var lastFullLoadMs: Long = 0L
    private var loadJob: Job? = null

    var currentFolderId by mutableStateOf<Long?>(null)

    val currentFolder: LibraryFolder?
        get() = currentFolderId?.let { id -> allFoldersCache.find { it.id == id } }

    private val _folderStack = mutableStateListOf<Long>()
    val folderStack: List<Long> get() = _folderStack

    fun navigateToFolder(folder: LibraryFolder) {
        isReorderMode = false
        _folderStack.add(folder.id)
        currentFolderId = folder.id
    }

    fun navigateUp(): Boolean {
        isReorderMode = false
        if (_folderStack.isNotEmpty()) {
            _folderStack.removeAt(_folderStack.size - 1)
            currentFolderId = _folderStack.lastOrNull()
            return true
        }
        if (currentFolderId != null) {
            currentFolderId = null
            return true
        }
        return false
    }

    fun navigateToRoot() {
        isReorderMode = false
        _folderStack.clear()
        currentFolderId = null
    }

    fun onLibrarySourceChanged(source: LibrarySource) {
        if (activeLibrarySource == source) return
        activeLibrarySource = source
        if (source == LibrarySource.VK) {
            loadVkData()
        }
    }

    fun loadVkData(forceRefresh: Boolean = false) {
        if (!vkTokenManager.isLoggedIn()) {
            vkTracks.clear()
            vkPlaylists.clear()
            return
        }
        viewModelScope.launch {
            isVkLoading = true
            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    val userAudios = vkRepository.getUserAudios(offset = 0, count = 100)
                    val playlists = vkRepository.getPlaylists()
                    kotlinx.coroutines.withContext(Dispatchers.Main) {
                        vkTracks.clear()
                        vkTracks.addAll(userAudios.tracks)
                        vkPlaylists.clear()
                        vkPlaylists.addAll(playlists)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isVkLoading = false
            }
        }
    }

    val displayedItems: List<LibraryItem>
        get() {
            if (activeLibrarySource == LibrarySource.VK) {
                if (!vkTokenManager.isLoggedIn()) return emptyList()
                val vkItems = mutableListOf<LibraryItem>()
                val vkUser = vkTokenManager.getUser()
                val fullName = vkUser?.fullName ?: "VKontakte"

                val vkSavedTracks = Playlist(
                    id = -100L,
                    title = app.getString(R.string.lib_vk_saved_tracks),
                    artworkUrl = vkUser?.photoMax ?: "",
                    calculatedArtworkUrl = null,
                    trackCount = vkTracks.size,
                    user = User(vkTokenManager.userId, fullName, null),
                    tracks = vkTracks.toList(),
                    permalinkUrl = "vk_likes"
                )
                vkItems.add(LibraryItem.PlaylistItem(vkSavedTracks, System.currentTimeMillis(), "vk_likes", false, isOwn = true))

                vkPlaylists.forEach { pl ->
                    val p = Playlist(
                        id = pl.id,
                        title = pl.title,
                        artworkUrl = pl.coverUrl,
                        calculatedArtworkUrl = null,
                        trackCount = pl.count,
                        user = User(pl.ownerId, fullName, null),
                        tracks = null,
                        permalinkUrl = "vk_playlist:${pl.ownerId}_${pl.id}_${pl.accessHash ?: ""}"
                    )
                    vkItems.add(LibraryItem.PlaylistItem(p, System.currentTimeMillis(), "vk_playlist:${pl.id}", false, isOwn = true))
                }

                return if (searchQuery.isBlank()) {
                    vkItems
                } else {
                    vkItems.filter { item ->
                        if (item is LibraryItem.PlaylistItem) {
                            item.playlist.title?.contains(searchQuery, ignoreCase = true) == true
                        } else true
                    }
                }
            }

            return if (publishedFolderId == currentFolderId) soundCloudDisplayedItems else emptyList()
        }

    private var publishedFolderId by mutableStateOf<Long?>(null)
    val isPreparingFolder: Boolean get() = publishedFolderId != currentFolderId
    private var soundCloudDisplayedItems by mutableStateOf<List<LibraryItem>>(emptyList(), referentialEqualityPolicy())
    var displayedUploads by mutableStateOf<List<Track>>(emptyList(), referentialEqualityPolicy())
        private set

    internal val sort: LibrarySort get() = LibrarySort.of(sortOption, isSortDescending, selectedFilter)

    /** An order made by hand is taken up again as it was left, never redone from what is on screen. */
    internal fun chooseSort(sort: LibrarySort) {
        if (sort == LibrarySort.MANUAL) {
            if (manualOrder.isEmpty()) enableManualOrder() else sortOption = LibrarySortOption.MANUAL
        } else {
            sortOption = sort.option
            isSortDescending = sort.descending
        }
        isReorderMode = sort == LibrarySort.MANUAL
    }

    private fun libraryQuery() = LibraryQuery(currentFolderId, searchQuery, selectedFilter,
        ownershipFilter, stationFilter, sortOption, isSortDescending, userProfile?.id, userProfile?.username, downloadedOnly)

    var isLoading by mutableStateOf(true)
    var isOfflineMode by mutableStateOf(false)
    var searchQuery by mutableStateOf("")
    var isGuestUser by mutableStateOf(false)
    var showLocalMedia by mutableStateOf(false)
    val isSyncing = LikeRepository.isSyncing
    var selectedFilter by mutableStateOf<LibraryFilter?>(null)
    var ownershipFilter by mutableStateOf(OwnershipFilter.ALL)
    var stationFilter by mutableStateOf(StationFilter.ALL)
    /** Only the playlists, albums and stations kept on this device. */
    var downloadedOnly by mutableStateOf(false)
    var isGridLayout by mutableStateOf(prefs.getBoolean("is_grid_layout", true))
    var isSortDescending by mutableStateOf(prefs.getBoolean("library_sort_descending", true))
    /**
     * The order chosen by dragging cards in the grid. Only used when [sortOption]
     * is [LibrarySortOption.MANUAL]; it is a list of [LibraryItem.key]s so it
     * survives the refresh of every other field.
     */
    var manualOrder by mutableStateOf(
        prefs.getString("library_manual_order", null)
            ?.split('\n')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
    )
        private set
    var isReorderMode by mutableStateOf(false)
    var sortOption by mutableStateOf(
        try {
            LibrarySortOption.valueOf(
                prefs.getString("library_sort_option", LibrarySortOption.RECENTS.name) ?: LibrarySortOption.RECENTS.name
            )
        } catch (e: Exception) {
            LibrarySortOption.RECENTS
        }
    )
    var uploadsSortOption by mutableStateOf(
        try {
            UploadsSortOption.valueOf(
                prefs.getString("uploads_sort_option", UploadsSortOption.RECENTLY_ADDED.name) ?: UploadsSortOption.RECENTLY_ADDED.name
            )
        } catch (e: Exception) {
            UploadsSortOption.RECENTLY_ADDED
        }
    )
    var uploadsPrivacyFilter by mutableStateOf(
        try {
            UploadsPrivacyFilter.valueOf(
                prefs.getString("uploads_privacy_filter", UploadsPrivacyFilter.ALL.name) ?: UploadsPrivacyFilter.ALL.name
            )
        } catch (e: Exception) {
            UploadsPrivacyFilter.ALL
        }
    )

    private var isHydratingLikes = false

    private val api = RetrofitClient.create(application)
    private val db = AppDatabase.getDatabase(application).downloadDao()
    private val folderDao = AppDatabase.getDatabase(application).folderDao()

    init {
        viewModelScope.launch {
            val cached = try {
                uploadsCache.read().orEmpty()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Log.w("LibraryVM", "Failed to restore uploads cache", e)
                emptyList()
            }
            if (uploadsState.restore(cached)) publishUploads(persist = uploadsState.editedDuringRestore)
        }
        viewModelScope.launch {
            collectLibraryResults(rebuildRequests.receiveAsFlow(),
                isCurrent = { it === currentBuild },
                compute = { request -> request.build() },
                publish = { _allItems = it })
        }
        viewModelScope.launch {
            collectLibraryResults(snapshotFlow { displayRequest() },
                isCurrent = { it.sameInputs(displayRequest()) },
                compute = { request -> request to request.select() },
                publish = { (request, items) ->
                    Snapshot.withMutableSnapshot {
                        publishedFolderId = request.folderId
                        soundCloudDisplayedItems = items
                    }
                })
        }
        viewModelScope.launch {
            collectLibraryResults(snapshotFlow { uploadsRequest() },
                isCurrent = { it.sameInputs(uploadsRequest()) },
                compute = { request -> request.select() },
                publish = { displayedUploads = it })
        }

        // Last session's playlists are shown until loadOnlineData has the current ones.
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) {
                try {
                    val type = object : com.google.gson.reflect.TypeToken<List<CachedOnlineItem>>() {}.type
                    prefs.getString(ONLINE_CACHE_KEY, null)?.let { gson.fromJson<List<CachedOnlineItem>>(it, type) }
                } catch (e: Exception) {
                    Log.w("LibraryVM", "ignoring unreadable online cache", e)
                    null
                }
            }.orEmpty()
            if (cached.isNotEmpty() && onlineItemsCache.isEmpty()) {
                onlineItemsCache = cached.map { LibraryItem.PlaylistItem(it.playlist, it.timestamp) }
                rebuildAllItems()
            }
        }

        viewModelScope.launch {
            snapshotFlow { isGridLayout }.collect { isGrid ->
                prefs.edit().putBoolean("is_grid_layout", isGrid).apply()
            }
        }

        viewModelScope.launch {
            snapshotFlow { sortOption }.collect { opt ->
                prefs.edit().putString("library_sort_option", opt.name).apply()
            }
        }

        viewModelScope.launch {
            snapshotFlow { isSortDescending }.collect { prefs.edit().putBoolean("library_sort_descending", it).apply() }
        }

        viewModelScope.launch {
            snapshotFlow { uploadsSortOption }.collect { opt ->
                prefs.edit().putString("uploads_sort_option", opt.name).apply()
            }
        }

        viewModelScope.launch {
            snapshotFlow { uploadsPrivacyFilter }.collect { filter ->
                prefs.edit().putString("uploads_privacy_filter", filter.name).apply()
            }
        }

        viewModelScope.launch {
            LikeRepository.likedPlaylists.collect { displayLikedPlaylistIds = it }
        }

        viewModelScope.launch {
            LikeRepository.likedTracks.collect { tracksFromRepo ->
                Snapshot.withMutableSnapshot { reconcileLibraryList(likedTracks, tracksFromRepo) }
            }
        }

        viewModelScope.launch {
            SessionManager.isClientIdValid.collect { isReady ->
                if (isReady) {
                    loadData()
                }
            }
        }

        viewModelScope.launch {
            DownloadManager.libraryUpdated.collect {
                if (SessionManager.isClientIdValid.value) {
                    loadData()
                }
            }
        }

        viewModelScope.launch {
            com.alananasss.kittytune.ui.profile.ProfileViewModel.refreshTrigger.collect {
                if (SessionManager.isClientIdValid.value) {
                    loadData(forceRefresh = true)
                }
            }
        }

        viewModelScope.launch {
            MusicManager.trackUpdatedFlow.collect { updatedTrack ->
                if (uploadsState.update(updatedTrack)) publishUploads()
            }
        }

        viewModelScope.launch {
            MusicManager.trackDeletedFlow.collect { deletedTrackId ->
                if (uploadsState.delete(deletedTrackId)) publishUploads()
            }
        }

        viewModelScope.launch {
            combine(LikeRepository.recentPlaylistLikesFlow, LikeRepository.likedPlaylists) { _, _ -> }.collect {
                rebuildAllItems()
            }
        }

        viewModelScope.launch {
            com.alananasss.kittytune.data.PlaylistPartsStore.chains.collect { rebuildAllItems() }
        }

        viewModelScope.launch {
            DownloadManager.deletedPlaylistIds.collect {
                rebuildAllItems()
            }
        }

        viewModelScope.launch {
            folderDao.getAllFolders().collect { folders ->
                allFoldersCache = folders
                rebuildAllItems()
            }
        }

        viewModelScope.launch {
            folderDao.getAllItemMetas().collect { metas ->
                allItemMetasCache = withContext(Dispatchers.Default) { metas.associateBy { it.itemKey } }
                rebuildAllItems()
            }
        }

        viewModelScope.launch {
            combine(
                db.getAllPlaylists(),
                LikeRepository.likedPlaylists,
                DownloadManager.deletedPlaylistIds
            ) { allLocalPlaylists, likedIds, deletedIds ->
                allLocalPlaylists.filter { local ->
                    !deletedIds.contains(local.id) && (local.id < 0 || local.isUserCreated || !local.localCoverPath.isNullOrEmpty() || local.isDownloaded || likedIds.contains(local.id) || com.alananasss.kittytune.data.local.ExternalPlaylists.isExternalPermalink(local.permalinkUrl))
                }
            }.flowOn(Dispatchers.Default).collectLatest { localPlaylists ->
                val localIds = localPlaylists.map { it.id }.toSet()
                DownloadManager.clearDeletedPlaylistIds(localIds)
                val metas = allItemMetasCache
                localItemsCache = withContext(Dispatchers.IO) {
                    val songsAddedAt = db.getLastSongAddedAt().associate { it.playlistId to it.addedAt }
                    localPlaylists.map { local ->
                        currentCoroutineContext().ensureActive()
                        val localCoverFile = java.io.File(app.filesDir, "playlist_cover_${local.id}.jpg")
                        val effectiveCover = local.localCoverPath ?: if (localCoverFile.exists()) localCoverFile.absolutePath else null
                        val finalArtwork =
                            if (!effectiveCover.isNullOrEmpty()) effectiveCover else local.artworkUrl
                        val isSystemPl = local.permalinkUrl?.contains("discover/sets/") == true ||
                                local.permalinkUrl?.contains("system-playlists") == true ||
                                local.permalinkUrl?.contains("your-playback") == true
                        val reconstructedUrn = when {
                            isSystemPl && local.permalinkUrl != null -> {
                                if (local.permalinkUrl.contains("your-playback")) {
                                    val yr = local.permalinkUrl.substringAfterLast(":", "").takeIf { it.isNotEmpty() }
                                    val userId = com.alananasss.kittytune.data.local.PlayerPreferences(app).getCachedUserId()
                                    if (userId != 0L && yr != null) "soundcloud:system-playlists:your-playback:$userId:$yr"
                                    else "soundcloud:system-playlists:${local.permalinkUrl.substringAfter("discover/sets/")}"
                                } else {
                                    "soundcloud:system-playlists:${local.permalinkUrl.substringAfter("discover/sets/")}"
                                }
                            }
                            else -> null
                        }

                        val p = Playlist(
                            id = local.id,
                            title = local.title,
                            artworkUrl = finalArtwork,
                            calculatedArtworkUrl = null,
                            trackCount = local.trackCount,
                            user = User(0, local.artist, null),
                            tracks = null,
                            isAlbum = local.isAlbum,
                            permalinkUrl = local.permalinkUrl,
                            urn = reconstructedUrn
                        )

                        val key = LibraryItem.getPlaylistCanonicalKey(p)
                        val meta = metas[key]
                        val isPinned = if (meta?.folderId == null) (meta?.isPinned == true) else false
                        LibraryItem.PlaylistItem(p, local.addedAt, key, isPinned, isOwn = local.isUserCreated, isDownloaded = local.isDownloaded,
                            updatedAt = songsAddedAt[local.id] ?: 0L)
                    }
                }
                rebuildAllItems()
            }
        }

        viewModelScope.launch {
            DownloadManager.getSavedArtists().collect { artists ->
                savedArtistsCache = withContext(Dispatchers.Default) {
                    artists.map { LibraryItem.ArtistItem(it, it.savedAt, "artist_${it.id}", false) }
                }
                rebuildAllItems()
            }
        }
    }

    private fun rebuildAllItems() {
        val justLiked = LikeRepository.recentPlaylistLikes.map { LibraryItem.PlaylistItem(it.playlist, it.likedAt) }
        val onlineCounts = onlineItemsCache.mapNotNull { (it as? LibraryItem.PlaylistItem)?.playlist }
            .associate { it.id to (it.trackCount ?: 0) }
        val request = LibraryBuildRequest(withPlaylistChains(withRecentLikes(onlineItemsCache, justLiked), onlineCounts),
            withPlaylistChains(localItemsCache, onlineCounts), savedArtistsCache,
            allFoldersCache, allItemMetasCache, DownloadManager.deletedPlaylistIds.value)
        currentBuild = request
        rebuildRequests.trySend(request)
    }

    /**
     * The library as it should read with long playlists joined (issue #128): a part is not listed on its own,
     * it is the rest of its head, and the head counts the whole chain.
     *
     * The count comes from SoundCloud's counts of the head and each part ([onlineCounts]): this device's copy of
     * a head can be reset to the head's own 500 by a metadata sync, so for it the larger of the two is kept.
     */
    private fun withPlaylistChains(items: List<LibraryItem>, onlineCounts: Map<Long, Int>): List<LibraryItem> {
        val chains = com.alananasss.kittytune.data.PlaylistPartsStore.chains.value
        if (chains.isEmpty()) return items
        val parts = chains.values.flatten().toHashSet()
        return items.mapNotNull { item ->
            val playlist = (item as? LibraryItem.PlaylistItem)?.playlist ?: return@mapNotNull item
            val chain = chains[playlist.id]
            when {
                playlist.id in parts -> null
                chain != null -> {
                    val chainCount = (onlineCounts[playlist.id] ?: 0) + chain.sumOf { onlineCounts[it] ?: 0 }
                    item.copy(playlist = playlist.copy(trackCount = maxOf(playlist.trackCount ?: 0, chainCount)))
                }
                else -> item
            }
        }
    }

    private fun displayRequest() = LibraryDisplayRequest(_allItems, allItemMetasCache,
        displayLikedPlaylistIds, manualOrder, libraryQuery())

    private fun uploadsRequest() = LibraryUploadsRequest(uploadedTracks, searchQuery,
        uploadsPrivacyFilter, uploadsSortOption)

    private fun publishUploads(persist: Boolean = true) {
        uploadedTracks = uploadsState.tracks
        if (persist) uploadsCache.write(uploadedTracks)
    }

    fun createFolder(
        name: String,
        parentFolderId: Long? = currentFolderId,
        itemToMoveKey: String? = null,
        folderToMoveId: Long? = null
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val newFolder = LibraryFolder(
                name = name.trim(),
                parentFolderId = parentFolderId
            )
            val newFolderId = folderDao.insertFolder(newFolder)
            if (itemToMoveKey != null) {
                moveItemToFolder(itemToMoveKey, newFolderId)
            }
            if (folderToMoveId != null) {
                moveFolderToFolder(folderToMoveId, newFolderId)
            }
        }
    }

    fun renameFolder(folderId: Long, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            folderDao.renameFolder(folderId, newName.trim())
        }
    }

    fun setFolderCover(folderId: Long, bitmap: android.graphics.Bitmap, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val savedPath = com.alananasss.kittytune.data.local.FolderCovers.saveBitmap(app, folderId, bitmap)
            if (savedPath != null) {
                folderDao.updateFolderCover(folderId, savedPath)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                onResult(savedPath != null)
            }
        }
    }

    fun setFolderGifCover(folderId: Long, uri: android.net.Uri, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val savedPath = com.alananasss.kittytune.data.local.FolderCovers.saveGif(app, folderId, uri)
            if (savedPath != null) {
                folderDao.updateFolderCover(folderId, savedPath)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                onResult(savedPath != null)
            }
        }
    }

    fun removeFolderCover(folderId: Long) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.alananasss.kittytune.data.local.FolderCovers.clear(app, folderId)
            folderDao.updateFolderCover(folderId, null)
        }
    }

    fun deleteFolder(folder: LibraryFolder) {
        viewModelScope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.alananasss.kittytune.data.local.FolderCovers.clear(app, folder.id)
            }
            folderDao.deleteFolderSafely(folder.id)
            if (currentFolderId == folder.id) {
                navigateUp()
            }
        }
    }

    fun isItemPinned(itemKey: String, defaultPinned: Boolean = false): Boolean {
        return allItemMetasCache[itemKey]?.isPinned ?: defaultPinned
    }

    fun togglePinItem(itemKey: String, defaultPinned: Boolean = false) {
        viewModelScope.launch {
            val currentMeta = allItemMetasCache[itemKey]
            val currentPinned = currentMeta?.isPinned ?: defaultPinned
            val newPinned = !currentPinned
            folderDao.upsertItemMeta(
                LibraryItemMeta(
                    itemKey = itemKey,
                    folderId = currentMeta?.folderId,
                    isPinned = newPinned
                )
            )
        }
    }

    fun togglePinFolder(folderId: Long) {
        viewModelScope.launch {
            val folder = allFoldersCache.find { it.id == folderId } ?: return@launch
            val newPinned = !folder.isPinned
            folderDao.setFolderPinned(folderId, newPinned)
        }
    }

    fun moveItemToFolder(itemKey: String, targetFolderId: Long?) {
        viewModelScope.launch {
            folderDao.upsertItemMeta(
                LibraryItemMeta(
                    itemKey = itemKey,
                    folderId = targetFolderId,
                    isPinned = false
                )
            )
        }
    }

    /**
     * Switches to the manual order, seeded from what is on screen so turning
     * reordering on never makes the library jump under the finger.
     */
    fun enableManualOrder() {
        val visible = displayedItems.map { it.key }
        if (visible.isNotEmpty()) {
            val visibleSet = visible.toSet()
            val existingKeys = manualOrder.toHashSet()
            val missing = visible.filter { it !in existingKeys }
            val base = if (missing.isNotEmpty()) {
                missing + manualOrder
            } else {
                manualOrder.toMutableList()
            }.toMutableList()

            var nextVisible = 0
            for (i in base.indices) {
                if (base[i] in visibleSet && nextVisible < visible.size) {
                    base[i] = visible[nextVisible++]
                }
            }
            manualOrder = base.distinct()
            prefs.edit().putString("library_manual_order", manualOrder.joinToString("\n")).apply()
        }
        sortOption = LibrarySortOption.MANUAL
    }

    /**
     * Moves [fromKey] to the position currently held by [toKey], then persists
     * the order. The order is global: keys hidden by the current filter keep
     * their place, so reordering playlists does not erase the album order.
     */
    fun moveLibraryItem(fromKey: String, toKey: String) {
        if (fromKey == toKey) return
        val visible = displayedItems.map { it.key }.toMutableList()
        val fromIndex = visible.indexOf(fromKey)
        val toIndex = visible.indexOf(toKey)
        if (fromIndex < 0 || toIndex < 0) return

        visible.removeAt(fromIndex)
        visible.add(toIndex.coerceIn(0, visible.size), fromKey)

        val existingKeys = manualOrder.toHashSet()
        val missingInManual = visible.filter { it !in existingKeys }
        val baseOrder = if (missingInManual.isNotEmpty()) {
            missingInManual + manualOrder
        } else {
            manualOrder
        }

        val visibleSet = visible.toSet()
        val merged = (baseOrder + visible).distinct().toMutableList()
        var nextVisible = 0
        for (index in merged.indices) {
            if (merged[index] in visibleSet) {
                merged[index] = visible[nextVisible++]
            }
        }
        manualOrder = merged
        val byKey = soundCloudDisplayedItems.associateBy { it.key }
        val reordered = visible.mapNotNull { byKey[it] }
        soundCloudDisplayedItems = if (currentFolderId == null) {
            reordered.filter { it.isPinned } + reordered.filter { !it.isPinned }
        } else reordered
        prefs.edit().putString("library_manual_order", merged.joinToString("\n")).apply()
    }

    fun moveFolderToFolder(folderId: Long, targetFolderId: Long?) {
        if (folderId == targetFolderId) return
        viewModelScope.launch {
            folderDao.moveFolder(folderId, targetFolderId)
        }
    }

    fun getAvailableTargetFolders(movingFolderId: Long?): List<LibraryFolder> {
        return allFoldersCache.filter { folder ->
            folder.parentFolderId == currentFolderId && (movingFolderId == null || folder.id != movingFolderId)
        }
    }

    fun getAllPlaylistsInFolder(folderId: Long, recursive: Boolean = false): List<Playlist> {
        if (!recursive) {
            return _allItems.filterIsInstance<LibraryItem.PlaylistItem>().filter { item ->
                allItemMetasCache[item.key]?.folderId == folderId
            }.map { it.playlist }
        }
        val targetFolderIds = mutableSetOf(folderId)
        val queue = ArrayDeque<Long>()
        queue.add(folderId)
        while (queue.isNotEmpty()) {
            val parentId = queue.removeFirst()
            val subFolders = allFoldersCache.filter { it.parentFolderId == parentId }
            for (sub in subFolders) {
                if (targetFolderIds.add(sub.id)) {
                    queue.add(sub.id)
                }
            }
        }
        return _allItems.filterIsInstance<LibraryItem.PlaylistItem>().filter { item ->
            val fId = allItemMetasCache[item.key]?.folderId
            fId != null && targetFolderIds.contains(fId)
        }.map { it.playlist }
    }

    fun playFolder(
        folderId: Long,
        playerViewModel: com.alananasss.kittytune.ui.player.PlayerViewModel,
        shuffle: Boolean = false,
        recursive: Boolean = false
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val playlists = getAllPlaylistsInFolder(folderId, recursive = recursive)
            val allTracks = mutableListOf<Track>()
            playlists.forEach { playlist ->
                val tracks = playlist.tracks
                if (!tracks.isNullOrEmpty()) {
                    allTracks.addAll(tracks)
                } else {
                    val localTracks = db.getTracksForPlaylistSync(playlist.id)
                    if (localTracks.isNotEmpty()) {
                        allTracks.addAll(
                            localTracks.map { local -> local.toTrack(artworkOverride = local.artworkUrl) }
                        )
                    } else if (playlist.id > 0) {
                        try {
                            com.alananasss.kittytune.data.network.PlaylistSecretTokenStore.rememberFromPlaylist(playlist)
                            val online = com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository.fetcher.fetchPlaylistResult(
                                RetrofitClient.create(getApplication()),
                                com.alananasss.kittytune.data.network.playlistUrnForId(playlist.id),
                                playlist.secretToken,
                            ).playlist
                            if (!online.tracks.isNullOrEmpty()) {
                                val hydrated = com.alananasss.kittytune.data.DownloadManager.hydrateTracksIfNeeded(online.tracks!!)
                                allTracks.addAll(hydrated)
                            }
                        } catch (e: Exception) {
                            Log.e("LibraryVM", "Failed to load online playlist ${playlist.id}", e)
                        }
                    }
                }
            }
            if (allTracks.isNotEmpty()) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    val finalTracks = if (shuffle) allTracks.shuffled() else allTracks
                    playerViewModel.playPlaylist(finalTracks, 0)
                }
            }
        }
    }

    fun loadData(forceRefresh: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!forceRefresh && userProfile != null && (now - lastFullLoadMs) < 2 * 60 * 1000L) return
        if (loadJob?.isActive == true && !forceRefresh) return

        val playerPrefs = PlayerPreferences(getApplication<Application>())
        showLocalMedia = playerPrefs.getLocalMediaEnabled()

        isGuestUser = tokenManager.isGuestMode()
        val token = tokenManager.getAccessToken()
        if (isGuestUser || token.isNullOrEmpty()) {
            loadJob?.cancel()
            lastFullLoadMs = 0L
        }
        if (!isGuestUser && token.isNullOrEmpty()) {
            isLoading = false
            return
        }

        if (isGuestUser) {
            userProfile = User(0, app.getString(R.string.guest_user), null)
            uploadsState.replace(emptyList())
            publishUploads(persist = false)
            uploadsCache.write(null)
            isOfflineMode = false
            isLoading = false
            return
        }

        val previousLoad = loadJob
        previousLoad?.cancel()
        loadJob = viewModelScope.launch {
            previousLoad?.join()
            isLoading = true
            if (NetworkUtils.isInternetAvailable(getApplication())) {
                try {
                    isOfflineMode = false
                    val user = api.getMePreferMobile()
                    userProfile = user
                    val pPrefs = com.alananasss.kittytune.data.local.PlayerPreferences(app)
                    pPrefs.setCachedUserId(user.id)
                    pPrefs.setCachedUsername(user.username)
                    if (user.consumerPlanTitle != null) {
                        pPrefs.rememberSoundCloudTier(user)
                    }
                    lastFullLoadMs = System.currentTimeMillis()
                    loadOnlineData(user, forceRefresh = forceRefresh)
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    Log.e("LibraryVM", "online error or not connected", e)
                    isLoading = false
                }
            } else {
                isOfflineMode = true
                isLoading = false
            }
        }
    }

    private suspend fun loadOnlineData(user: User, forceRefresh: Boolean = false) {
        DownloadManager.refreshFollowings(force = forceRefresh)
        kotlinx.coroutines.coroutineScope {
            try {
                withContext(Dispatchers.IO) {
                    val likedPlaylistsDeferred = async {
                        try {
                            api.fetchMyLikedPlaylistsMobile() to true
                        } catch (e: Exception) {
                            currentCoroutineContext().ensureActive()
                            Log.e("LibraryVM", "Failed to fetch playlist likes", e)
                            emptyList<TimedPlaylist>() to false
                        }
                    }
                    val myPostsDeferred = async {
                        try {
                            api.fetchMyPlaylistsAndRepostsMobile() to true
                        } catch (e: Exception) {
                            currentCoroutineContext().ensureActive()
                            Log.e("LibraryVM", "Failed to fetch created and reposted playlists", e)
                            MyPlaylistsAndReposts() to false
                        }
                    }
                    val uploadedTracksDeferred = async {
                        val tracks = mutableListOf<Track>()
                        try {
                            val firstPage = api.getUserTracks(user.id, limit = 50)
                            tracks.addAll(firstPage.collection.filterNotNull())
                            var nextUrl = firstPage.next_href
                            val pages = LibraryPageGuard()
                            while (nextUrl != null && pages.count < 5) {
                                pages.visit(nextUrl)
                                val nextPage = api.getUserTracksNextPage(nextUrl)
                                tracks.addAll(nextPage.collection.filterNotNull())
                                nextUrl = nextPage.next_href
                            }
                        } catch (e: Exception) {
                            currentCoroutineContext().ensureActive()
                            Log.e("LibraryVM", "Failed to fetch uploaded tracks", e)
                            return@async null
                        }
                        tracks
                    }
                    val (likedResponse, likesComplete) = likedPlaylistsDeferred.await()
                    val (postsResponse, postsComplete) = myPostsDeferred.await()
                    val createdResponse = postsResponse.created.map { it.playlist }

                    // Resolve local cover overrides from one Room snapshot, not one query per card.
                    val localPlaylistsById = try {
                        db.getAllPlaylistsList().associateBy { it.id }
                    } catch (e: Exception) {
                        currentCoroutineContext().ensureActive()
                        Log.w("LibraryVM", "Failed to load local cover overrides", e)
                        emptyMap()
                    }

                    fun applyLocalCover(playlist: Playlist): Playlist {
                        val localCoverFile = java.io.File(app.filesDir, "playlist_cover_${playlist.id}.jpg")
                        val localInDb = localPlaylistsById[playlist.id]
                        val effectiveCover = localInDb?.localCoverPath ?: if (localCoverFile.exists()) localCoverFile.absolutePath else null
                        return if (!effectiveCover.isNullOrEmpty()) playlist.copy(artworkUrl = effectiveCover) else playlist
                    }

                    val newOnlineItems = mutableListOf<LibraryItem>()
                    val addedPlaylistIds = mutableSetOf<Long>()
                    val trulyLikedIds = mutableSetOf<Long>()

                    likedResponse.forEach { item ->
                        val pl = item.playlist
                        if (!item.isSystemPlaylist) {
                            if (pl.id != 0L && addedPlaylistIds.add(pl.id)) {
                                trulyLikedIds.add(pl.id)
                                newOnlineItems.add(LibraryItem.PlaylistItem(applyLocalCover(pl), item.timestampMs))
                            }
                        } else {
                            val numericSuffix = parseSoundCloudUrnId(item.urn)
                            val numId = systemPlaylistLibraryId(item.urn)
                            if (numId != 0L && addedPlaylistIds.add(numId)) {
                                trulyLikedIds.add(numId)
                                val stationPermalink = pl.permalinkUrl
                                    ?: if (item.urn.contains("artist-stations")) "https://soundcloud.com/discover/sets/artist-stations:$numericSuffix" else "https://soundcloud.com/discover/sets/track-stations:$numericSuffix"
                                val fakePlaylist = pl.copy(
                                    id = numId,
                                    tracks = null,
                                    permalinkUrl = stationPermalink,
                                    urn = item.urn
                                )
                                newOnlineItems.add(LibraryItem.PlaylistItem(fakePlaylist, item.timestampMs))
                            }
                        }
                    }

                    postsResponse.created.forEach { item ->
                        val playlist = item.playlist
                        if (addedPlaylistIds.add(playlist.id)) {
                            val date = parseSoundCloudTimestampMs(playlist.createdAt).takeIf { it > 0L } ?: item.timestampMs
                            newOnlineItems.add(LibraryItem.PlaylistItem(applyLocalCover(playlist), date))
                        }
                    }

                    if (postsComplete) {
                        // Which of the account's playlists are parts of a longer one (issue #128), and which copies
                        // here are of playlists SoundCloud no longer has.
                        launch(Dispatchers.IO) {
                            try {
                                DownloadManager.discoverPlaylistParts(createdResponse)
                                DownloadManager.forgetPlaylistsGoneFromSoundCloud(createdResponse.map { it.id }.toSet())
                            } catch (e: Exception) {
                                currentCoroutineContext().ensureActive()
                                Log.w("LibraryVM", "Failed to read playlist parts", e)
                            }
                        }
                    }
                    launch(Dispatchers.IO) {
                        // Deleted here a moment ago: the list SoundCloud sent may predate it, so no copy comes back.
                        val justDeleted = DownloadManager.deletedPlaylistIds.value
                        createdResponse.forEach { playlist ->
                            if (playlist.id in justDeleted) return@forEach
                            try {
                                val localInDb = localPlaylistsById[playlist.id]
                                if (localInDb == null) {
                                    db.cacheOnlinePlaylist(
                                        LocalPlaylist(
                                            id = playlist.id,
                                            title = playlist.title ?: app.getString(R.string.untitled_track),
                                            artist = playlist.user?.username ?: user.username ?: app.getString(R.string.unknown_artist),
                                            artworkUrl = playlist.fullResArtwork,
                                            localCoverPath = null,
                                            trackCount = playlist.trackCount ?: playlist.tracks?.size ?: 0,
                                            isUserCreated = true,
                                            permalinkUrl = playlist.permalinkUrl,
                                            isAlbum = playlist.isRealAlbum,
                                            isDownloaded = false
                                        )
                                    )
                                }
                                if (localInDb?.isUserCreated != true) {
                                    db.markPlaylistCreated(playlist.id)
                                }
                            } catch (e: Exception) {
                                currentCoroutineContext().ensureActive()
                                e.printStackTrace()
                            }
                        }
                    }

                    postsResponse.reposted.forEach { item ->
                        val playlist = item.playlist
                        if (addedPlaylistIds.add(playlist.id)) {
                            val date = item.timestampMs.takeIf { it > 0L } ?: parseSoundCloudTimestampMs(playlist.createdAt)
                            newOnlineItems.add(LibraryItem.PlaylistItem(applyLocalCover(playlist), date))
                        }
                    }

                    if (likesComplete) {
                        LikeRepository.setLikedPlaylists(trulyLikedIds)
                    } else {
                        // A partial page can prove membership, never removal.
                        LikeRepository.restorePlaylistLikes(trulyLikedIds)
                    }
                    if (likesComplete && postsComplete) {
                        launch(Dispatchers.IO) {
                            try {
                                DownloadManager.dropNeedlessPlaylistCopies(addedPlaylistIds.toSet())
                            } catch (e: Exception) {
                                currentCoroutineContext().ensureActive()
                                e.printStackTrace()
                            }
                        }
                    }

                    // Playlists are on screen as soon as they arrive; uploads and likes (many pages) keep loading below.
                    withContext(Dispatchers.Main) {
                        onlineItemsCache = newOnlineItems
                        rebuildAllItems()
                        isLoading = false
                    }
                    // Never replace a complete cache with a partial answer.
                    if (likesComplete && postsComplete) launch(Dispatchers.IO) {
                        try {
                            val toCache = newOnlineItems.filterIsInstance<LibraryItem.PlaylistItem>()
                                .map { CachedOnlineItem(it.playlist.copy(tracks = null, trackCount = it.playlist.trackCount ?: it.playlist.tracks?.size), it.timestamp) }
                            prefs.edit().putString(ONLINE_CACHE_KEY, gson.toJson(toCache)).apply()
                        } catch (e: Exception) {
                            Log.w("LibraryVM", "could not cache online library", e)
                        }
                    }

                    // Never replace a complete offline cache with a failed or partial response.
                    uploadedTracksDeferred.await()?.let { uploadedResponse ->
                        withContext(Dispatchers.Main) {
                            uploadsState.replace(uploadedResponse)
                            publishUploads()
                        }
                    }

                    runLibraryHydration(
                        acquire = {
                            onlineItemsCache = newOnlineItems
                            rebuildAllItems()
                            if (isHydratingLikes) {
                                isLoading = false
                                false
                            } else {
                                isHydratingLikes = true
                                LikeRepository.setSyncing(true)
                                true
                            }
                        },
                        release = {
                            isHydratingLikes = false
                            isLoading = false
                            LikeRepository.setSyncing(false)
                        },
                        work = {
                            LikeRepository.awaitReady()
                            val slimmer = com.alananasss.kittytune.data.LibraryTrackSlimmer()
                            val deltaOutcome = try {
                                com.alananasss.kittytune.data.LikesDeltaSync.sync(
                                    api = api,
                                    localTracks = LikeRepository.likedTracks.value,
                                    blacklist = LikeRepository.snapshotBlacklist(),
                                    previousSyncedUserId = LikeRepository.lastSyncedUserId(),
                                    currentUserId = user.id,
                                    onSlimTrack = slimmer::slim,
                                )
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w("LibraryVM", "Mobile delta likes sync failed, falling back to api-v2", e)
                                null
                            }

                            if (deltaOutcome != null) {
                                Log.i(
                                    "LibraryVM",
                                    "Mobile delta likes sync (${if (deltaOutcome.usedPaginated) "v3" else "v2"}): " +
                                        "+${deltaOutcome.addedTracks.size} added, " +
                                        "~${deltaOutcome.updatedTimestamps.size} updated, " +
                                        "-${deltaOutcome.removedIds.size} removed, " +
                                        "${deltaOutcome.missingCount} unavailable in " +
                                        "${deltaOutcome.deltaCalls} delta + ${deltaOutcome.fetchCalls} fetch call(s) " +
                                        "(${deltaOutcome.elapsedMs}ms)",
                                )
                                LikeRepository.applyDeltaLikes(deltaOutcome, currentUserId = user.id)
                                return@runLibraryHydration
                            }

                            val allCollectedLikes = mutableListOf<Track>()
                            var nextUrl: String? = null

                            val firstPage = api.getUserTrackLikes(user.id, limit = 200)
                            allCollectedLikes.addAll(firstPage.collection.mapNotNull { item ->
                                val t: Track = item.track ?: return@mapNotNull null
                                val time = com.alananasss.kittytune.data.LikesDeltaSync
                                    .parseTimestamp(item.createdAt)
                                    .takeIf { it > 0L }
                                slimmer.slim(t.copy(likedAt = time))
                            })

                            nextUrl = firstPage.next_href
                            val pages = LibraryPageGuard()
                            while (nextUrl != null) {
                                val url = nextUrl ?: break
                                pages.visit(url)
                                val page = api.getTrackLikesNextPage(url)
                                allCollectedLikes.addAll(page.collection.mapNotNull { item ->
                                    val t: Track = item.track ?: return@mapNotNull null
                                    val time = com.alananasss.kittytune.data.LikesDeltaSync
                                        .parseTimestamp(item.createdAt)
                                        .takeIf { it > 0L }
                                    slimmer.slim(t.copy(likedAt = time))
                                })
                                nextUrl = page.next_href
                            }

                            LikeRepository.replaceAllLikes(allCollectedLikes, currentUserId = user.id)
                        },
                    )
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                e.printStackTrace()
                isLoading = false
            }
        }
    }
}

private const val ONLINE_CACHE_KEY = "cached_online_library"

private data class CachedOnlineItem(val playlist: Playlist, val timestamp: Long)
