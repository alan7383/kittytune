package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.data.local.LibraryFolder
import com.alananasss.kittytune.data.local.LibraryItemMeta

// Frozen from upstream 45bda323 for parity tests and baseline measurements.
internal fun legacySelectLibraryItems(
    allItems: List<LibraryItem>, metas: Map<String, LibraryItemMeta>,
    likedPlaylistIds: Set<Long>, manualOrder: List<String>, query: LibraryQuery,
    checkpoint: () -> Unit = {},
): List<LibraryItem> {
            val items = allItems.filter { item ->
                when (item) {
                    is LibraryItem.FolderItem -> {
                        val matchesFolder =
                            if (query.searchQuery.isNotBlank()) true else item.folder.parentFolderId == query.currentFolderId
                        val matchesSearch = if (query.searchQuery.isBlank()) true else {
                            item.folder.name.contains(query.searchQuery, ignoreCase = true)
                        }
                        val matchesType = query.selectedFilter == null || query.selectedFilter == LibraryFilter.PLAYLISTS
                        matchesFolder && matchesSearch && matchesType
                    }

                    is LibraryItem.PlaylistItem -> {
                        val meta = metas[item.key]
                        val matchesFolder = if (query.searchQuery.isNotBlank()) true else meta?.folderId == query.currentFolderId
                        val matchesSearch = if (query.searchQuery.isBlank()) true else {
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
                            null -> !isStation
                        }
                        val matchesOwnership = if (matchesType && !isStation) {
                            when (query.ownershipFilter) {
                                OwnershipFilter.ALL -> true
                                // Changed on purpose: an unknown author (0) used to count as the user, so liked playlists did too.
                                OwnershipFilter.CREATED -> item.isOwn || item.playlist.user?.id == query.userId || item.playlist.id < 0L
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
                        matchesFolder && matchesSearch && matchesType && matchesOwnership
                    }

                    is LibraryItem.ArtistItem -> {
                        val matchesFolder = if (query.searchQuery.isNotBlank()) true else query.currentFolderId == null
                        val matchesSearch = if (query.searchQuery.isBlank()) true else {
                            item.artist.username.contains(query.searchQuery, ignoreCase = true)
                        }
                        val matchesType =
                            query.selectedFilter == LibraryFilter.ARTISTS || (query.selectedFilter == null && query.searchQuery.isNotBlank())
                        matchesFolder && matchesSearch && matchesType
                    }
                }
            }
            val sorted = when (query.sortOption) {
                LibrarySortOption.RECENTS -> {
                    if (query.isSortDescending) items.sortedByDescending { it.timestamp } else items.sortedBy { it.timestamp }
                }

                LibrarySortOption.DATE_ADDED -> {
                    if (query.isSortDescending) items.sortedByDescending { it.timestamp } else items.sortedBy { it.timestamp }
                }

                // Newer than the code kept here.
                LibrarySortOption.UPDATED -> error("not in the old code")

                LibrarySortOption.ALPHABETICAL -> {
                    items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { item ->
                        when (item) {
                            is LibraryItem.FolderItem -> item.folder.name
                            is LibraryItem.PlaylistItem -> item.playlist.title.orEmpty()
                            is LibraryItem.ArtistItem -> item.artist.username
                        }
                    })
                }

                LibrarySortOption.CREATOR -> {
                    items.sortedWith(compareBy<LibraryItem, String>(String.CASE_INSENSITIVE_ORDER) { item ->
                        when (item) {
                            is LibraryItem.FolderItem -> query.username.orEmpty()
                            is LibraryItem.PlaylistItem -> item.playlist.user?.username.orEmpty()
                            is LibraryItem.ArtistItem -> item.artist.username
                        }
                    }.thenBy(String.CASE_INSENSITIVE_ORDER) { (it as? LibraryItem.PlaylistItem)?.playlist?.title.orEmpty() }) // since: by title within an artist
                }

                LibrarySortOption.MANUAL -> {
                    val positions = manualOrder.withIndex().associate { it.value to it.index }
                    items.sortedWith(
                        compareBy<LibraryItem> { item ->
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
internal fun legacyBuildLibraryItems(
    onlineItems: List<LibraryItem>, localItems: List<LibraryItem>, artists: List<LibraryItem>,
    folders: List<LibraryFolder>, metas: Map<String, LibraryItemMeta>, deletedIds: Set<Long>,
    checkpoint: () -> Unit = {},
): List<LibraryItem> {
        val localIds = localItems
            .filterIsInstance<LibraryItem.PlaylistItem>()
            .map { it.playlist.id }
            .toSet()

        val updatedOnlineItems = onlineItems.map { item ->
            if (item is LibraryItem.PlaylistItem) {
                val meta = metas[item.key]
                val isPinned = if (meta?.folderId == null) (meta?.isPinned == true) else false
                item.copy(isPinned = isPinned)
            } else item
        }

        val updatedLocalItems = localItems.map { item ->
            if (item is LibraryItem.PlaylistItem) {
                val meta = metas[item.key]
                val isPinned = if (meta?.folderId == null) (meta?.isPinned == true) else false
                item.copy(isPinned = isPinned)
            } else item
        }

        val filteredOnlineItems = updatedOnlineItems.filter { item ->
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
