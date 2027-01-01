package com.alananasss.kittytune.wear

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.BlockManager
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.LibraryHidden
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.ExternalPlaylists
import com.alananasss.kittytune.data.local.LocalPlaylist
import com.alananasss.kittytune.data.local.toTrack
import com.alananasss.kittytune.data.musicimport.PortableTrackEntry
import com.alananasss.kittytune.data.musicimport.PortableTrackResolver
import com.alananasss.kittytune.data.network.PlaylistSecretTokenStore
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository
import com.alananasss.kittytune.data.network.fetchMyLikedPlaylistsMobile
import com.alananasss.kittytune.data.network.fetchMyPlaylistsAndRepostsMobile
import com.alananasss.kittytune.data.network.playlistUrnForId
import com.alananasss.kittytune.data.sync.ConnectWire
import com.alananasss.kittytune.data.vk.VkRepository
import com.alananasss.kittytune.data.vk.VkTokenManager
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.library.LibraryItem
import com.alananasss.kittytune.ui.library.LibraryQuery
import com.alananasss.kittytune.ui.library.LibrarySortOption
import com.alananasss.kittytune.ui.library.buildLibraryItems
import com.alananasss.kittytune.ui.library.selectLibraryItems
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.wear.common.WearConstants
import com.alananasss.kittytune.wear.common.WearLibrary
import com.alananasss.kittytune.wear.common.WearPlaylist
import com.alananasss.kittytune.wear.common.WearTrack
import com.alananasss.kittytune.wear.common.WearTracksPage
import com.alananasss.kittytune.wear.common.WearTracksRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** The library as the watch asks for it, in the order and with the pins the phone's own screen shows. */
internal object WearLibrarySource {
    private const val TAG = "WearLibrarySource"
    private const val VK_SAVED_ID = -100L

    /** The account's lists change rarely; the watch opens its library often. */
    private const val ONLINE_FRESH_MS = 5 * 60_000L
    private const val ONLINE_TIMEOUT_MS = 12_000L

    /** Long enough for every page of a list to come from the same reading of it. */
    private const val TRACKS_FRESH_MS = 90_000L
    private const val MAX_CACHED_LISTS = 4
    private const val MAX_VK_PAGES = 20
    private const val ARTWORK_PX = 454

    private class Loaded<T>(val value: T, val at: Long = System.currentTimeMillis())

    private val onlineLock = Mutex()
    private var online: Loaded<List<LibraryItem.PlaylistItem>>? = null
    private val known = ConcurrentHashMap<Long, Playlist>()

    private val tracksLock = Mutex()
    private val tracks = LinkedHashMap<Long, Loaded<List<Track>>>()

    /** Covers kept as files here, by the address the watch was given for them. */
    private val covers = ConcurrentHashMap<String, String>()

    // =============================================================================================================
    // Playlists
    // =============================================================================================================

    suspend fun library(context: Context): WearLibrary = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val database = AppDatabase.getDatabase(app)
        val dao = database.downloadDao()
        val likedCount = LikeRepository.awaitTracks(app).size
        val items = coroutineScope {
            val account = async { onlinePlaylists(app) }
            val vk = async { vkPlaylists(app) }
            val deleted = DownloadManager.deletedPlaylistIds.value
            val likedIds = LikeRepository.likedPlaylists.value
            val local = dao.getAllPlaylistsList().filter { it.belongsInLibrary(deleted, likedIds) }.map { it.toItem(app) }
            // The watch has no folders: what is inside them is listed with the rest rather than left out.
            val metas = database.folderDao().getAllItemMetas().first()
                .associate { it.itemKey to it.copy(folderId = null, isPinned = it.isPinned && it.folderId == null) }
            LibraryHidden.ensureLoaded()
            val hidden = LibraryHidden.entries.value.orEmpty().mapTo(HashSet()) { it.key }
            val all = buildLibraryItems(account.await(), local, emptyList(), emptyList(), metas, deleted)
            val prefs = app.getSharedPreferences("library_prefs", Context.MODE_PRIVATE)
            val sort = runCatching { LibrarySortOption.valueOf(prefs.getString("library_sort_option", null).orEmpty()) }
                .getOrDefault(LibrarySortOption.RECENTS)
            val order = prefs.getString("library_manual_order", null)?.split('\n').orEmpty()
            selectLibraryItems(all, metas, likedIds, order, LibraryQuery(sortOption = sort)).filter { it.key !in hidden } +
                vk.await()
        }.filterIsInstance<LibraryItem.PlaylistItem>()

