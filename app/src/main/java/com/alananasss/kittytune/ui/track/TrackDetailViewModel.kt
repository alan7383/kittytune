package com.alananasss.kittytune.ui.track

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.fetchTrackByIdMobile
import com.alananasss.kittytune.domain.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * The page of a track: full metadata, who liked and reposted it, which playlists it is in,
 * and similar tracks.
 *
 * Keeps independent pagination cursors for Recent (`playlistsNextUrl`) and Popular
 * (`playlistsPopularNextUrl`) so switching sort modes never breaks scrolling, updates popular
 * playlists progressively page-by-page, and exposes live progress timestamps for the 5-second
 * slow-sorting explanation banner.
 */
class TrackDetailViewModel(application: Application) : AndroidViewModel(application) {
    private val api = RetrofitClient.create(application)

    var track by mutableStateOf<Track?>(null)
    var trackAlbum by mutableStateOf<Playlist?>(null)
    var isLoading by mutableStateOf(true)

    val likers = mutableStateListOf<User>()
    val reposters = mutableStateListOf<User>()
    val inPlaylists = mutableStateListOf<Playlist>()
    val relatedTracks = mutableStateListOf<Track>()

    private val likersArrived = mutableListOf<User>()
    private val repostersArrived = mutableListOf<User>()
    private val playlistsArrived = mutableListOf<Playlist>()
    private val playlistsPopularArrived = mutableListOf<Playlist>()

    private var likersNextUrl: String? = null
    private var repostersNextUrl: String? = null
    private var playlistsNextUrl: String? = null
    private var playlistsPopularNextUrl: String? = null
    private var relatedNextUrl: String? = null

    var isLikersLoadingMore by mutableStateOf(false)
    var isRepostersLoadingMore by mutableStateOf(false)
    var isPlaylistsLoadingMore by mutableStateOf(false)
    var isRelatedLoadingMore by mutableStateOf(false)

    var isPlaylistsSortLoading by mutableStateOf(false)
    var isUsersSortLoading by mutableStateOf(false)
    var playlistsSortStartedAtMs by mutableStateOf<Long?>(null)
        private set
    var usersSortStartedAtMs by mutableStateOf<Long?>(null)
        private set
    var playlistsSortScannedCount by mutableStateOf(0)
        private set
    var usersSortScannedCount by mutableStateOf(0)
        private set

    var isUsersSortedByFollowers by mutableStateOf(true)
        private set
    var isPlaylistsSortedByLikes by mutableStateOf(false)
        private set

    private var loadedTrackId: Long = 0L
    private var prefetchJob: Job? = null
    private var playlistsFetchJob: Job? = null

    fun loadTrackDetails(trackId: Long) {
        if (trackId == 0L) {
            isLoading = false
            return
        }
        if (this.track?.id == trackId) {
            isLoading = false
            return
        }
        prefetchJob?.cancel()
        playlistsFetchJob?.cancel()
        isUsersSortLoading = false
        usersSortStartedAtMs = null
        isPlaylistsSortLoading = false
        playlistsSortStartedAtMs = null
        loadedTrackId = trackId
        TrackDetailsCache.get(trackId)?.let { restore(it); return }

        viewModelScope.launch {
            isLoading = true
            trackAlbum = null
            likers.clear(); likersArrived.clear(); likersNextUrl = null
            reposters.clear(); repostersArrived.clear(); repostersNextUrl = null
            inPlaylists.clear(); playlistsArrived.clear(); playlistsPopularArrived.clear()
            playlistsNextUrl = null; playlistsPopularNextUrl = null
            relatedTracks.clear(); relatedNextUrl = null
            usersSortScannedCount = 0
            playlistsSortScannedCount = 0

            try {
                coroutineScope {
                    val trackDef = async { api.fetchTrackByIdMobile(trackId) }
                    val likersResponseDef = async { try { api.getTrackLikers(trackId, limit = USERS_PAGE) } catch (_: Exception) { null } }
                    val repostersResponseDef = async { try { api.getTrackReposters(trackId, limit = USERS_PAGE) } catch (_: Exception) { null } }
                    val playlistsResponseDef = async { try { api.getTrackInPlaylists(trackId, limit = PLAYLISTS_PAGE) } catch (_: Exception) { null } }
                    val albumsResponseDef = async { try { api.getTrackAlbums(trackId, limit = 5) } catch (_: Exception) { null } }
                    val relatedResponseDef = async { try { api.getRelatedTracks(trackId) } catch (_: Exception) { null } }

                    track = trackDef.await()
                    trackAlbum = albumsResponseDef.await()?.collection?.firstOrNull { it.isRealAlbum }

                    likersResponseDef.await()?.let {
                        likersArrived.addAll(it.collection)
                        likersNextUrl = upgradeLimitTo200(it.next_href)
                    }
                    repostersResponseDef.await()?.let {
                        repostersArrived.addAll(it.collection)
                        repostersNextUrl = upgradeLimitTo200(it.next_href)
                    }
                    playlistsResponseDef.await()?.let {
                        playlistsArrived.addAll(it.collection)
                        playlistsNextUrl = it.next_href
                    }
                    relatedResponseDef.await()?.let {
                        relatedTracks.addAll(it.collection)
                        relatedNextUrl = it.next_href
                    }
                }
                showUsers()
                showPlaylists()
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isLoading = false
                save()
            }
            if (isUsersSortedByFollowers) {
                prefetchUsers()
            }
            if (isPlaylistsSortedByLikes && playlistsPopularArrived.isEmpty()) {
                fetchPopularPlaylists()
            }
        }
    }

