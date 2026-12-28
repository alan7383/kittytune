package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.data.local.LibraryFolder
import com.alananasss.kittytune.data.local.LibraryItemMeta

internal data class LibraryQuery(
    val currentFolderId: Long? = null,
    val searchQuery: String = "",
    val selectedFilter: LibraryFilter? = null,
    val ownershipFilter: OwnershipFilter = OwnershipFilter.ALL,
    val stationFilter: StationFilter = StationFilter.ALL,
    val sortOption: LibrarySortOption = LibrarySortOption.RECENTS,
    val isSortDescending: Boolean = true,
    val userId: Long? = null,
    val username: String? = null,
    val downloadedOnly: Boolean = false,
) {
    /** Artists and uploads are not downloaded as such: the filter leaves them alone. */
    val onlyDownloads: Boolean
        get() = downloadedOnly && selectedFilter != LibraryFilter.ARTISTS && selectedFilter != LibraryFilter.UPLOADS
}

/**
 * The number a mix or station of SoundCloud's has in the library. A station keeps its own, the one its page likes and
 * downloads it under; the others have no number of their own.
 */
internal fun systemPlaylistLibraryId(urn: String): Long {
    val own = if ("-stations:" in urn) urn.substringAfterLast(':').toLongOrNull() ?: 0L else 0L
    return if (own != 0L) own else kotlin.math.abs(urn.hashCode().toLong())
}

