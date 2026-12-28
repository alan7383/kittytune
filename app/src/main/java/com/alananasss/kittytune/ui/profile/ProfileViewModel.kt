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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.ArtistProfileCache
import com.alananasss.kittytune.data.CachedArtistProfile
import com.alananasss.kittytune.data.sanitized
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.network.EditProfileLimits
import com.alananasss.kittytune.data.network.MobileApiPlayableSource
import com.alananasss.kittytune.data.network.MobileUpdateProfileRequest
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.getMePreferMobile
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
    var externalProvider by mutableStateOf<String?>(null)
    val isExternalProfile: Boolean get() = externalProvider != null || isSpotifyProfile || isVkProfile
    val providerSource: String get() = externalProvider ?: when {
        isSpotifyProfile -> "spotify"
        isVkProfile -> "vk"
        else -> "soundcloud"
    }
    val externalProviderLabel: String? get() = when (providerSource) {
        "spotify" -> "Spotify"
        "deezer" -> "Deezer"
        "tidal" -> "TIDAL"
        "qobuz" -> "Qobuz"
        "vk" -> "VK"
        else -> null
    }
    val canFollowArtist: Boolean get() = !isExternalProfile || isSpotifyProfile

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

    /** What the artist pinned to the top of their profile, in their order. */
    val spotlight = mutableStateListOf<com.alananasss.kittytune.domain.SpotlightItem>()
    val social = ArtistSocial(viewModelScope, api) {
        com.alananasss.kittytune.core.Toaster.show(getApplication<Application>().getString(com.alananasss.kittytune.R.string.error_generic))
    }
    val repostCaptions = mutableStateMapOf<Long, String>()
    val popularReleases = mutableStateListOf<Playlist>()
    val albums = mutableStateListOf<Playlist>()
    val singles = mutableStateListOf<Playlist>()
    val compilations = mutableStateListOf<Playlist>()
    val appearsOn = mutableStateListOf<Playlist>()
    val discoveredOn = mutableStateListOf<Playlist>()
    val playlists = mutableStateListOf<Playlist>()
    val likedTracks = mutableStateListOf<Track>()
    val similarArtists = mutableStateListOf<User>()
    val socialMediaLinks = mutableStateListOf<ProfileSocialLink>()
    var supportLink by mutableStateOf<ProfileSocialLink?>(null)
    val userComments = mutableStateListOf<Comment>()
    private var commentsNextUrl: String? = null
    var isCommentsLoadingMore by mutableStateOf(false)
    var isSavingProfile by mutableStateOf(false)

    var artistStationId: Long? = null

    init {
        viewModelScope.launch {
            _refreshTrigger.collect { targetUserId ->
                val currentId = user?.id
                if (!isExternalProfile && currentId != null && (targetUserId == 0L || targetUserId == currentId)) {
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

    private fun parseSoundCloudTime(raw: String): Long? =
        runCatching { java.time.Instant.parse(raw).toEpochMilli() }.getOrNull()
            ?: runCatching { java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss Z", java.util.Locale.US).parse(raw)?.time }.getOrNull()

    suspend fun loadAllTracks(): List<Track> {
        val targetId = user?.id
        if (allTracks.isEmpty() && targetId != null && targetId > 0L && !isSpotifyProfile && !isVkProfile) {
            val fetched = withContext(Dispatchers.IO) { fetchAllUserTracks(targetId) }
            if (fetched.isNotEmpty()) {
                val known = allTracks.mapTo(HashSet()) { it.id }
                allTracks.addAll(fetched.filter { it.id !in known })
            }
        }
        return allTracks.toList()
    }

    private fun mobilePlayableTrackOf(item: MobileApiPlayableSource): Track? {
        val base = item.track?.toDomainTrack() ?: return null
        val millis = item.createdAt?.let(::parseSoundCloudTime)
        return base.copy(
            likedAt = millis ?: base.likedAt,
            createdAt = item.createdAt ?: base.createdAt,
        )
    }

    private suspend fun fetchAllUserTracks(userId: Long): List<Track> {
        val mobileTracks = mutableListOf<Track>()
        try {
            val firstMobile = api.getUserTracksMobile(userId, limit = 50)
            mobileTracks.addAll(firstMobile.collection.mapNotNull { it.track?.toDomainTrack() })
            var nextUrl = firstMobile.nextUrl
            var pageCount = 0
            while (nextUrl != null && pageCount < 20) {
                val nextPage = api.getUserTracksMobileNextPage(nextUrl)
                mobileTracks.addAll(nextPage.collection.mapNotNull { it.track?.toDomainTrack() })
                nextUrl = nextPage.nextUrl
                pageCount++
            }
        } catch (_: Exception) {
        }
        if (mobileTracks.isNotEmpty()) return mobileTracks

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
        spotlight.clear()
        repostedTracks.addAll(safe.repostedTracks)
        spotlight.addAll(safe.spotlight.orEmpty())
        repostCaptions.clear()
        repostCaptions.putAll(safe.repostCaptions.orEmpty())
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
            repostedTracks = repostedTracks.toList(),
            repostCaptions = repostCaptions.toMap(),
            spotlight = spotlight.toList(),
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
        val decoded = runCatching { java.net.URLDecoder.decode(userIdStr, "UTF-8") }.getOrDefault(userIdStr).trim()
        when {
            decoded.startsWith("deezer:artist:") || decoded.startsWith("deezer_artist:") -> {
                loadExternalArtist("deezer", decoded.removePrefix("deezer:artist:").removePrefix("deezer_artist:"), forceRefresh)
                return
            }
            decoded.startsWith("tidal:artist:") || decoded.startsWith("tidal_artist:") -> {
                loadExternalArtist("tidal", decoded.removePrefix("tidal:artist:").removePrefix("tidal_artist:"), forceRefresh)
                return
            }
            decoded.startsWith("qobuz:artist:") || decoded.startsWith("qobuz_artist:") -> {
                loadExternalArtist("qobuz", decoded.removePrefix("qobuz:artist:").removePrefix("qobuz_artist:"), forceRefresh)
                return
            }
            decoded.startsWith("vk:") || decoded.startsWith("vk_artist:") || decoded.startsWith("vk_user:") || decoded.startsWith("vk_") -> {
                loadVkArtistOrUser(decoded, forceRefresh)
                return
            }
        }
        val cleanId = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(decoded)
        if (decoded.startsWith("spotify:") || decoded.startsWith("spotify_artist:") || decoded.startsWith("spotify")) {
            loadSpotifyArtist(cleanId, forceRefresh)
            return
        }
        if (cleanId.length == 22 && cleanId.all { it.isLetterOrDigit() }) {
            loadSpotifyArtist(cleanId, forceRefresh)
            return
        }
        val id = decoded.toLongOrNull()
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

    private fun clearProfileCollections() {
        popularTracks.clear()
        allTracks.clear()
        repostedTracks.clear()
        spotlight.clear()
        repostCaptions.clear()
        popularReleases.clear()
        albums.clear()
        singles.clear()
        compilations.clear()
        appearsOn.clear()
        discoveredOn.clear()
        playlists.clear()
        likedTracks.clear()
        similarArtists.clear()
        socialMediaLinks.clear()
        supportLink = null
        userComments.clear()
        commentsNextUrl = null
    }

    fun loadExternalArtist(provider: String, rawId: String, forceRefresh: Boolean = false) {
        val cleanId = rawId.trim()
        if (cleanId.isBlank()) return
        if (!forceRefresh && externalProvider == provider && user?.permalink == cleanId && user != null) {
            isLoading = false
            return
        }
        viewModelScope.launch {
            isSpotifyProfile = false
            isVkProfile = false
            externalProvider = provider
            spotifyArtist = null
            vkPageUrl = null
            isCurrentUser = false
            isLoading = true
            user = null
            clearProfileCollections()
            try {
                val app = getApplication<android.app.Application>()
                val payload = when (provider) {
                    "deezer" -> com.alananasss.kittytune.data.deezer.DeezerSearchRepository.getArtistProfile(cleanId)
                    "tidal" -> com.alananasss.kittytune.data.tidal.TidalSearchRepository.getArtistProfile(app, cleanId)
                    "qobuz" -> com.alananasss.kittytune.data.qobuz.QobuzSearchRepository.getArtistProfile(app, cleanId)
                    else -> null
                }
                if (payload != null) {
                    clearProfileCollections()
                    user = payload.user.copy(description = payload.biography ?: payload.user.description)
                    popularTracks.addAll(payload.topTracks)
                    albums.addAll(payload.albums)
                    singles.addAll(payload.singles)
                    compilations.addAll(payload.compilations)
                    similarArtists.addAll(payload.similarArtists)
                }
            } catch (e: Exception) {
                android.util.Log.e("ProfileViewModel", "Failed to load $provider artist: ${e.message}", e)
            } finally {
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
            externalProvider = "vk"
            spotifyArtist = null
            vkPageUrl = null
            isCurrentUser = false
            if (user == null) {
                isLoading = true
                popularTracks.clear()
            }
            allTracks.clear()
            repostedTracks.clear()
            spotlight.clear()
            repostCaptions.clear()
            albums.clear()
            singles.clear()
            compilations.clear()
            appearsOn.clear()
            discoveredOn.clear()
            playlists.clear()
            likedTracks.clear()
            similarArtists.clear()
            socialMediaLinks.clear()
            supportLink = null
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
                    allTracks.clear()
                    allTracks.addAll(vkAudios)
                    popularTracks.clear()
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
                    allTracks.clear()
                    allTracks.addAll(tracks)
                    popularTracks.clear()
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
            externalProvider = "spotify"
            vkPageUrl = null
            isCurrentUser = false
            if (user == null) {
                isLoading = true
                popularTracks.clear()
            }
            allTracks.clear()
            repostedTracks.clear()
            spotlight.clear()
            repostCaptions.clear()
            popularReleases.clear()
            albums.clear()
            singles.clear()
            compilations.clear()
            appearsOn.clear()
            discoveredOn.clear()
            playlists.clear()
            likedTracks.clear()
            similarArtists.clear()
            socialMediaLinks.clear()
            supportLink = null
            userComments.clear()
            commentsNextUrl = null

            try {
                val isBase62Id = cleanId.length == 22 && cleanId.all { it.isLetterOrDigit() }
                var artist = if (isBase62Id) {
                    com.alananasss.kittytune.data.spotify.SpotifyRepository.getArtist(cleanId)
                } else null

                if (artist == null && !isBase62Id) {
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
                    popularTracks.clear()
                    popularTracks.addAll(converted.topTracks)
                    val popRels = converted.popularReleases
                    val albRels = converted.albums
                    val sngRels = converted.singles
                    val compRels = converted.compilations

                    albums.clear()
                    singles.clear()
                    compilations.clear()
                    popularReleases.clear()
                    appearsOn.clear()
                    discoveredOn.clear()
                    similarArtists.clear()
                    socialMediaLinks.clear()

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
                        artist.relatedArtists
                            .filter { it.id.isNotBlank() }
                            .distinctBy { it.id }
                            .map { rel ->
                                User(
                                    id = kotlin.math.abs(rel.id.hashCode().toLong() shl 16 or (rel.id.reversed().hashCode().toLong() and 0xFFFFL)),
                                    username = rel.name,
                                    avatarUrl = rel.avatarUrl,
                                    verified = rel.verified,
                                    urn = "spotify:artist:${rel.id}",
                                    permalink = rel.id
                                )
                            }
                    )
                    socialMediaLinks.addAll(
                        artist.externalLinks
                            .filter { it.url.isNotBlank() }
                            .map { ProfileSocialLink(title = it.name, network = it.name.lowercase(), url = it.url) }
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
        if (user?.id == userId && !forceRefresh && user != null && !isExternalProfile) {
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
            externalProvider = null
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
                spotlight.clear()
                repostCaptions.clear()
                albums.clear()
                singles.clear()
                compilations.clear()
                appearsOn.clear()
                discoveredOn.clear()
                playlists.clear()
                likedTracks.clear()
                similarArtists.clear()
                socialMediaLinks.clear()
                supportLink = null
                userComments.clear()
                commentsNextUrl = null
            } else if (forceRefresh) {
                isLoading = true
            }

            try {
                var meUser: User? = null
                val (mobileProfile, mobileProfileInfo, userFetched) = coroutineScope {
                    val meDef = async {
                        runCatching {
                            val me = api.getMePreferMobile()
                            if (me.consumerPlanTitle != null) {
                                com.alananasss.kittytune.data.local.PlayerPreferences(getApplication())
                                    .rememberSoundCloudTier(me)
                            }
                            me
                        }.getOrNull()
                    }
                    val mobileProfileDef = async { runCatching { api.getUserProfileMobile(userId) }.getOrNull() }
                    val mobileProfileInfoDef = async { runCatching { api.getUserProfileInfoMobile(userId) }.getOrNull() }
                    val userDef = async { fetchUser(userId) }

                    meUser = meDef.await()
                    isCurrentUser = (meUser?.id == userId)
                    Triple(mobileProfileDef.await(), mobileProfileInfoDef.await(), userDef.await())
                }

                val mobileUser = (mobileProfile?.user ?: mobileProfileInfo?.user)?.toDomainUser(
                    fallback = userFetched ?: if (isCurrentUser) meUser else null,
                    preserveEditableFieldsFromFallback = false,
                )?.let { mapped ->
                    val fullDescription = mobileProfileInfo?.description
                    if (mapped.description.isNullOrBlank() && !fullDescription.isNullOrBlank()) {
                        mapped.copy(description = fullDescription)
                    } else {
                        mapped
                    }
                }

                val freshUser = when {
                    mobileUser != null -> mobileUser
                    isCurrentUser && meUser != null && (userFetched == null || (userFetched.likesCount == 0 && meUser!!.likesCount > 0)) -> meUser
                    else -> userFetched
                }

                if (freshUser != null) {
                    user = freshUser
                    socialMediaLinks.clear()
                    socialMediaLinks.addAll(
                        mobileProfileInfo?.socialMediaLinks?.collection.orEmpty().mapNotNull { it.toDomain() }
                    )
                    supportLink = mobileProfile?.supportLink?.toDomain()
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

                val mobilePopular = mobileProfile?.topTracks?.collection.orEmpty().mapNotNull { it.track?.toDomainTrack() }
                val mobileTracks = mobileProfile?.tracks?.collection.orEmpty().mapNotNull { it.track?.toDomainTrack() }
                val mobileTracksNext = mobileProfile?.tracks?.nextUrl
                val mobileRepostsPairs = mobileProfile?.reposts?.collection.orEmpty().mapNotNull { item ->
                    val track = mobilePlayableTrackOf(item) ?: return@mapNotNull null
                    track to item.caption?.trim()?.takeIf(String::isNotEmpty)
                }
                val mobilePlaylists = mobileProfile?.playlists?.collection.orEmpty().mapNotNull { it.playlist?.toDomainPlaylist() }
                val mobileAlbumsFallback = mobileProfile?.albums?.collection.orEmpty().mapNotNull { it.playlist?.toDomainPlaylist() }
                val mobileLikes = mobileProfile?.likes?.collection.orEmpty().mapNotNull(::mobilePlayableTrackOf)
                val mobileLikesNext = mobileProfile?.likes?.nextUrl

                coroutineScope {
                    val popDef = async {
                        if (mobilePopular.isNotEmpty()) {
                            mobilePopular
                        } else {
                            runCatching {
                                api.getUserTopTracksMobile(userId).collection.mapNotNull(::mobilePlayableTrackOf)
                            }.getOrDefault(emptyList()).ifEmpty {
                                try {
                                    api.getUserTopTracks(userId).collection.filterNotNull()
                                } catch (_: Exception) {
                                    emptyList()
                                }
                            }
                        }
                    }
                    val tracksDef = async {
                        if (mobileTracks.isNotEmpty()) {
                            val combined = mobileTracks.toMutableList()
                            var nextUrl = mobileTracksNext
                            var pageCount = 0
                            while (nextUrl != null && pageCount < 20) {
                                val nextPage = runCatching { api.getUserTracksMobileNextPage(nextUrl!!) }.getOrNull() ?: break
                                combined.addAll(nextPage.collection.mapNotNull { it.track?.toDomainTrack() })
                                nextUrl = nextPage.nextUrl
                                pageCount++
                            }
                            combined
                        } else {
                            fetchAllUserTracks(userId)
                        }
                    }
                    val repostsDef = async {
                        if (mobileRepostsPairs.isNotEmpty()) {
                            mobileRepostsPairs
                        } else {
                            val directMobile = runCatching {
                                api.getUserRepostsMobile(userId, limit = 50).collection.mapNotNull { item ->
                                    val track = mobilePlayableTrackOf(item) ?: return@mapNotNull null
                                    track to item.caption?.trim()?.takeIf(String::isNotEmpty)
                                }
                            }.getOrDefault(emptyList())
                            if (directMobile.isNotEmpty()) {
                                directMobile
                            } else {
                                try {
                                    api.getUserReposts(userId, limit = 50).collection
                                        .filter { it.type == "track-repost" && it.track != null }
                                        .mapNotNull { item ->
                                            val millis = item.createdAt?.let(::parseSoundCloudTime)
                                            item.track?.copy(
                                                likedAt = millis ?: item.track.likedAt,
                                                createdAt = item.createdAt ?: item.track.createdAt
                                            )?.let { it to item.caption?.trim()?.takeIf(String::isNotEmpty) }
                                        }
                                } catch (_: Exception) {
                                    emptyList()
                                }
                            }
                        }
                    }
                    // What the artist wrote with each repost, by song id: only SoundCloud's mobile API has it.
                    val captionsDef = async {
                        if (mobileRepostsPairs.any { it.second != null }) {
                            emptyMap()
                        } else {
                            runCatching {
                                api.getUserRepostCaptions(userId, limit = 50).collection.mapNotNull { item ->
                                    val id = item.targetUrn?.takeIf { it.startsWith("soundcloud:tracks:") }
                                        ?.substringAfterLast(':')?.toLongOrNull()
                                    val caption = item.caption?.trim()?.takeIf(String::isNotEmpty)
                                    if (id != null && caption != null) id to caption else null
                                }.toMap()
                            }.getOrDefault(emptyMap())
                        }
                    }

                    val commentsResponseDef = async {
                        try {
                            api.getUserComments(userId, limit = 20)
                        } catch (_: Exception) {
                            null
                        }
                    }
                    val albumsDef = async { api.loadReleaseAlbums(userId).orEmpty().ifEmpty { mobileAlbumsFallback } }
                    val playDef = async {
                        val base = if (mobilePlaylists.isNotEmpty()) {
                            mobilePlaylists
                        } else {
                            runCatching {
                                api.getUserPlaylistsMobile(userId, limit = 50).collection.mapNotNull { it.playlist?.toDomainPlaylist() }
                            }.getOrDefault(emptyList())
                        }
                        if (isCurrentUser) {
                            val own = runCatching {
                                com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository.fetcher
                                    .fetchMyPlaylistsAndReposts(api)
                                    .created
                                    .map { it.playlist }
                            }.getOrDefault(emptyList())
                            (own + base).distinctBy { it.id }
                        } else {
                            base
                        }
                    }

                    val likesDef = async {
                        val allLikes = mutableListOf<Track>()
                        if (mobileLikes.isNotEmpty()) {
                            allLikes.addAll(mobileLikes)
                            var nextUrl = mobileLikesNext
                            var safetyCount = 0
                            while (nextUrl != null && safetyCount < 10) {
                                val page = runCatching { api.getUserLikesMobileNextPage(nextUrl!!) }.getOrNull() ?: break
                                allLikes.addAll(page.collection.mapNotNull(::mobilePlayableTrackOf))
                                nextUrl = page.nextUrl
                                safetyCount++
                            }
                        } else {
                            try {
                                val firstMobile = api.getUserLikesMobile(userId, limit = 50)
                                allLikes.addAll(firstMobile.collection.mapNotNull(::mobilePlayableTrackOf))
                                var nextUrl = firstMobile.nextUrl
                                var safetyCount = 0
                                while (nextUrl != null && safetyCount < 10) {
                                    val page = api.getUserLikesMobileNextPage(nextUrl!!)
                                    allLikes.addAll(page.collection.mapNotNull(::mobilePlayableTrackOf))
                                    nextUrl = page.nextUrl
                                    safetyCount++
                                }
                            } catch (_: Exception) {
                            }
                        }
                        if (allLikes.isEmpty()) {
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
                        }
                        allLikes
                    }
                    val simDef = async {
                        val station = try {
                            com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository.fetcher
                                .fetchPlaylistResult(api, com.alananasss.kittytune.data.network.artistStationUrn(userId))
                                .playlist
                        } catch (_: Exception) {
                            null
                        }
                        if (station != null) artistStationId = station.id
                        val mobileRelated = runCatching {
                            api.getRelatedArtistsMobile(userId, limit = 12).collection
                                .map { it.toDomainUser() }
                                .filter { it.id > 0L && it.id != userId }
                                .distinctBy { it.id }
                                .take(10)
                        }.getOrDefault(emptyList())
                        if (mobileRelated.isNotEmpty()) {
                            mobileRelated
                        } else {
                            var artists = emptyList<User>()
                            try {
                                val related = api.getRelatedTracks(station?.tracks?.firstOrNull()?.id ?: 0, limit = 20)
                                artists = related.collection.mapNotNull { it.user }.filter { it.id != userId }
                                    .distinctBy { it.id }.shuffled().take(10)
                            } catch (_: Exception) {
                            }
                            artists
                        }
                    }

                    val fetchedPop = popDef.await()
                    popularTracks.clear(); popularTracks.addAll(fetchedPop)

                    val fetchedTracks = tracksDef.await()
                    allTracks.clear(); allTracks.addAll(fetchedTracks)

                    val fetchedRepostsWithCaptions = repostsDef.await()
                    val mobileCaptions = captionsDef.await()
                    repostedTracks.clear()
                    spotlight.clear()
                    repostedTracks.addAll(fetchedRepostsWithCaptions.map { it.first })
                    spotlight.addAll(mobileProfile?.spotlight?.collection.orEmpty().spotlightItems())
                    repostCaptions.clear()
                    fetchedRepostsWithCaptions.forEach { (track, caption) ->
                        if (caption != null) repostCaptions[track.id] = caption
                    }
                    repostCaptions.putAll(mobileCaptions)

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

    private fun syncCurrentUserCaches(updated: User) {
        if (isCurrentUser) {
            runCatching {
                com.alananasss.kittytune.data.local.PlayerPreferences(getApplication())
                    .setCachedAvatarUrl(updated.avatarUrl)
                com.alananasss.kittytune.data.together.Together.soundCloudAvatarUrl = updated.avatarUrl
            }
        }
        cacheCurrentProfile("sc:${updated.id}")
    }

    fun updateProfile(
        username: String,
        bio: String,
        city: String,
        countryCode: String?
    ) {
        saveProfileChanges(
            username = username,
            bio = bio,
            city = city,
            countryCode = countryCode,
        )
    }

    /**
     * Official SoundCloud mobile profile save flow (`UserInfoUpdater` in the Android APK):
     * 1. Upload or delete avatar (`POST`/`DELETE https://api-mobile.soundcloud.com/you/profile/avatar`)
     * 2. Upload or delete header (`POST`/`DELETE https://api-mobile.soundcloud.com/you/profile/header_image`)
     * 3. Update text metadata (`PUT https://api-mobile.soundcloud.com/you/profile`)
     * 4. Refresh current user (`GET https://api-mobile.soundcloud.com/me`)
     */
    fun saveProfileChanges(
        username: String,
        bio: String,
        city: String,
        countryCode: String?,
        newAvatarBitmap: Bitmap? = null,
        deleteAvatar: Boolean = false,
        newBannerBitmap: Bitmap? = null,
        deleteBanner: Boolean = false,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {},
    ) {
        val oldUser = user ?: return
        val cleanUsername = username.trim().take(EditProfileLimits.USERNAME_MAX_LENGTH)
        if (cleanUsername.isEmpty()) {
            val msg = getString(R.string.profile_error_empty_name)
            Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
            onError(msg)
            return
        }
        val cleanCity = city.trim().take(EditProfileLimits.CITY_MAX_LENGTH)
        val cleanBio = bio.take(EditProfileLimits.BIO_MAX_LENGTH)
        val cleanCountryCode = countryCode?.trim()?.uppercase(java.util.Locale.US)?.takeIf { it.length == 2 }

        viewModelScope.launch {
            isSavingProfile = true
            try {
                val refreshedMe = withContext(Dispatchers.IO) {
                    when {
                        deleteAvatar -> {
                            val res = api.deleteAvatar()
                            if (!res.isSuccessful) {
                                throw Exception("Avatar delete failed: ${res.code()} - ${res.errorBody()?.string().orEmpty()}")
                            }
                        }
                        newAvatarBitmap != null -> {
                            val out = ByteArrayOutputStream()
                            newAvatarBitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                            val base64String = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                            val res = api.updateAvatar(AvatarUpdateRequest(imageData = base64String))
                            if (!res.isSuccessful) {
                                throw Exception("Avatar upload failed: ${res.code()} - ${res.errorBody()?.string().orEmpty()}")
                            }
                        }
                    }

                    when {
                        deleteBanner -> {
                            val res = api.deleteBanner()
                            if (!res.isSuccessful) {
                                throw Exception("Banner delete failed: ${res.code()} - ${res.errorBody()?.string().orEmpty()}")
                            }
                        }
                        newBannerBitmap != null -> {
                            val out = ByteArrayOutputStream()
                            newBannerBitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                            val base64String = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                            val res = api.updateBanner(BannerUploadRequest(imageData = base64String))
                            if (!res.isSuccessful) {
                                throw Exception("Banner upload failed: ${res.code()} - ${res.errorBody()?.string().orEmpty()}")
                            }
                        }
                    }

                    val request = MobileUpdateProfileRequest(
                        username = cleanUsername,
                        city = cleanCity,
                        description = cleanBio,
                        countryCode = cleanCountryCode,
                    )
                    val updatedMobile = api.updateProfileMobile(request)
                    val updatedDomain = updatedMobile.toDomainUser(
                        fallback = oldUser,
                        preserveEditableFieldsFromFallback = false,
                    )
                    if (newAvatarBitmap != null || deleteAvatar || newBannerBitmap != null || deleteBanner) {
                        runCatching {
                            api.getMePreferMobile(
                                fallback = updatedDomain,
                                preserveEditableFieldsFromFallback = false,
                            )
                        }.getOrDefault(updatedDomain)
                    } else {
                        updatedDomain
                    }
                }

                user = refreshedMe
                syncCurrentUserCaches(refreshedMe)
                Toast.makeText(getApplication(), getString(R.string.profile_update_success), Toast.LENGTH_SHORT).show()
                onSuccess()
            } catch (e: Exception) {
                e.printStackTrace()
                user = oldUser
                val err = getString(R.string.profile_update_error, e.message ?: "")
                Toast.makeText(getApplication(), err, Toast.LENGTH_LONG).show()
                onError(err)
            } finally {
                isSavingProfile = false
            }
        }
    }

    fun updateAvatarFromBitmap(context: Context, bitmap: Bitmap) {
        viewModelScope.launch {
            isLoading = true
            try {
                val updatedUser = withContext(Dispatchers.IO) {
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

                    api.getMePreferMobile(fallback = user)
                }
                user = updatedUser
                syncCurrentUserCaches(updatedUser)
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
                val updatedUser = withContext(Dispatchers.IO) {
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

                    api.getMePreferMobile(fallback = user)
                }
                user = updatedUser
                syncCurrentUserCaches(updatedUser)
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
                val updatedUser = withContext(Dispatchers.IO) {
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

                    api.getMePreferMobile(fallback = user)
                }
                user = updatedUser
                syncCurrentUserCaches(updatedUser)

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
                val updatedUser = withContext(Dispatchers.IO) {
                    val response = api.deleteAvatar()

                    if (!response.isSuccessful) {
                        val errorBody = response.errorBody()?.string()
                        throw Exception("Avatar delete failed: ${response.code()} - $errorBody")
                    }

                    api.getMePreferMobile(fallback = user)
                }
                user = updatedUser
                syncCurrentUserCaches(updatedUser)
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
                val updatedUser = withContext(Dispatchers.IO) {
                    val response = api.deleteBanner()
                    if (!response.isSuccessful) return@withContext null
                    api.getMePreferMobile(fallback = user)
                }
                if (updatedUser != null) {
                    user = updatedUser
                    syncCurrentUserCaches(updatedUser)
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
                val updatedUser = withContext(Dispatchers.IO) {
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

                    api.getMePreferMobile(fallback = user)
                }
                user = updatedUser
                syncCurrentUserCaches(updatedUser)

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