    private fun showUsers() {
        val uniqueLikers = likersArrived.distinctBy { it.id }
        val uniqueReposters = repostersArrived.distinctBy { it.id }
        likers.clear(); likers.addAll(TrackDetailOrder.users(uniqueLikers, isUsersSortedByFollowers))
        reposters.clear(); reposters.addAll(TrackDetailOrder.users(uniqueReposters, isUsersSortedByFollowers))
    }

    private fun showPlaylists() {
        inPlaylists.clear()
        if (isPlaylistsSortedByLikes) {
            inPlaylists.addAll(playlistsPopularArrived.distinctBy { it.id })
        } else {
            inPlaylists.addAll(playlistsArrived.distinctBy { it.id })
        }
    }

    fun setUsersSortByFollowers(byFollowers: Boolean) {
        if (isUsersSortedByFollowers == byFollowers) return
        isUsersSortedByFollowers = byFollowers
        if (!byFollowers) {
            prefetchJob?.cancel()
            isUsersSortLoading = false
            usersSortStartedAtMs = null
        }
        showUsers()
        save()
        if (byFollowers && (likersNextUrl != null || repostersNextUrl != null)) {
            prefetchUsers()
        }
    }

    fun toggleUsersSort() = setUsersSortByFollowers(!isUsersSortedByFollowers)

    fun setPlaylistsSortByLikes(byLikes: Boolean) {
        if (isPlaylistsSortedByLikes == byLikes) return
        val currentTrack = track ?: return
        playlistsFetchJob?.cancel()

        isPlaylistsSortedByLikes = byLikes

        if (byLikes) {
            if (playlistsPopularArrived.isNotEmpty()) {
                isPlaylistsSortLoading = false
                playlistsSortStartedAtMs = null
                showPlaylists()
                save()
                return
            }
            fetchPopularPlaylists(currentTrack.id)
        } else {
            isPlaylistsSortLoading = false
            playlistsSortStartedAtMs = null
            isPlaylistsLoadingMore = false
            showPlaylists()
            save()
        }
    }

    fun toggleSortPlaylists() = setPlaylistsSortByLikes(!isPlaylistsSortedByLikes)