internal fun selectLibraryItems(
    allItems: List<LibraryItem>, metas: Map<String, LibraryItemMeta>,
    likedPlaylistIds: Set<Long>, manualOrder: List<String>, query: LibraryQuery,
    checkpoint: () -> Unit = {},
): List<LibraryItem> {
    val searching = query.searchQuery.isNotBlank()
    val items = allItems.filter { item ->
        checkpoint()
        when (item) {
            is LibraryItem.FolderItem -> {
                val matchesFolder =
                    if (searching) true else item.folder.parentFolderId == query.currentFolderId
                val matchesSearch = if (!searching) true else {
                    item.folder.name.contains(query.searchQuery, ignoreCase = true)
                }
                val matchesType = query.selectedFilter == null || query.selectedFilter == LibraryFilter.PLAYLISTS
                matchesFolder && matchesSearch && matchesType && !query.onlyDownloads
            }

            is LibraryItem.PlaylistItem -> {
                val meta = metas[item.key]
                // What is downloaded inside folders is listed too: the folders themselves are not.
                val everywhere = searching || (query.onlyDownloads && query.currentFolderId == null)
                val matchesFolder = everywhere || meta?.folderId == query.currentFolderId
                val matchesSearch = if (!searching) true else {
                    item.playlist.title?.contains(query.searchQuery, ignoreCase = true) == true ||
                            item.playlist.user?.username?.contains(query.searchQuery, ignoreCase = true) == true
                }
                val isAlbum = item.playlist.isRealAlbum
                val isStation = item.playlist.permalinkUrl?.let {
                    it.contains("artist-stations") || it.contains("track-stations")
                } == true || item.playlist.urn?.let {
                    it.contains("artist-stations") || it.contains("track-stations")
                } == true
                val matchesType = when (query.selectedFilter) {
                    LibraryFilter.PLAYLISTS -> !isAlbum && !isStation
                    LibraryFilter.ALBUMS -> isAlbum && !isStation
                    LibraryFilter.STATIONS -> isStation
                    LibraryFilter.ARTISTS, LibraryFilter.UPLOADS -> false
                    null -> !isStation || query.onlyDownloads
                }
                val matchesOwnership = if (matchesType && !isStation) {
                    when (query.ownershipFilter) {
                        OwnershipFilter.ALL -> true
                        OwnershipFilter.CREATED -> item.isOwn || item.playlist.id < 0L ||
                            (query.userId != null && query.userId != 0L && item.playlist.user?.id == query.userId)
                        OwnershipFilter.LIKED -> item.playlist.id in likedPlaylistIds
                    }
                } else if (matchesType && isStation) {
                    val isArtistStation =
                        item.playlist.permalinkUrl?.contains("artist-stations") == true || item.playlist.urn?.contains(
                            "artist-stations"
                        ) == true
                    val isTrackStation =
                        item.playlist.permalinkUrl?.contains("track-stations") == true || item.playlist.urn?.contains(
                            "track-stations"
                        ) == true
                    when (query.stationFilter) {
                        StationFilter.ALL -> true
                        StationFilter.TRACKS -> isTrackStation || !isArtistStation
                        StationFilter.ARTISTS -> isArtistStation
                    }
                } else true
                matchesFolder && matchesSearch && matchesType && matchesOwnership && (!query.onlyDownloads || item.isDownloaded)
            }

            is LibraryItem.ArtistItem -> {
                val matchesFolder = if (searching) true else query.currentFolderId == null
                val matchesSearch = if (!searching) true else {
                    item.artist.username.contains(query.searchQuery, ignoreCase = true)
                }
                val matchesType =
                    query.selectedFilter == LibraryFilter.ARTISTS || (query.selectedFilter == null && searching && !query.onlyDownloads)
                matchesFolder && matchesSearch && matchesType
            }
        }
    }
    val sorted = when (query.sortOption) {
        LibrarySortOption.RECENTS -> {
            if (query.isSortDescending) items.sortedByDescending { checkpoint(); it.timestamp } else items.sortedBy { checkpoint(); it.timestamp }
        }

        LibrarySortOption.DATE_ADDED -> {
            if (query.isSortDescending) items.sortedByDescending { checkpoint(); it.timestamp } else items.sortedBy { checkpoint(); it.timestamp }
        }

        LibrarySortOption.UPDATED -> items.sortedByDescending { item ->
            checkpoint()
            (item as? LibraryItem.PlaylistItem)?.updatedAt?.takeIf { it > 0L } ?: item.timestamp
        }

        LibrarySortOption.ALPHABETICAL -> {
            items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { item ->
                checkpoint()
                when (item) {
                    is LibraryItem.FolderItem -> item.folder.name
                    is LibraryItem.PlaylistItem -> item.playlist.title.orEmpty()
                    is LibraryItem.ArtistItem -> item.artist.username
                }
            })
        }

        LibrarySortOption.CREATOR -> {
            items.sortedWith(compareBy<LibraryItem, String>(String.CASE_INSENSITIVE_ORDER) { item ->
                checkpoint()
                when (item) {
                    is LibraryItem.FolderItem -> query.username.orEmpty()
                    is LibraryItem.PlaylistItem -> item.playlist.user?.username.orEmpty()
                    is LibraryItem.ArtistItem -> item.artist.username
                }
            }.thenBy(String.CASE_INSENSITIVE_ORDER) { (it as? LibraryItem.PlaylistItem)?.playlist?.title.orEmpty() })
        }

        LibrarySortOption.MANUAL -> {
            val positions = manualOrder.withIndex().associate { it.value to it.index }
            items.sortedWith(
                compareBy<LibraryItem> { item ->
                    checkpoint()
                    // Unpositioned (newly added/liked) items come first (rank 0), before manually ordered items (rank 1)
                    if (positions.containsKey(item.key)) 1 else 0
                }.thenByDescending { item ->
                    // For unpositioned items at the top, sort by timestamp descending (newest first)
                    if (!positions.containsKey(item.key)) item.timestamp else 0L
                }.thenBy { item ->
                    // For manually ordered items, sort by their saved position
                    positions[item.key] ?: 0
                }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.key }
            )
        }
    }

    return if (query.currentFolderId == null) {
        val pinned = sorted.filter { it.isPinned }
        val unpinned = sorted.filter { !it.isPinned }
        pinned + unpinned
    } else {
        sorted
    }
}

/** The account's list, plus the likes made here that it does not have yet. */
internal fun withRecentLikes(online: List<LibraryItem>, recent: List<LibraryItem.PlaylistItem>): List<LibraryItem> {
    if (recent.isEmpty()) return online
    val listed = online.filterIsInstance<LibraryItem.PlaylistItem>()
    val ids = listed.mapTo(HashSet()) { it.playlist.id }
    val urns = listed.mapNotNullTo(HashSet()) { it.playlist.urn }
    return online + recent.filter { it.playlist.id !in ids && it.playlist.urn !in urns }
}

/** One of the user's own playlists as SoundCloud dates it: the copy only knows when it was first seen here. */
internal fun LibraryItem.PlaylistItem.datedLike(online: LibraryItem.PlaylistItem?): LibraryItem.PlaylistItem =
    if (online == null) this
    else copy(timestamp = online.timestamp.takeIf { it > 0L } ?: timestamp, updatedAt = online.updatedAt.takeIf { it > 0L } ?: updatedAt)