        val shelves = buildList {
            add(WearPlaylist(WearPlaylist.LIKES_ID, app.getString(R.string.lib_liked_tracks), trackCount = likedCount))
            val downloads = dao.getAllTracksList().size
            if (downloads > 0) {
                add(WearPlaylist(WearPlaylist.DOWNLOADS_ID, app.getString(R.string.lib_downloads), trackCount = downloads))
            }
        }
        WearLibrary(shelves + items.distinctBy { it.playlist.id }.map { item ->
            val playlist = item.playlist
            known[playlist.id] = playlist
            WearPlaylist(
                id = playlist.id,
                title = playlist.title.orEmpty(),
                subtitle = playlist.user?.username.orEmpty(),
                artworkUrl = watchArtwork(playlist.fullResArtwork, "playlist", playlist.id),
                trackCount = playlist.trackCount ?: 0,
                isAlbum = playlist.isRealAlbum,
            )
        })
    }

    private fun LocalPlaylist.belongsInLibrary(deleted: Set<Long>, liked: Set<Long>): Boolean = id !in deleted &&
        (id < 0 || isUserCreated || !localCoverPath.isNullOrEmpty() || isDownloaded || id in liked ||
            ExternalPlaylists.isExternalPermalink(permalinkUrl))

    private fun LocalPlaylist.toItem(context: Context): LibraryItem.PlaylistItem {
        val cover = localCoverPath?.takeIf { it.isNotEmpty() }
            ?: File(context.filesDir, "playlist_cover_$id.jpg").takeIf { it.exists() }?.absolutePath
        val playlist = Playlist(
            id = id, title = title, artworkUrl = cover ?: artworkUrl, calculatedArtworkUrl = null, trackCount = trackCount,
            user = User(0, artist, null), tracks = null, isAlbum = isAlbum, permalinkUrl = permalinkUrl,
        )
        return LibraryItem.PlaylistItem(playlist, addedAt, isOwn = isUserCreated)
    }

    /** What the account holds on SoundCloud. An unreachable server gives the last list, or what the phone keeps. */
    private suspend fun onlinePlaylists(context: Context): List<LibraryItem.PlaylistItem> = onlineLock.withLock {
        online?.takeIf { System.currentTimeMillis() - it.at < ONLINE_FRESH_MS }?.let { return@withLock it.value }
        if (TokenManager(context).getAccessToken().isNullOrEmpty()) return@withLock emptyList()
        val fetched = withTimeoutOrNull(ONLINE_TIMEOUT_MS) {
            attempt("the account's playlists") {
                val api = RetrofitClient.create(context)
                coroutineScope {
                    val liked = async { api.fetchMyLikedPlaylistsMobile() }
                    val posts = async { api.fetchMyPlaylistsAndRepostsMobile() }
                    (liked.await().filter { !it.isSystemPlaylist } + posts.await().created + posts.await().reposted)
                        .filter { it.playlist.id != 0L }
                        .distinctBy { it.playlist.id }
                        .map { LibraryItem.PlaylistItem(it.playlist, it.timestampMs) }
                }
            }
        }
        if (fetched != null) online = Loaded(fetched)
        fetched ?: online?.value.orEmpty()
    }

    private suspend fun vkPlaylists(context: Context): List<LibraryItem.PlaylistItem> {
        if (!VkTokenManager(context).isLoggedIn()) return emptyList()
        return withTimeoutOrNull(ONLINE_TIMEOUT_MS) {
            attempt("the VK playlists") {
                val saved = Playlist(
                    id = VK_SAVED_ID, title = context.getString(R.string.lib_vk_saved_tracks), artworkUrl = null,
                    calculatedArtworkUrl = null, trackCount = null, user = null, permalinkUrl = "vk_likes",
                )
                val playlists = VkRepository.getInstance(context).getPlaylists().map {
                    Playlist(
                        id = it.id, title = it.title, artworkUrl = it.coverUrl, calculatedArtworkUrl = null,
                        trackCount = it.count, user = null,
                        permalinkUrl = "vk_playlist:${it.ownerId}_${it.id}_${it.accessHash ?: ""}",
                    )
                }
                (listOf(saved) + playlists).map { LibraryItem.PlaylistItem(it, 0L, isOwn = true) }
            }
        }.orEmpty()
    }

    // =============================================================================================================
    // Songs
    // =============================================================================================================

    suspend fun page(context: Context, request: WearTracksRequest): WearTracksPage {
        val all = tracks(context, request.playlistId, reload = request.offset == 0)
        val ordered = request.shuffleSeed?.let { all.shuffled(Random(it)) } ?: all
        val from = request.offset.coerceIn(0, ordered.size)
        val to = (from + request.limit.coerceIn(1, WearTracksRequest.PAGE_SIZE)).coerceAtMost(ordered.size)
        return WearTracksPage(ordered.subList(from, to).map(::toWear), from, ordered.size)
    }

    /** Every song of a playlist. [reload] reads it again once the last reading has aged. */
    suspend fun tracks(context: Context, playlistId: Long, reload: Boolean = true): List<Track> = tracksLock.withLock {
        val cached = tracks[playlistId]
        if (cached != null && (!reload || System.currentTimeMillis() - cached.at < TRACKS_FRESH_MS)) return@withLock cached.value
        val loaded = withContext(Dispatchers.IO) { BlockManager.filterBlocked(load(context.applicationContext, playlistId)) }
        if (loaded.isNotEmpty()) {
            tracks.remove(playlistId)
            tracks[playlistId] = Loaded(loaded)
            while (tracks.size > MAX_CACHED_LISTS) tracks.remove(tracks.keys.first())
        }
        loaded
    }

    private suspend fun load(context: Context, playlistId: Long): List<Track> {
        val dao = AppDatabase.getDatabase(context).downloadDao()
        when (playlistId) {
            WearPlaylist.LIKES_ID -> return LikeRepository.awaitTracks(context)
            WearPlaylist.DOWNLOADS_ID -> return dao.getAllTracksList().map { it.toTrack() }
            VK_SAVED_ID -> return vkSavedTracks(VkRepository.getInstance(context))
        }
        suspend fun saved() = dao.getTracksForPlaylistSync(playlistId).map { it.toTrack() }
        val playlist = known[playlistId]
        val permalink = playlist?.permalinkUrl ?: dao.getPlaylist(playlistId)?.permalinkUrl
        return when {
            permalink?.startsWith("vk_playlist:") == true -> {
                val parts = permalink.removePrefix("vk_playlist:").split("_", limit = 3)
                VkRepository.getInstance(context).getPlaylistAudios(parts[0].toLong(), parts[1].toLong(), parts.getOrElse(2) { "" })
            }
            playlistId < 0 -> saved()
            ExternalPlaylists.isExternalPermalink(permalink) -> saved().ifEmpty {
                PortableTrackResolver(context).resolve(PortableTrackEntry(title = "", url = permalink)).tracks
            }
            // SoundCloud has the playlist as it is now; the copy here answers when it cannot.
            else -> attempt("playlist $playlistId") {
                playlist?.let(PlaylistSecretTokenStore::rememberFromPlaylist)
                val fetched = SoundCloudPlaylistRepository.fetcher.fetchPlaylistResult(
                    RetrofitClient.create(context), playlist?.urn ?: playlistUrnForId(playlistId), playlist?.secretToken,
                ).playlist
                DownloadManager.hydrateTracksIfNeeded(DownloadManager.joinPlaylistParts(fetched).tracks.orEmpty())
            }?.takeIf { it.isNotEmpty() } ?: saved()
        }
    }

    private suspend fun vkSavedTracks(repository: VkRepository): List<Track> {
        val all = mutableListOf<Track>()
        var offset = 0
        repeat(MAX_VK_PAGES) {
            val page = repository.getUserAudios(offset)
            all += page.tracks
            if (!page.hasMore || page.nextOffset <= offset) return all
            offset = page.nextOffset
        }
        return all
    }

    /** Where the songs of [playlistId] come from, for the player's title and the listening history. */
    fun playbackContext(context: Context, playlistId: Long): PlaybackContext {
        if (playlistId == WearPlaylist.LIKES_ID) {
            return PlaybackContext(context.getString(R.string.lib_liked_tracks), "likes")
        }
        if (playlistId == WearPlaylist.DOWNLOADS_ID) {
            return PlaybackContext(context.getString(R.string.lib_downloads), "downloads")
        }
        val playlist = known[playlistId]
        val external = playlist?.permalinkUrl?.takeIf { ExternalPlaylists.isExternalRoute(it) }
        return PlaybackContext(
            displayText = context.getString(R.string.context_playlist, playlist?.title ?: "Playlist"),
            navigationId = external ?: if (playlistId < 0) "local_playlist:$playlistId" else "playlist_detail:$playlistId",
            imageUrl = playlist?.fullResArtwork,
            artistName = playlist?.user?.username,
            isVerified = playlist?.user?.verified == true,
        )
    }

    fun toWear(track: Track) = WearTrack(
        id = track.id,
        title = track.title.orEmpty(),
        artist = track.displayArtist.ifBlank { track.user?.username.orEmpty() },
        artworkUrl = watchArtwork(track.fullResArtwork, "track", track.id),
        durationMs = track.actualDurationMs,
        isLiked = LikeRepository.isReady && LikeRepository.isTrackLiked(track.id),
        ref = ConnectWire.trackReference(track),
    )

    // =============================================================================================================
    // Covers
    // =============================================================================================================

    /** A web cover is the watch's to load; one kept as a file here is asked for by its address. */
    fun watchArtwork(url: String?, kind: String, id: Long): String? = when {
        url.isNullOrBlank() || "picsum.photos" in url || "default_avatar" in url -> null
        url.startsWith("http") -> url
        else -> "${WearConstants.ARTWORK_SCHEME}://$kind/$id".also { covers[it] = url }
    }

    /** The cover the watch was given [address] for. Any other address is refused: it could name any file. */
    suspend fun artwork(context: Context, address: String): ByteArray = withContext(Dispatchers.IO) {
        val path = requireNotNull(covers[address] ?: savedCover(context, address)) { "Unknown cover" }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openCover(context, path).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= ARTWORK_PX) sample *= 2
        val bitmap = openCover(context, path).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
        requireNotNull(bitmap) { "Unreadable cover" }
        val scale = ARTWORK_PX.toFloat() / minOf(bitmap.width, bitmap.height)
        val sized = if (scale >= 1f) bitmap
        else Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
        ByteArrayOutputStream().also { sized.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
    }

    /** The app may have been restarted since the watch learned the address. */
    private suspend fun savedCover(context: Context, address: String): String? {
        val (kind, id) = address.removePrefix("${WearConstants.ARTWORK_SCHEME}://").split('/', limit = 2)
            .takeIf { it.size == 2 } ?: return null
        val dao = AppDatabase.getDatabase(context).downloadDao()
        val number = id.toLongOrNull() ?: return null
        return when (kind) {
            "playlist" -> dao.getPlaylist(number)?.localCoverPath?.takeIf { it.isNotEmpty() }
                ?: File(context.filesDir, "playlist_cover_$number.jpg").takeIf { it.exists() }?.absolutePath
            "track" -> dao.getTrack(number)?.localArtworkPath?.takeIf { it.isNotEmpty() }
            else -> null
        }
    }

    private fun openCover(context: Context, path: String) = requireNotNull(
        if (path.startsWith("/")) File(path).inputStream()
        else context.contentResolver.openInputStream(android.net.Uri.parse(path))
    ) { "Unreadable cover" }

    private suspend fun <T> attempt(what: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Could not read $what", e)
        null
    }
}
