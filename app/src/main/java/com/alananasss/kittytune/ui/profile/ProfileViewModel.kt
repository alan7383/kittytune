package com.alananasss.kittytune.ui.profile

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.ArtistProfileCache
import com.alananasss.kittytune.data.CachedArtistProfile
import com.alananasss.kittytune.data.sanitized
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.domain.*
import com.alananasss.kittytune.utils.NetworkUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

enum class ProfileTab {
    POPULAR,
    TRACKS,
    ALBUMS,
    PLAYLISTS,
    LIKES,
    REPOSTS
}

class ProfileViewModel(application: Application) : AndroidViewModel(application) {
    companion object {
        private val _refreshTrigger = MutableSharedFlow<Long>(extraBufferCapacity = 1)
        val refreshTrigger = _refreshTrigger.asSharedFlow()

        fun triggerRefresh(userId: Long = 0L) {
            _refreshTrigger.tryEmit(userId)
        }

        /** How many VK tracks a profile loads before stopping; VK pages 50 at a time. */
        private const val VK_PROFILE_TRACK_TARGET = 200
    }

    private val api = RetrofitClient.create(application)

    var user by mutableStateOf<User?>(null)
    var isCurrentUser by mutableStateOf(false)
    var isSpotifyProfile by mutableStateOf(false)
    var isVkProfile by mutableStateOf(false)

    /**
     * Canonical VK web address for the profile currently shown, used by the share button and by the
     * "VKontakte" badge. Without it the share sheet fell back to a soundcloud.com link.
     */
    var vkPageUrl by mutableStateOf<String?>(null)
    var spotifyArtist by mutableStateOf<com.alananasss.kittytune.data.spotify.SpotifyArtist?>(null)
    var isLoading by mutableStateOf(true)
    var selectedTab by mutableStateOf(ProfileTab.POPULAR)

    val popularTracks = mutableStateListOf<Track>()

    /** Titles of the account's own tracks, to tell its streaming profile from a homonym's (see ArtistReach.profileFor). */
    val ownTrackTitles: List<String>
        get() = (popularTracks + allTracks).mapNotNull { it.title?.takeIf(String::isNotBlank) }.distinct().take(80)
    val allTracks = mutableStateListOf<Track>()
    val repostedTracks = mutableStateListOf<Track>()
    val popularReleases = mutableStateListOf<Playlist>()
    val albums = mutableStateListOf<Playlist>()
    val singles = mutableStateListOf<Playlist>()
    val compilations = mutableStateListOf<Playlist>()
    val appearsOn = mutableStateListOf<Playlist>()
    val discoveredOn = mutableStateListOf<Playlist>()
    val playlists = mutableStateListOf<Playlist>()
    val likedTracks = mutableStateListOf<Track>()
    val similarArtists = mutableStateListOf<User>()
    val userComments = mutableStateListOf<Comment>()
    private var commentsNextUrl: String? = null
    var isCommentsLoadingMore by mutableStateOf(false)

    var artistStationId: Long? = null

    init {
        viewModelScope.launch {
            _refreshTrigger.collect { targetUserId ->
                val currentId = user?.id
                if (currentId != null && (targetUserId == 0L || targetUserId == currentId)) {
                    loadProfile(currentId, forceRefresh = true)
                }
            }
        }

        viewModelScope.launch {
            MusicManager.trackUpdatedFlow.collect { updatedTrack ->
                val popIdx = popularTracks.indexOfFirst { it.id == updatedTrack.id }
                if (popIdx != -1) popularTracks[popIdx] = updatedTrack

                val allIdx = allTracks.indexOfFirst { it.id == updatedTrack.id }
                if (allIdx != -1) allTracks[allIdx] = updatedTrack

                val repIdx = repostedTracks.indexOfFirst { it.id == updatedTrack.id }
                if (repIdx != -1) repostedTracks[repIdx] = updatedTrack

                val likeIdx = likedTracks.indexOfFirst { it.id == updatedTrack.id }
                if (likeIdx != -1) likedTracks[likeIdx] = updatedTrack
            }
        }

        viewModelScope.launch {
            MusicManager.trackDeletedFlow.collect { deletedTrackId ->
                popularTracks.removeAll { it.id == deletedTrackId }
                allTracks.removeAll { it.id == deletedTrackId }
                repostedTracks.removeAll { it.id == deletedTrackId }
                likedTracks.removeAll { it.id == deletedTrackId }
            }
        }
    }

    private fun getString(@StringRes resId: Int): String =
        com.alananasss.kittytune.utils.LocaleUtils.updateBaseContextLocale(getApplication()).getString(resId)

    private fun getString(@StringRes resId: Int, vararg formatArgs: Any): String =
        com.alananasss.kittytune.utils.LocaleUtils.updateBaseContextLocale(getApplication())
            .getString(resId, *formatArgs)