internal fun buildLibraryItems(
    onlineItems: List<LibraryItem>, localItems: List<LibraryItem>, artists: List<LibraryItem>,
    folders: List<LibraryFolder>, metas: Map<String, LibraryItemMeta>, deletedIds: Set<Long>,
    checkpoint: () -> Unit = {},
): List<LibraryItem> {
    val localIds = localItems
        .filterIsInstance<LibraryItem.PlaylistItem>()
        .map { it.playlist.id }
        .toSet()

    val downloadedIds = localItems.filterIsInstance<LibraryItem.PlaylistItem>().filter { it.isDownloaded }.mapTo(HashSet()) { it.playlist.id }

    val updatedOnlineItems = onlineItems.map { item ->
        checkpoint()
        if (item is LibraryItem.PlaylistItem) {
            val meta = metas[item.key]
            val isPinned = if (meta?.folderId == null) (meta?.isPinned == true) else false
            item.copy(isPinned = isPinned, isDownloaded = item.playlist.id in downloadedIds)
        } else item
    }

    val onlineById = onlineItems.filterIsInstance<LibraryItem.PlaylistItem>().associateBy { it.playlist.id }
    val updatedLocalItems = localItems.map { item ->
        checkpoint()
        if (item is LibraryItem.PlaylistItem) {
            val meta = metas[item.key]
            val isPinned = if (meta?.folderId == null) (meta?.isPinned == true) else false
            val online = onlineById[item.playlist.id]
            // Someone else's playlist is what SoundCloud says it is; the copy only lends its cover.
            if (online != null && !item.isOwn) item.copy(
                playlist = online.playlist.copy(
                    artworkUrl = item.playlist.artworkUrl?.ifEmpty { null } ?: online.playlist.artworkUrl
                ),
                isPinned = isPinned
            ).datedLike(online) else item.copy(isPinned = isPinned).datedLike(online)
        } else item
    }

    val filteredOnlineItems = updatedOnlineItems.filter { item ->
        checkpoint()
        if (item is LibraryItem.PlaylistItem) {
            val isSystem = item.playlist.urn?.startsWith("soundcloud:system-playlists:") == true ||
                    item.playlist.permalinkUrl?.contains("discover/sets/") == true ||
                    item.playlist.permalinkUrl?.contains("your-playback") == true
            if (isSystem) !deletedIds.contains(item.playlist.id)
            else !localIds.contains(item.playlist.id) && !deletedIds.contains(item.playlist.id)
        } else true
    }

    val onlineSystemIds = updatedOnlineItems
        .filterIsInstance<LibraryItem.PlaylistItem>()
        .filter {
            it.playlist.urn?.startsWith("soundcloud:system-playlists:") == true ||
                    it.playlist.permalinkUrl?.contains("discover/sets/") == true ||
                    it.playlist.permalinkUrl?.contains("your-playback") == true
        }
        .map { it.playlist.id }
        .toSet()

    val filteredLocalItems = updatedLocalItems.filter { item ->
        checkpoint()
        if (item is LibraryItem.PlaylistItem) {
            val isSystem = item.playlist.urn?.startsWith("soundcloud:system-playlists:") == true ||
                    item.playlist.permalinkUrl?.contains("discover/sets/") == true ||
                    item.playlist.permalinkUrl?.contains("your-playback") == true
            if (isSystem && onlineSystemIds.contains(item.playlist.id)) false else true
        } else true
    }

    val playlistCounts = countLibraryChildren(
        (filteredOnlineItems.asSequence() + filteredLocalItems.asSequence())
            .filterIsInstance<LibraryItem.PlaylistItem>()
            .map { metas[it.key]?.folderId }
    )
    val folderCounts = countLibraryChildren(folders.asSequence().map { it.parentFolderId })
    val folderItems = folders.map { folder ->
        checkpoint()
        val childPlaylistsCount = playlistCounts[folder.id] ?: 0
        val childFoldersCount = folderCounts[folder.id] ?: 0
        val isPinned = if (folder.parentFolderId == null) folder.isPinned else false
        LibraryItem.FolderItem(
            folder = folder,
            playlistCount = childPlaylistsCount,
            folderCount = childFoldersCount,
            timestamp = folder.createdAt,
            key = "folder_${folder.id}",
            isPinned = isPinned
        )
    }

    val next = ArrayList<LibraryItem>(folderItems.size + filteredOnlineItems.size + filteredLocalItems.size + artists.size)
    next.addAll(folderItems)
    next.addAll(filteredOnlineItems)
    next.addAll(filteredLocalItems)
    next.addAll(artists)
    return next
}