    private fun prefetchUsers() {
        if (likersNextUrl == null && repostersNextUrl == null) return
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch {
            val id = loadedTrackId
            isUsersSortLoading = true
            usersSortStartedAtMs = System.currentTimeMillis()
            usersSortScannedCount = likersArrived.size + repostersArrived.size
            try {
                var pagesFetched = 0
                while (pagesFetched < PREFETCH_PAGES) {
                    val nextLikers = likersNextUrl
                    val nextReposters = repostersNextUrl
                    if (nextLikers == null && nextReposters == null) break

                    if (nextLikers != null) {
                        try {
                            val page = api.getLikersNextPage(upgradeLimitTo200(nextLikers)!!)
                            likersArrived.addAll(page.collection)
                            likersNextUrl = upgradeLimitTo200(page.next_href)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            likersNextUrl = null
                        }
                    }
                    if (nextReposters != null) {
                        try {
                            val page = api.getRepostersNextPage(upgradeLimitTo200(nextReposters)!!)
                            repostersArrived.addAll(page.collection)
                            repostersNextUrl = upgradeLimitTo200(page.next_href)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            repostersNextUrl = null
                        }
                    }
                    pagesFetched++
                    usersSortScannedCount = likersArrived.size + repostersArrived.size
                    if (id == loadedTrackId) {
                        showUsers()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isUsersSortLoading = false
                usersSortStartedAtMs = null
                if (id == loadedTrackId) {
                    showUsers()
                    save()
                }
            }
        }
    }

    private fun fetchPopularPlaylists(trackIdOverride: Long? = null) {
        val targetTrackId = trackIdOverride ?: track?.id ?: return
        playlistsFetchJob?.cancel()
        playlistsFetchJob = viewModelScope.launch {
            val id = loadedTrackId
            isPlaylistsSortLoading = true
            playlistsSortStartedAtMs = System.currentTimeMillis()
            playlistsSortScannedCount = playlistsArrived.size
            if (playlistsArrived.isNotEmpty() && playlistsPopularArrived.isEmpty()) {
                playlistsPopularArrived.addAll(TrackDetailOrder.playlists(playlistsArrived.distinctBy { it.id }, true))
                showPlaylists()
            }

            val allFetched = LinkedHashMap<Long, Playlist>()
            playlistsArrived.forEach { allFetched[it.id] = it }
            var currentNextUrl: String? =
                "https://api-v2.soundcloud.com/tracks/$targetTrackId/playlists?limit=$USERS_PAGE&linked_partitioning=1"
            var pageCount = 0

            try {
                while (currentNextUrl != null && pageCount < POPULAR_INITIAL_PAGES) {
                    val res = api.getInPlaylistsNextPage(currentNextUrl)
                    if (id != loadedTrackId) return@launch
                    res.collection.forEach { pl -> allFetched[pl.id] = pl }
                    currentNextUrl = upgradeLimitTo200(res.next_href)
                    playlistsPopularNextUrl = currentNextUrl
                    pageCount++
                    playlistsSortScannedCount = allFetched.size

                    val sorted = TrackDetailOrder.playlists(allFetched.values.toList(), true)
                    playlistsPopularArrived.clear()
                    playlistsPopularArrived.addAll(sorted)
                    showPlaylists()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                if (playlistsPopularArrived.isEmpty() && allFetched.isNotEmpty()) {
                    playlistsPopularArrived.addAll(TrackDetailOrder.playlists(allFetched.values.toList(), true))
                    showPlaylists()
                }
            } finally {
                isPlaylistsSortLoading = false
                playlistsSortStartedAtMs = null
                isPlaylistsLoadingMore = false
                if (id == loadedTrackId) {
                    showPlaylists()
                    save()
                }
            }
        }
    }

    fun loadMoreLikers() {
        if (isLikersLoadingMore || isUsersSortLoading || likersNextUrl == null) return
        viewModelScope.launch {
            isLikersLoadingMore = true
            try {
                val url = upgradeLimitTo200(likersNextUrl!!)!!
                val res = api.getLikersNextPage(url)
                likersArrived.addAll(res.collection)
                likersNextUrl = upgradeLimitTo200(res.next_href)
                showUsers()
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isLikersLoadingMore = false
                save()
            }
        }
    }

    fun loadMoreReposters() {
        if (isRepostersLoadingMore || isUsersSortLoading || repostersNextUrl == null) return
        viewModelScope.launch {
            isRepostersLoadingMore = true
            try {
                val url = upgradeLimitTo200(repostersNextUrl!!)!!
                val res = api.getRepostersNextPage(url)
                repostersArrived.addAll(res.collection)
                repostersNextUrl = upgradeLimitTo200(res.next_href)
                showUsers()
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isRepostersLoadingMore = false
                save()
            }
        }
    }

    fun loadMorePlaylists() {
        if (isPlaylistsSortedByLikes) {
            if (isPlaylistsSortLoading || isPlaylistsLoadingMore || playlistsPopularNextUrl == null) return
            viewModelScope.launch {
                val id = loadedTrackId
                isPlaylistsLoadingMore = true
                try {
                    val merged = LinkedHashMap<Long, Playlist>()
                    playlistsPopularArrived.forEach { merged[it.id] = it }
                    var currentNext = playlistsPopularNextUrl
                    var pages = 0
                    while (currentNext != null && pages < POPULAR_MORE_PAGES) {
                        val res = api.getInPlaylistsNextPage(currentNext)
                        if (id != loadedTrackId) return@launch
                        res.collection.forEach { pl -> merged[pl.id] = pl }
                        currentNext = upgradeLimitTo200(res.next_href)
                        playlistsPopularNextUrl = currentNext
                        pages++
                    }
                    val sorted = TrackDetailOrder.playlists(merged.values.toList(), true)
                    playlistsPopularArrived.clear()
                    playlistsPopularArrived.addAll(sorted)
                    showPlaylists()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    isPlaylistsLoadingMore = false
                    if (id == loadedTrackId) save()
                }
            }
            return
        }

        if (isPlaylistsLoadingMore || playlistsNextUrl == null) return
        viewModelScope.launch {
            isPlaylistsLoadingMore = true
            try {
                val res = api.getInPlaylistsNextPage(playlistsNextUrl!!)
                playlistsArrived.addAll(res.collection)
                playlistsNextUrl = res.next_href
                showPlaylists()
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isPlaylistsLoadingMore = false
                save()
            }
        }
    }

    fun loadMoreRelated() {
        if (isRelatedLoadingMore || relatedNextUrl == null) return
        viewModelScope.launch {
            isRelatedLoadingMore = true
            try {
                val res = api.getRelatedTracksNextPage(relatedNextUrl!!)
                relatedTracks.addAll(res.collection)
                relatedNextUrl = res.next_href
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isRelatedLoadingMore = false
                save()
            }
        }
    }

    private fun save() {
        val current = track ?: return
        TrackDetailsCache.put(
            current.id,
            TrackDetailsCache.Snapshot(
                track = current,
                trackAlbum = trackAlbum,
                likers = likersArrived.toList(),
                reposters = repostersArrived.toList(),
                playlists = playlistsArrived.toList(),
                playlistsPopular = playlistsPopularArrived.toList(),
                related = relatedTracks.toList(),
                likersNext = likersNextUrl,
                repostersNext = repostersNextUrl,
                playlistsNext = playlistsNextUrl,
                playlistsPopularNext = playlistsPopularNextUrl,
                relatedNext = relatedNextUrl,
                usersByFollowers = isUsersSortedByFollowers,
                playlistsByLikes = isPlaylistsSortedByLikes,
                takenAtMs = System.currentTimeMillis(),
            )
        )
    }

    private fun restore(snapshot: TrackDetailsCache.Snapshot) {
        track = snapshot.track
        trackAlbum = snapshot.trackAlbum
        likersArrived.clear(); likersArrived.addAll(snapshot.likers)
        repostersArrived.clear(); repostersArrived.addAll(snapshot.reposters)
        playlistsArrived.clear(); playlistsArrived.addAll(snapshot.playlists)
        playlistsPopularArrived.clear(); playlistsPopularArrived.addAll(snapshot.playlistsPopular)
        relatedTracks.clear(); relatedTracks.addAll(snapshot.related)
        likersNextUrl = snapshot.likersNext
        repostersNextUrl = snapshot.repostersNext
        playlistsNextUrl = snapshot.playlistsNext
        playlistsPopularNextUrl = snapshot.playlistsPopularNext
        relatedNextUrl = snapshot.relatedNext
        isUsersSortedByFollowers = snapshot.usersByFollowers
        isPlaylistsSortedByLikes = snapshot.playlistsByLikes
        showUsers()
        showPlaylists()
        isLoading = false
        if (isPlaylistsSortedByLikes && playlistsPopularArrived.isEmpty()) {
            fetchPopularPlaylists()
        }
    }

    companion object {
        const val PLAYLISTS_PAGE = 50
        const val USERS_PAGE = 200
        const val PREFETCH_PAGES = 10
        const val POPULAR_INITIAL_PAGES = 20
        const val POPULAR_MORE_PAGES = 5

        private val LIMIT_QUERY_REGEX = Regex("([?&]limit=)\\d+")

        internal fun upgradeLimitTo200(url: String?): String? {
            if (url.isNullOrBlank()) return null
            return if (LIMIT_QUERY_REGEX.containsMatchIn(url)) {
                url.replace(LIMIT_QUERY_REGEX, "$1$USERS_PAGE")
            } else {
                val sep = if (url.contains('?')) '&' else '?'
                "$url${sep}limit=$USERS_PAGE"
            }
        }
    }
}