    private suspend fun fetchAllUserTracks(userId: Long): List<Track> {
        val allUserTracks = mutableListOf<Track>()
        try {
            val firstPage = api.getUserTracks(userId, limit = 200)
            allUserTracks.addAll(firstPage.collection.filterNotNull())
            var nextUrl = firstPage.next_href
            var pageCount = 0
            while (nextUrl != null && pageCount < 20) {
                val nextPage = api.getUserTracksNextPage(nextUrl)
                allUserTracks.addAll(nextPage.collection.filterNotNull())
                nextUrl = nextPage.next_href
                pageCount++
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return allUserTracks
    }

    private fun applyCachedProfile(cached: CachedArtistProfile) {
        val safe = cached.sanitized()
        if (safe.user != null) {
            user = safe.user
        }
        isSpotifyProfile = safe.isSpotify
        isVkProfile = safe.isVk
        vkPageUrl = safe.vkPageUrl
        spotifyArtist = safe.spotifyArtist

        popularTracks.clear()
        popularTracks.addAll(safe.popularTracks)

        allTracks.clear()
        allTracks.addAll(safe.allTracks)

        popularReleases.clear()
        popularReleases.addAll(safe.popularReleases)

        albums.clear()
        albums.addAll(safe.albums)

        singles.clear()
        singles.addAll(safe.singles)

        compilations.clear()
        compilations.addAll(safe.compilations)

        appearsOn.clear()
        appearsOn.addAll(safe.appearsOn)

        discoveredOn.clear()
        discoveredOn.addAll(safe.discoveredOn)

        similarArtists.clear()
        similarArtists.addAll(safe.similarArtists)

        playlists.clear()
        playlists.addAll(safe.playlists)

        likedTracks.clear()
        likedTracks.addAll(safe.likedTracks)

        repostedTracks.clear()
        repostedTracks.addAll(safe.repostedTracks)
    }

    private fun cacheCurrentProfile(key: String) {
        val currentUser = user ?: return
        val profile = CachedArtistProfile(
            user = currentUser,
            isSpotify = isSpotifyProfile,
            isVk = isVkProfile,
            vkPageUrl = vkPageUrl,
            spotifyArtist = spotifyArtist,
            popularTracks = popularTracks.toList(),
            allTracks = allTracks.toList(),
            popularReleases = popularReleases.toList(),
            albums = albums.toList(),
            singles = singles.toList(),
            compilations = compilations.toList(),
            appearsOn = appearsOn.toList(),
            discoveredOn = discoveredOn.toList(),
            similarArtists = similarArtists.toList(),
            playlists = playlists.toList(),
            likedTracks = likedTracks.toList(),
            repostedTracks = repostedTracks.toList()
        )
        ArtistProfileCache.save(key, profile)
    }

    fun loadProfile(userIdStr: String, forceRefresh: Boolean = false) {
        if (!NetworkUtils.isInternetAvailable(getApplication())) {
            viewModelScope.launch {
                val cached = readCachedProfile(userIdStr, byName = userIdStr)
                if (cached != null) {
                    applyCachedProfile(cached)
                    isLoading = false
                } else {
                    loadProfileFromSource(userIdStr, forceRefresh)
                }
            }
            return
        }
        loadProfileFromSource(userIdStr, forceRefresh)
    }

    /**
     * The artist cache reads files and parses JSON, and a lookup by name that misses reads every cached
     * profile: on the main thread that froze the app for seconds when opening an artist for the first time.
     */
    private suspend fun readCachedProfile(vararg keys: String, byName: String? = null): CachedArtistProfile? =
        withContext(Dispatchers.IO) {
            keys.firstNotNullOfOrNull { ArtistProfileCache.get(it) }
                ?: byName?.let { ArtistProfileCache.getByName(it) }
        }

    private fun loadProfileFromSource(userIdStr: String, forceRefresh: Boolean) {
        if (userIdStr.startsWith("vk:") || userIdStr.startsWith("vk_artist:") || userIdStr.startsWith("vk_user:") || userIdStr.startsWith(
                "vk_"
            )
        ) {
            loadVkArtistOrUser(userIdStr, forceRefresh)
            return
        }
        val cleanId = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(userIdStr)
        if (userIdStr.startsWith("spotify:") || userIdStr.startsWith("spotify_artist:") || userIdStr.startsWith("spotify")) {
            loadSpotifyArtist(cleanId, forceRefresh)
            return
        }
        if (cleanId.length == 22 && cleanId.all { it.isLetterOrDigit() }) {
            loadSpotifyArtist(cleanId, forceRefresh)
            return
        }
        val id = userIdStr.toLongOrNull()
        if (id != null && id > 0L) {
            val prefs = com.alananasss.kittytune.data.local.PlayerPreferences(getApplication())
            val mappedSpotifyId = prefs.getSpotifyArtistIdForStableId(id)
            if (!mappedSpotifyId.isNullOrBlank()) {
                viewModelScope.launch {
                    // A mapping is a shortcut to the same artist, not an identity: one
                    // written by a name search that matched a substring points at
                    // somebody else. It is dropped rather than followed, so the page
                    // does not open an unrelated artist.
                    if (mappingNamesAnotherArtist(id, mappedSpotifyId)) {
                        prefs.removeSpotifyArtistMapping(id)
                        loadProfile(id, forceRefresh)
                    } else {
                        loadSpotifyArtist(mappedSpotifyId, forceRefresh)
                    }
                }
                return
            }
            if (id > 1000000000000L) {
                viewModelScope.launch {
                    isLoading = true
                    val db = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(getApplication())
                    val histItem = db.downloadDao().getHistoryItemById(id, "profile:$id")
                    val artistName = histItem?.title
                    if (!artistName.isNullOrBlank()) {
                        // Exact match only – a partial match would open a completely unrelated
                        // Spotify artist when the SoundCloud artist is not on Spotify at all.
                        val search = com.alananasss.kittytune.data.spotify.SpotifyRepository.search(artistName)
                        val match = search.artists.firstOrNull { it.name.equals(artistName, ignoreCase = true) }
                        if (match != null) {
                            prefs.saveSpotifyArtistMapping(id, match.id)
                            loadSpotifyArtist(match.id, forceRefresh)
                            return@launch
                        }
                    }
                    loadProfile(id, forceRefresh)
                }
                return
            }
            loadProfile(id, forceRefresh)
        } else if (userIdStr.isNotBlank() && userIdStr != "0") {
            resolveAndLoadProfile(userIdStr, forceRefresh)
        }

        if (!NetworkUtils.isInternetAvailable(getApplication()) && user == null) {
            viewModelScope.launch {
                val synthesized = ArtistProfileCache.synthesizeFromDownloads(userIdStr, getApplication())
                if (synthesized != null) {
                    applyCachedProfile(synthesized)
                }
                isLoading = false
            }
        }
    }

    fun loadVkArtistOrUser(target: String, forceRefresh: Boolean = false) {
        val cleanTarget = target.removePrefix("vk:artist:").removePrefix("vk_artist:")
            .removePrefix("vk:user:").removePrefix("vk_user:")
            .removePrefix("vk:").removePrefix("vk_")
            .trim()

        viewModelScope.launch {
            val cached = readCachedProfile(target, byName = cleanTarget)
            if (cached != null) {
                applyCachedProfile(cached)
                isLoading = false
                if (!forceRefresh && !NetworkUtils.isInternetAvailable(getApplication())) {
                    return@launch
                }
            }
            isVkProfile = true
            isSpotifyProfile = false
            spotifyArtist = null
            vkPageUrl = null
            isCurrentUser = false
            if (user == null) {
                isLoading = true
                popularTracks.clear()
            }
            allTracks.clear()
            repostedTracks.clear()
            albums.clear()
            singles.clear()
            compilations.clear()
            appearsOn.clear()
            discoveredOn.clear()
            playlists.clear()
            likedTracks.clear()
            similarArtists.clear()
            userComments.clear()
            commentsNextUrl = null

            try {
                val vkApi = com.alananasss.kittytune.data.vk.VkApi(getApplication())
                val ownerId = cleanTarget.toLongOrNull()

                if (ownerId != null && ownerId != 0L) {
                    val vkUser = try {
                        vkApi.fetchUserProfile(ownerId)
                    } catch (_: Exception) {
                        null
                    }
                    val section = try {
                        vkApi.getUserAudios(ownerId, count = VK_PROFILE_TRACK_TARGET)
                    } catch (_: Exception) {
                        null
                    }
                    val vkAudios = section?.tracks ?: emptyList()
                    vkPageUrl = vkUser?.permalinkUrl ?: "https://vk.com/id$ownerId"
                    user = User(
                        id = ownerId,
                        username = vkUser?.fullName?.ifBlank { null } ?: "VKontakte Artist",
                        avatarUrl = vkUser?.photoMax ?: vkAudios.firstOrNull()?.fullResArtwork,
                        permalink = vkUser?.screenName ?: "id$ownerId",
                        permalinkUrl = vkPageUrl,
                        urn = "vk:user:$ownerId",
                        // VK reports the real total, which is usually larger than the first page.
                        trackCount = maxOf(section?.totalCount ?: 0, vkAudios.size)
                    )
                    allTracks.addAll(vkAudios)
                    popularTracks.addAll(vkAudios.take(10))
                } else {
                    // The artist page is paged through to the end, so profiles are no longer capped
                    // at the 20 or 50 tracks of the first catalogue page.
                    val artist = try {
                        vkApi.getArtist(cleanTarget, maxTracks = VK_PROFILE_TRACK_TARGET)
                    } catch (_: Exception) {
                        null
                    }
                    // Some sessions get an artist page VK renders without a catalogue section. Falling
                    // back to search then is what keeps the profile from showing just a name.
                    val tracks = artist?.tracks
                        ?.takeIf { it.isNotEmpty() }
                        ?.map { it.toTrack() }
                        ?: try {
                            vkApi.searchAudios(cleanTarget, count = VK_PROFILE_TRACK_TARGET).tracks
                        } catch (_: Exception) {
                            emptyList()
                        }
                    val slug = artist?.slug ?: cleanTarget
                    val cover = artist?.coverUrl
                        ?: tracks.firstOrNull { it.fullResArtwork.isNotBlank() }?.fullResArtwork
                    vkPageUrl = "https://vk.com/artist/$slug"
                    user = User(
                        id = kotlin.math.abs(cleanTarget.hashCode().toLong()),
                        username = artist?.name ?: cleanTarget,
                        avatarUrl = cover,
                        permalink = slug,
                        permalinkUrl = vkPageUrl,
                        urn = "vk:artist:$slug",
                        trackCount = tracks.size
                    )
                    allTracks.addAll(tracks)
                    popularTracks.addAll(tracks.take(10))
                }
            } catch (e: Exception) {
                android.util.Log.e("ProfileViewModel", "Failed to load VK artist: ${e.message}", e)
                if (user == null) {
                    val synthesized = ArtistProfileCache.synthesizeFromDownloads(cleanTarget, getApplication())
                    if (synthesized != null) {
                        applyCachedProfile(synthesized)
                    }
                }
            } finally {
                isLoading = false
                if (user != null) {
                    cacheCurrentProfile("vk:$cleanTarget")
                }
            }
        }
    }

    private fun resolveAndLoadProfile(query: String, forceRefresh: Boolean = false) {
        viewModelScope.launch {
            isLoading = true
            user = null
            try {
                val spotifyResults = com.alananasss.kittytune.data.spotify.SpotifyRepository.search(query)
                // Exact match only: a partial/contains match would hijack SoundCloud artists
                // who aren't on Spotify and redirect to a completely different artist.
                val spotifyArtist = spotifyResults.artists.firstOrNull {
                    it.name.equals(query, ignoreCase = true)
                }

                if (spotifyArtist != null) {
                    loadSpotifyArtist(spotifyArtist.id, forceRefresh)
                    return@launch
                }

                val resolved = try {
                    val soundCloudUrl = if (query.startsWith("http")) query else "https://soundcloud.com/$query"
                    api.resolveUrl(soundCloudUrl)
                } catch (_: Exception) {
                    null
                }
                if (resolved != null && resolved.isJsonObject) {
                    val id = resolved.get("id")?.asLong
                    if (id != null && id > 0L) {
                        loadProfile(id, forceRefresh)
                        return@launch
                    }
                }

                val vkApi = com.alananasss.kittytune.data.vk.VkApi(getApplication())
                val vkResults = vkApi.searchAudios(query)
                if (vkResults.tracks.isNotEmpty()) {
                    val firstArt = vkResults.tracks.firstOrNull { it.fullResArtwork.isNotBlank() }?.fullResArtwork
                    user = User(
                        id = kotlin.math.abs(query.hashCode().toLong()),
                        username = query,
                        avatarUrl = firstArt,
                        permalink = "https://vk.com"
                    )
                    allTracks.clear()
                    allTracks.addAll(vkResults.tracks)
                    popularTracks.clear()
                    popularTracks.addAll(vkResults.tracks.take(10))
                    return@launch
                }
            } catch (e: Exception) {
                android.util.Log.e("ProfileViewModel", "Failed to resolve profile: $query", e)
                if (user == null) {
                    val synthesized = ArtistProfileCache.synthesizeFromDownloads(query, getApplication())
                    if (synthesized != null) {
                        applyCachedProfile(synthesized)
                    }
                }
            } finally {
                isLoading = false
                if (user != null) {
                    cacheCurrentProfile(query)
                }
            }
        }
    }

    fun loadSpotifyArtist(artistId: String, forceRefresh: Boolean = false) {
        val cleanId = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(artistId)
        if (cleanId.isBlank()) return
        if (spotifyArtist?.id == cleanId && user != null && !forceRefresh) return

        viewModelScope.launch {
            val cached = readCachedProfile("spotify:$cleanId", byName = cleanId)
            if (cached != null) {
                applyCachedProfile(cached)
                isLoading = false
                if (!forceRefresh && !NetworkUtils.isInternetAvailable(getApplication())) {
                    return@launch
                }
            }
            isSpotifyProfile = true
            isVkProfile = false
            vkPageUrl = null
            isCurrentUser = false
            if (user == null) {
                isLoading = true
                popularTracks.clear()
            }
            allTracks.clear()
            repostedTracks.clear()
            popularReleases.clear()
            albums.clear()
            singles.clear()
            compilations.clear()
            appearsOn.clear()
            discoveredOn.clear()
            playlists.clear()
            likedTracks.clear()
            similarArtists.clear()
            userComments.clear()
            commentsNextUrl = null

            try {
                var artist = if (cleanId.length == 22 && cleanId.all { it.isLetterOrDigit() }) {
                    com.alananasss.kittytune.data.spotify.SpotifyRepository.getArtist(cleanId)
                } else null

                if (artist == null) {
                    val searchRes = com.alananasss.kittytune.data.spotify.SpotifyRepository.search(cleanId)
                    val match =
                        searchRes.artists.firstOrNull { it.name.trim().equals(cleanId.trim(), ignoreCase = true) }
                            ?: searchRes.artists.firstOrNull {
                                it.name.trim().startsWith(cleanId.trim(), ignoreCase = true) || cleanId.trim()
                                    .startsWith(it.name.trim(), ignoreCase = true)
                            }
                            ?: searchRes.artists.firstOrNull {
                                it.name.contains(
                                    cleanId,
                                    ignoreCase = true
                                ) || cleanId.contains(it.name, ignoreCase = true)
                            }
                    if (match != null) {
                        artist = com.alananasss.kittytune.data.spotify.SpotifyRepository.getArtist(match.id)
                    }
                }
                if (artist != null) {
                    spotifyArtist = artist
                    val u = artist.toUser()
                    user = u.copy(
                        description = artist.biography
                    )
                    // Hundreds of conversions, each cleaning artist names: off the main thread.
                    val converted = withContext(Dispatchers.Default) {
                        SpotifyArtistPage(
                            topTracks = artist.topTracks.map { it.toTrack() },
                            popularReleases = artist.popularReleases.map { it.toPlaylist() },
                            albums = artist.albums.map { it.toPlaylist() },
                            singles = artist.singles.map { it.toPlaylist() },
                            compilations = artist.compilations.map { it.toPlaylist() },
                            appearsOn = artist.appearsOn.map { it.toPlaylist() },
                            discoveredOn = artist.discoveredOn.map { it.toPlaylist() },
                        )
                    }
                    popularTracks.addAll(converted.topTracks)
                    val popRels = converted.popularReleases
                    val albRels = converted.albums
                    val sngRels = converted.singles
                    val compRels = converted.compilations

                    albums.addAll(albRels)
                    singles.addAll(sngRels)
                    compilations.addAll(compRels)

                    if (popRels.isNotEmpty()) {
                        popularReleases.addAll(popRels)
                    } else {
                        popularReleases.addAll((albRels.take(5) + sngRels.take(5)))
                    }

                    appearsOn.addAll(converted.appearsOn)
                    discoveredOn.addAll(converted.discoveredOn)
                    similarArtists.addAll(
                        artist.relatedArtists.map { rel ->
                            User(
                                id = kotlin.math.abs(rel.id.hashCode().toLong()),
                                username = rel.name,
                                avatarUrl = rel.avatarUrl,
                                verified = rel.verified,
                                urn = "spotify:artist:${rel.id}",
                                permalink = rel.id
                            )
                        }
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e("ProfileViewModel", "Failed to load Spotify artist: ${e.message}", e)
                if (user == null) {
                    val synthesized = ArtistProfileCache.synthesizeFromDownloads(cleanId, getApplication())
                    if (synthesized != null) {
                        applyCachedProfile(synthesized)
                    }
                }
            } finally {
                isLoading = false
                if (user != null) {
                    cacheCurrentProfile("spotify:$cleanId")
                }
            }
        }
    }

    /**
     * Whether the Spotify artist a saved mapping points at is a different artist than
     * the one this page is about.
     *
     * A mapping is a shortcut, not an identity. It was written by a name search that
     * matched a substring, so it can name an artist who has nothing to do with the one
     * the user asked for. The name the history knows the artist by is the only thing to
     * compare; when there is no such name, or Spotify will not answer, the mapping is
     * left alone rather than thrown away.
     */
    private suspend fun mappingNamesAnotherArtist(userId: Long, spotifyId: String): Boolean {
        val expected = try {
            val db = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(getApplication())
            val item = db.downloadDao().getHistoryItemById(userId, "profile:$userId")
            item?.title?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        } ?: return false

        val name = try {
            com.alananasss.kittytune.data.spotify.SpotifyRepository.getArtist(spotifyId)?.name
        } catch (_: Exception) {
            null
        }

        return !com.alananasss.kittytune.domain.SpotifyArtistMatch.isSameArtist(expected, name)
    }

    fun loadProfile(userId: Long, forceRefresh: Boolean = false) {
        if (user?.id == userId && !forceRefresh && user != null && !isSpotifyProfile) {
            return
        }

        viewModelScope.launch {
            val cached = readCachedProfile("sc:$userId", userId.toString())
            if (cached != null) {
                applyCachedProfile(cached)
                isLoading = false
                if (!forceRefresh && !NetworkUtils.isInternetAvailable(getApplication())) {
                    return@launch
                }
            }
            isSpotifyProfile = false
            isVkProfile = false
            vkPageUrl = null
            spotifyArtist = null
            val isDifferentUser = user?.id != userId
            if (isDifferentUser && user == null) {
                isLoading = true
                user = null
                isCurrentUser = false
                popularTracks.clear()
                allTracks.clear()
                repostedTracks.clear()
                albums.clear()
                singles.clear()
                compilations.clear()
                appearsOn.clear()
                discoveredOn.clear()
                playlists.clear()
                likedTracks.clear()
                similarArtists.clear()
                userComments.clear()
                commentsNextUrl = null
            } else if (forceRefresh) {
                isLoading = true
            }

            try {
                try {
                    val me = api.getMe()
                    isCurrentUser = (me.id == userId)
                    com.alananasss.kittytune.data.local.PlayerPreferences(getApplication())
                        .rememberSoundCloudTier(me)
                } catch (e: Exception) {
                }

                val freshUser = fetchUser(userId)
                if (freshUser != null) {
                    user = freshUser
                    // The SoundCloud user was found directly: any previously saved Spotify mapping
                    // for this numeric ID is no longer needed and may in fact be wrong (the mapping
                    // was built with a loose partial-name match). Clear it so future navigations
                    // don't bypass the real SC profile.
                    val prefs2 = com.alananasss.kittytune.data.local.PlayerPreferences(getApplication())
                    prefs2.removeSpotifyArtistMapping(userId)
                } else {
                    val vkApi = com.alananasss.kittytune.data.vk.VkApi(getApplication())
                    val vkUser = try {
                        vkApi.fetchUserProfile(userId)
                    } catch (_: Exception) {
                        null
                    }
                    if (vkUser != null) {
                        val vkAudios = try {
                            vkApi.getUserAudios(userId).tracks
                        } catch (_: Exception) {
                            emptyList()
                        }
                        user = User(
                            id = vkUser.id,
                            username = vkUser.fullName,
                            avatarUrl = vkUser.photoMax,
                            permalink = "https://vk.com/id${vkUser.id}"
                        )
                        allTracks.clear()
                        allTracks.addAll(vkAudios)
                        popularTracks.clear()
                        popularTracks.addAll(vkAudios.take(10))
                        return@launch
                    }

                    val prefs = com.alananasss.kittytune.data.local.PlayerPreferences(getApplication())
                    val mappedSpotifyId = prefs.getSpotifyArtistIdForStableId(userId)
                    if (!mappedSpotifyId.isNullOrBlank()) {
                        if (!mappingNamesAnotherArtist(userId, mappedSpotifyId)) {
                            loadSpotifyArtist(mappedSpotifyId, forceRefresh)
                            return@launch
                        }
                        // The mapping names another artist: it was written by a name
                        // search that matched a substring. Following it would open
                        // somebody else's page, so it is dropped instead.
                        prefs.removeSpotifyArtistMapping(userId)
                    }

                    val db = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(getApplication())
                    val histItem = db.downloadDao().getHistoryItemById(userId, "profile:$userId")
                    val localTrack = db.downloadDao().getTrack(userId)
                    val isVkSource =
                        histItem?.source == "vk" || localTrack?.artworkUrl?.contains("vk") == true || localTrack?.artworkUrl?.contains(
                            "userapi"
                        ) == true || localTrack?.artworkUrl?.contains("vkuseraudio") == true
                    val artistName = histItem?.title?.takeIf { it.isNotBlank() }
                        ?: histItem?.subtitle?.takeIf { it.isNotBlank() }
                        ?: localTrack?.artist?.takeIf { it.isNotBlank() && it != "Unknown Artist" }

                    if (!artistName.isNullOrBlank()) {
                        if (isVkSource) {
                            val vkSearch = vkApi.searchAudios(artistName)
                            if (vkSearch.tracks.isNotEmpty()) {
                                val firstArt =
                                    vkSearch.tracks.firstOrNull { it.fullResArtwork.isNotBlank() }?.fullResArtwork
                                user = User(
                                    id = userId,
                                    username = artistName,
                                    avatarUrl = firstArt,
                                    permalink = "https://vk.com",
                                    urn = "vk:artist:$artistName"
                                )
                                allTracks.clear()
                                allTracks.addAll(vkSearch.tracks)
                                popularTracks.clear()
                                popularTracks.addAll(vkSearch.tracks.take(10))
                                return@launch
                            }
                        } else {
                            // Only substitute a Spotify profile on an exact name match; partial
                            // matches (contains) would silently redirect SoundCloud-only artists
                            // to unrelated Spotify artists that share a substring.
                            val search = com.alananasss.kittytune.data.spotify.SpotifyRepository.search(artistName)
                            val match = search.artists.firstOrNull { it.name.equals(artistName, ignoreCase = true) }
                            if (match != null) {
                                prefs.saveSpotifyArtistMapping(userId, match.id)
                                loadSpotifyArtist(match.id, forceRefresh)
                                return@launch
                            }
                        }
                    }
                    val synthTarget = artistName ?: userId.toString()
                    val synthesized = ArtistProfileCache.synthesizeFromDownloads(synthTarget, getApplication())
                    if (synthesized != null) {
                        applyCachedProfile(synthesized)
                        return@launch
                    }
                    user = null
                    return@launch
                }

                coroutineScope {
                    val popDef = async {
                        try {
                            api.getUserTopTracks(userId).collection.filterNotNull()
                        } catch (_: Exception) {
                            emptyList()
                        }
                    }
                    val tracksDef = async { fetchAllUserTracks(userId) }
                    val repostsDef = async {
                        try {
                            api.getUserReposts(userId, limit = 50).collection
                                .filter { it.type == "track-repost" && it.track != null }
                                .mapNotNull { it.track }
                        } catch (_: Exception) {
                            emptyList()
                        }
                    }

                    val commentsResponseDef = async {
                        try {
                            api.getUserComments(userId, limit = 20)
                        } catch (_: Exception) {
                            null
                        }
                    }
                    val albumsDef = async { api.loadReleaseAlbums(userId).orEmpty() }
                    val playDef = async {
                        try {
                            api.getUserCreatedPlaylists(userId).collection.filterNotNull()
                        } catch (_: Exception) {
                            emptyList()
                        }
                    }

                    val likesDef = async {
                        val allLikes = mutableListOf<Track>()
                        try {
                            var nextUrl: String? = null
                            val firstPage = api.getUserTrackLikes(userId, limit = 50)
                            allLikes.addAll(firstPage.collection.mapNotNull { it.track })
                            nextUrl = firstPage.next_href
                            var safetyCount = 0
                            while (nextUrl != null && safetyCount < 10) {
                                val page = api.getTrackLikesNextPage(nextUrl!!)
                                allLikes.addAll(page.collection.mapNotNull { it.track })
                                nextUrl = page.next_href
                                safetyCount++
                            }
                        } catch (_: Exception) {
                        }
                        allLikes
                    }
                    val simDef = async {
                        var artists = emptyList<User>()
                        try {
                            val station = try {
                                api.getArtistStation(userId)
                            } catch (e: Exception) {
                                null
                            }
                            if (station != null) artistStationId = station.id
                            val related = api.getRelatedTracks(station?.tracks?.firstOrNull()?.id ?: 0, limit = 20)
                            artists = related.collection.mapNotNull { it.user }.filter { it.id != userId }
                                .distinctBy { it.id }.shuffled().take(10)
                        } catch (_: Exception) {
                        }
                        artists
                    }

                    val fetchedPop = popDef.await()
                    popularTracks.clear(); popularTracks.addAll(fetchedPop)

                    val fetchedTracks = tracksDef.await()
                    allTracks.clear(); allTracks.addAll(fetchedTracks)

                    val fetchedReposts = repostsDef.await()
                    repostedTracks.clear(); repostedTracks.addAll(fetchedReposts)

                    val fetchedAlbums = albumsDef.await()
                    val fetchedPlaylists = playDef.await()

                    albums.clear()
                    albums.addAll(fetchedAlbums.filter { it.isRealAlbum })

                    playlists.clear()
                    playlists.addAll(fetchedPlaylists.filter { !it.isRealAlbum })

                    val fetchedLikes = likesDef.await()
                    likedTracks.clear(); likedTracks.addAll(fetchedLikes)

                    val fetchedArtists = simDef.await()
                    similarArtists.clear(); similarArtists.addAll(fetchedArtists)

                    val commentsRes = commentsResponseDef.await()
                    if (commentsRes != null) {
                        val validComments = commentsRes.collection.filter { it.track != null }
                        userComments.clear()
                        userComments.addAll(validComments)
                        commentsNextUrl = commentsRes.next_href
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                if (user == null) {
                    val synthesized = ArtistProfileCache.synthesizeFromDownloads(userId.toString(), getApplication())
                    if (synthesized != null) {
                        applyCachedProfile(synthesized)
                    }
                }
            } finally {
                isLoading = false
                if (user != null) {
                    cacheCurrentProfile("sc:$userId")
                }
            }
        }
    }

    fun loadMoreUserComments() {
        if (isCommentsLoadingMore || commentsNextUrl == null) return

        viewModelScope.launch {
            isCommentsLoadingMore = true
            try {
                val response = api.getUserCommentsNextPage(commentsNextUrl!!)
                val validComments = response.collection.filter { it.track != null }
                userComments.addAll(validComments)
                commentsNextUrl = response.next_href
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isCommentsLoadingMore = false
            }
        }
    }

    fun updateProfile(
        username: String,
        bio: String,
        city: String,
        country: String
    ) {
        val oldUser = user ?: return

        viewModelScope.launch {
            user = oldUser.copy(username = username, description = bio, city = city)

            try {
                val request = UpdateProfileRequest(
                    username = username,
                    description = bio,
                    city = city,
                    countryCode = null
                )
                val updatedUser = api.updateMe(request)

                if (!updatedUser.username.isNullOrBlank()) {
                    user = updatedUser
                }

                Toast.makeText(getApplication(), getString(R.string.profile_update_success), Toast.LENGTH_SHORT).show()

            } catch (e: Exception) {
                e.printStackTrace()
                user = oldUser
                Toast.makeText(
                    getApplication(),
                    getString(R.string.profile_update_error, e.message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun updateAvatarFromBitmap(context: Context, bitmap: Bitmap) {
        viewModelScope.launch {
            isLoading = true
            try {
                val outputStream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, outputStream)
                val byteArray = outputStream.toByteArray()

                val base64String = Base64.encodeToString(byteArray, Base64.NO_WRAP)
                val request = AvatarUpdateRequest(imageData = base64String)
                val response = api.updateAvatar(request)

                if (!response.isSuccessful) {
                    val errorBody = response.errorBody()?.string()
                    throw Exception("Avatar upload failed: ${response.code()} - $errorBody")
                }

                val updatedUser = api.getMe()
                user = updatedUser
                Toast.makeText(getApplication(), getString(R.string.profile_update_success), Toast.LENGTH_SHORT).show()

            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(
                    getApplication(),
                    getString(R.string.profile_update_error, e.message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                isLoading = false
            }
        }
    }

    fun updateAvatar(context: Context, uri: Uri) {
        viewModelScope.launch {
            isLoading = true
            try {
                val bitmap = if (Build.VERSION.SDK_INT < 28) {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                } else {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source)
                }

                val outputStream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, outputStream)
                val byteArray = outputStream.toByteArray()

                val base64String = Base64.encodeToString(byteArray, Base64.NO_WRAP)
                val request = AvatarUpdateRequest(imageData = base64String)
                val response = api.updateAvatar(request)

                if (!response.isSuccessful) {
                    val errorBody = response.errorBody()?.string()
                    throw Exception("Avatar upload failed: ${response.code()} - $errorBody")
                }

                val updatedUser = api.getMe()
                user = updatedUser
                Toast.makeText(getApplication(), getString(R.string.profile_update_success), Toast.LENGTH_SHORT).show()

            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(
                    getApplication(),
                    getString(R.string.profile_update_error, e.message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                isLoading = false
            }
        }
    }

    fun updateBanner(context: Context, uri: Uri) {
        viewModelScope.launch {
            isLoading = true
            try {
                val bitmap = if (Build.VERSION.SDK_INT < 28) {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                } else {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source)
                }

                val outputStream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, outputStream)
                val byteArray = outputStream.toByteArray()

                val base64String = Base64.encodeToString(byteArray, Base64.NO_WRAP)
                val request = BannerUploadRequest(imageData = base64String)
                val response = api.updateBanner(request)

                if (!response.isSuccessful) {
                    val errorBody = response.errorBody()?.string()
                    throw Exception("Banner upload failed: ${response.code()} - $errorBody")
                }

                val updatedUser = api.getMe()
                user = updatedUser

                Toast.makeText(getApplication(), getString(R.string.profile_update_success), Toast.LENGTH_SHORT).show()

            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(
                    getApplication(),
                    getString(R.string.profile_update_error, e.message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                isLoading = false
            }
        }
    }

    fun deleteAvatar(context: Context) {
        viewModelScope.launch {
            isLoading = true
            try {
                val response = api.deleteAvatar()

                if (!response.isSuccessful) {
                    val errorBody = response.errorBody()?.string()
                    throw Exception("Avatar delete failed: ${response.code()} - $errorBody")
                }

                val updatedUser = api.getMe()
                user = updatedUser
                Toast.makeText(getApplication(), getString(R.string.profile_avatar_deleted), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(
                    getApplication(),
                    getString(R.string.profile_update_error, e.message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                isLoading = false
            }
        }
    }

    fun deleteBanner(context: Context) {
        viewModelScope.launch {
            isLoading = true
            try {
                val response = api.deleteBanner()

                if (response.isSuccessful) {
                    val updatedUser = api.getMe()
                    user = updatedUser
                    Toast.makeText(getApplication(), getString(R.string.profile_banner_deleted), Toast.LENGTH_SHORT)
                        .show()
                } else {
                    Toast.makeText(getApplication(), getString(R.string.error_generic), Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(getApplication(), getString(R.string.error_generic), Toast.LENGTH_LONG).show()
            } finally {
                isLoading = false
            }
        }
    }

    fun updateBannerFromBitmap(context: Context, bitmap: Bitmap) {
        viewModelScope.launch {
            isLoading = true
            try {
                val outputStream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, outputStream)
                val byteArray = outputStream.toByteArray()

                val base64String = Base64.encodeToString(byteArray, Base64.NO_WRAP)
                val request = BannerUploadRequest(imageData = base64String)
                val response = api.updateBanner(request)

                if (!response.isSuccessful) {
                    val errorBody = response.errorBody()?.string()
                    throw Exception("Banner upload failed: ${response.code()} - $errorBody")
                }

                val updatedUser = api.getMe()
                user = updatedUser

                Toast.makeText(getApplication(), getString(R.string.profile_update_success), Toast.LENGTH_SHORT).show()

            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(
                    getApplication(),
                    getString(R.string.profile_update_error, e.message ?: "Unknown"),
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                isLoading = false
            }
        }
    }

    private suspend fun fetchUser(userId: Long): User? {
        return try {
            val req = GraphQlRequest(
                operationName = "UserProfile",
                query = """
                        query UserProfile(${'$'}urn: ID!) {
                          user(urn: ${'$'}urn) {
                            urn
                            username
                            avatarUrl
                            city
                            countryCode
                            followersCount
                            followingsCount
                            tracksCount
                            description
                            permalinkUrl
                            permalink
                            verified
                          }
                        }
                    """.trimIndent(),
                variables = mapOf("urn" to "soundcloud:users:$userId")
            )
            val response = api.getUserProfileGraphQL(req)
            response.data?.user?.copy(id = userId) ?: try {
                api.getUser(userId)
            } catch (_: Exception) {
                null
            }
        } catch (e: Exception) {
            try {
                api.getUser(userId)
            } catch (_: Exception) {
                null
            }
        }
    }

    fun onTabSelected(tab: ProfileTab) {
        selectedTab = tab
    }
}

/** A Spotify artist's lists, converted to the app's models away from the main thread. */
private class SpotifyArtistPage(
    val topTracks: List<com.alananasss.kittytune.domain.Track>,
    val popularReleases: List<com.alananasss.kittytune.domain.Playlist>,
    val albums: List<com.alananasss.kittytune.domain.Playlist>,
    val singles: List<com.alananasss.kittytune.domain.Playlist>,
    val compilations: List<com.alananasss.kittytune.domain.Playlist>,
    val appearsOn: List<com.alananasss.kittytune.domain.Playlist>,
    val discoveredOn: List<com.alananasss.kittytune.domain.Playlist>,
)
