    package com.alananasss.kittytune.ui.home

    import android.app.Application
    import android.content.Context
    import androidx.compose.runtime.getValue
    import androidx.compose.runtime.mutableStateListOf
    import androidx.compose.runtime.mutableStateOf
    import androidx.compose.runtime.setValue
    import androidx.lifecycle.AndroidViewModel
    import androidx.lifecycle.viewModelScope
    import com.alananasss.kittytune.R
    import com.alananasss.kittytune.data.GenreData
    import com.alananasss.kittytune.data.HistoryRepository
    import com.alananasss.kittytune.data.local.HistoryItem
    import com.alananasss.kittytune.data.LikeRepository
    import com.alananasss.kittytune.data.ListeningStatsRepository
    import com.alananasss.kittytune.data.SearchCategory
    import com.alananasss.kittytune.data.TokenManager
    import com.alananasss.kittytune.data.search.ProviderLinks
    import com.alananasss.kittytune.data.search.TrackVerification
    import com.alananasss.kittytune.data.search.TrackVerifier
    import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.fetchUserAlbumsPageMobile
import com.alananasss.kittytune.data.network.getMePreferMobile
import com.alananasss.kittytune.data.network.getPlaylistsPageMobile
import com.alananasss.kittytune.data.network.searchAlbumsPageMobile
import com.alananasss.kittytune.data.network.searchPlaylistsPageMobile
import com.alananasss.kittytune.data.network.fetchTrackByIdMobile
    import com.alananasss.kittytune.domain.Playlist
    import com.alananasss.kittytune.domain.SafeTrackListAdapter
    import com.alananasss.kittytune.domain.SafePlaylistListAdapter
    import com.alananasss.kittytune.domain.SafeUserListAdapter
    import com.alananasss.kittytune.domain.Track
    import com.alananasss.kittytune.domain.TrackPublisherMetadata
    import com.alananasss.kittytune.domain.User
    import com.alananasss.kittytune.data.BlockManager
    import com.alananasss.kittytune.data.SessionManager
    import com.google.gson.Gson
    import com.google.gson.annotations.JsonAdapter
    import com.google.gson.annotations.SerializedName
    import kotlinx.coroutines.Dispatchers
    import kotlinx.coroutines.flow.MutableSharedFlow
    import kotlinx.coroutines.flow.asSharedFlow
    import kotlinx.coroutines.currentCoroutineContext
    import kotlinx.coroutines.ensureActive
    import kotlinx.coroutines.Job
    import kotlinx.coroutines.async
    import kotlinx.coroutines.coroutineScope
    import kotlinx.coroutines.delay
    import com.alananasss.kittytune.data.DownloadManager
    import com.alananasss.kittytune.data.spotify.SpotifyRepository
import com.alananasss.kittytune.ui.profile.ArtistRelease
import com.alananasss.kittytune.ui.profile.forShelf
import com.alananasss.kittytune.ui.profile.fetchReleaseData
import com.alananasss.kittytune.ui.profile.loadReleaseAlbums
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
    import com.zionhuang.innertube.YouTube
    import com.zionhuang.innertube.models.SongItem
    import okhttp3.OkHttpClient
    import okhttp3.Request
    import java.net.URLDecoder
    import java.util.Locale
    import java.util.regex.Pattern
    import androidx.compose.material.icons.Icons
    import androidx.compose.material.icons.rounded.*
    import androidx.compose.ui.graphics.vector.ImageVector
    import kotlinx.coroutines.awaitAll
    import com.zionhuang.innertube.models.WatchEndpoint
    import com.alananasss.kittytune.utils.NetworkUtils
    import com.alananasss.kittytune.data.ArtistProfileCache
    import com.alananasss.kittytune.data.local.AppDatabase
    import com.alananasss.kittytune.data.local.LocalPlaylist
    import com.alananasss.kittytune.data.local.LocalTrack
    import com.alananasss.kittytune.data.local.LocalArtist
    import com.alananasss.kittytune.data.local.toTrack
    import kotlinx.coroutines.flow.firstOrNull

    data class HomeSection(
        val title: String,
        val subtitle: String? = null,
        val content: List<Any>,
        val type: SectionType,
        val id: String? = null,
        /** SoundCloud's id for the section, when it is one of theirs; also what a genre chip replaces. */
        val urn: String? = null,
        /** How SoundCloud draws it. Null for the sections this app builds itself, drawn by [type]. */
        val layout: HomeLayout? = null,
        /** One per item of [content], in the same order: "Based on …", who reposted it, why it is picked. */
        val notes: List<HomeItemNote?>? = null,
        /** The genre chips over a content wall. */
        val filters: List<HomeFilter>? = null,
        val promo: HomePromo? = null,
        /** Rows per column of a content wall, rows of a shortcut grid. */
        val rows: Int? = null,
        val columns: Int? = null,
        /** The extra tile of the shortcut grid ("Your likes"). */
        val action: HomeLink? = null,
    ) {
        /** Unique on one page, unlike the title: two shelves can share a name. */
        val key: String get() = urn ?: id ?: "own:$title"
    }

    enum class SectionType {
        TRACKS_ROW, ARTISTS_ROW, STATIONS_ROW, DISCOVERY_ROW, HIGHLIGHT_ROW, ARTIST_UPDATES_ROW,
        REPOSTS_ROW
    }

    /** The section kinds of SoundCloud's GraphQL home ([com.alananasss.kittytune.data.sections.HomeSdui]). */
    enum class HomeLayout { CAROUSEL, CONTENT_WALL, PAIR, SPOTLIGHT, REPOSTS, UPDATES, PROMO, SHORTCUTS, LIST_PREVIEW }

    data class HomeItemNote(
        val text: String? = null,
        val actor: User? = null,
        val image: String? = null,
        val date: String? = null,
        /** For a repost: its own name, that of what was reposted, and the emoji left on it. */
        val repostUrn: String? = null,
        val repostOf: String? = null,
        val reactions: Map<String, Int>? = null,
        val myReactions: List<String>? = null,
    )

    data class HomeFilter(val caption: String, val selected: Boolean, val params: String, val color: String?)

    data class HomePromo(
        val headerImage: String?,
        val headerText: String?,
        val description: String?,
        val mainImage: String?,
        val background: String?,
        val hasMain: Boolean,
    )

    data class HomeLink(val caption: String?, val url: String?, val icon: String?)

    data class HomeCacheData(
        @SerializedName("user") val user: User?,
        @SerializedName("sections") val sections: List<HomeSectionCache>
    )

    /** Every field past [id] is nullable: Gson leaves what an older cache lacks as null, whatever Kotlin says. */
    data class HomeSectionCache(
        @SerializedName("title") val title: String,
        @SerializedName("subtitle") val subtitle: String?,
        @SerializedName("type") val type: SectionType,
        @SerializedName("tracks") @JsonAdapter(SafeTrackListAdapter::class) val tracks: List<Track> = emptyList(),
        @SerializedName("playlists") @JsonAdapter(SafePlaylistListAdapter::class) val playlists: List<Playlist> = emptyList(),
        @SerializedName("users") @JsonAdapter(SafeUserListAdapter::class) val users: List<User> = emptyList(),
        @SerializedName("reposts") val reposts: List<com.alananasss.kittytune.domain.CaptionedRepostItem> = emptyList(),
        @SerializedName("id") val id: String? = null,
        @SerializedName("urn") val urn: String? = null,
        @SerializedName("layout") val layout: HomeLayout? = null,
        @SerializedName("notes") val notes: List<HomeItemNote?>? = null,
        @SerializedName("filters") val filters: List<HomeFilter>? = null,
        @SerializedName("promo") val promo: HomePromo? = null,
        @SerializedName("rows") val rows: Int? = null,
        @SerializedName("columns") val columns: Int? = null,
        @SerializedName("action") val action: HomeLink? = null,
        /** The content's kinds in order ("TPU…"), so a mixed shelf comes back in its own order. */
        @SerializedName("order") val order: String? = null,
    )

    enum class SearchFilter {
        ALL, TRACKS, ARTISTS, PLAYLISTS
    }

    enum class SearchSource {
        SOUNDCLOUD, YOUTUBE, SPOTIFY, VK, DEEZER, TIDAL, QOBUZ
    }

    class HomeViewModel(application: Application) : AndroidViewModel(application) {
        companion object {
            private val YOUTUBE_PATTERN = Pattern.compile("(?<=watch\\?v=|/videos/|embed/|youtu.be/|/v/|/e/|watch\\?v%3D|watch\\?feature=player_embedded&v=|%2Fvideos%2F|embed%\\u200C\\u200B2F|youtu.be%2F|%2Fv%2F)[^#&?\\n]*")

            private const val WARMED_RESULTS = 2
            private const val WARM_AFTER_IDLE_MS = 700L
        }
        private val api = RetrofitClient.create(application)
        private val prefs = application.getSharedPreferences("home_cache", Context.MODE_PRIVATE)
        private val gson = com.alananasss.kittytune.utils.AppUtils.gson
        private val tokenManager = TokenManager(application)

        private val _navigateTo = MutableSharedFlow<String>()
        val navigateTo = _navigateTo.asSharedFlow()

        private val _playTrack = MutableSharedFlow<Track>()
        val playTrack = _playTrack.asSharedFlow()

        private fun getString(resId: Int): String = com.alananasss.kittytune.utils.LocaleUtils.updateBaseContextLocale(getApplication()).getString(resId)
        private fun getString(resId: Int, vararg args: Any): String = com.alananasss.kittytune.utils.LocaleUtils.updateBaseContextLocale(getApplication()).getString(resId, *args)

        private val playerPrefs = com.alananasss.kittytune.data.local.PlayerPreferences(application)

        var userProfile by mutableStateOf<User?>(null)

        val homeSections = mutableStateListOf<HomeSection>()

        internal var artistReleases by mutableStateOf<List<ArtistRelease>>(emptyList())
            private set
        private val releaseRefresh = MutableStateFlow(0)
        private val streamReleasesSignal = MutableSharedFlow<List<com.alananasss.kittytune.domain.StreamItem>>(extraBufferCapacity = 4)
        private val releasesMutex = kotlinx.coroutines.sync.Mutex()
        private val releasesByTarget = mutableMapOf<String, ArtistReleasesCache.Entry>()
        @Volatile
        private var currentSoundCloudArtistIds: Set<Long> = emptySet()
        val historyFlow = HistoryRepository.getHistory()

        var isSearching by mutableStateOf(false)
        var searchQuery by mutableStateOf("")
        var activeFilter by mutableStateOf(
            if (playerPrefs.getRememberSearchFilter()) {
                try {
                    SearchFilter.valueOf(playerPrefs.getLastSearchFilter())
                } catch (_: Exception) {
                    SearchFilter.ALL
                }
            } else {
                SearchFilter.ALL
            }
        )
        var isSearchLoading by mutableStateOf(false)
        var activeSearchSource by mutableStateOf(SearchSource.SOUNDCLOUD)

        var isLoading by mutableStateOf(true)
        var isRefreshing by mutableStateOf(false)
        var isOfflineMode by mutableStateOf(!NetworkUtils.isInternetAvailable(application))

        val searchResultsTracks = mutableStateListOf<Track>()
        val searchResultsArtists = mutableStateListOf<User>()
        val searchResultsAlbums = mutableStateListOf<Playlist>()
        val searchResultsPlaylists = mutableStateListOf<Playlist>()
        val searchResultsYoutube = mutableStateListOf<Track>()
        val searchResultsYoutubeAlbums = mutableStateListOf<Playlist>()
        val searchResultsYoutubePlaylists = mutableStateListOf<Playlist>()
        val searchResultsYoutubeArtists = mutableStateListOf<User>()
        val searchResultsSpotify = mutableStateListOf<Track>()
        val searchResultsSpotifyAlbums = mutableStateListOf<com.alananasss.kittytune.data.spotify.SpotifyAlbum>()
        val searchResultsSpotifyPlaylists = mutableStateListOf<com.alananasss.kittytune.data.spotify.SpotifyPlaylist>()
        val searchResultsSpotifyArtists = mutableStateListOf<com.alananasss.kittytune.data.spotify.SpotifyArtist>()
        val searchResultsSpotifyTopUris = mutableStateListOf<String>()
        val searchResultsVk = mutableStateListOf<Track>()

        val searchResultsDeezerTracks = mutableStateListOf<Track>()
        val searchResultsDeezerAlbums = mutableStateListOf<Playlist>()
        val searchResultsDeezerPlaylists = mutableStateListOf<Playlist>()
        val searchResultsDeezerArtists = mutableStateListOf<User>()

        val searchResultsTidalTracks = mutableStateListOf<Track>()
        val searchResultsTidalAlbums = mutableStateListOf<Playlist>()
        val searchResultsTidalPlaylists = mutableStateListOf<Playlist>()
        val searchResultsTidalArtists = mutableStateListOf<User>()

        val searchResultsQobuzTracks = mutableStateListOf<Track>()
        val searchResultsQobuzAlbums = mutableStateListOf<Playlist>()
        val searchResultsQobuzPlaylists = mutableStateListOf<Playlist>()
        val searchResultsQobuzArtists = mutableStateListOf<User>()

        private var tracksNextUrl: String? = null
        private var artistsNextUrl: String? = null
        private var albumsNextUrl: String? = null
        private var playlistsNextUrl: String? = null
        private var vkSearchFetchedCount = 0
        var isSearchLoadingMore by mutableStateOf(false)

        /**
         * Master switch for the Verified filter, set from Settings. Off by default: the
         * comparison needs extra network calls, so it stays out of search unless asked for.
         * When enabled the filter is on by default in search; the small search-bar button is a
         * per-search override.
         */
        var verifiedFilterEnabled by mutableStateOf(playerPrefs.getVerifiedFilterEnabled())
            private set

        /** Whether the current search is applying the Verified filter. */
        var verifiedOnly by mutableStateOf(verifiedFilterEnabled)
            private set

        /** Source-scoped identity of the rows the verifier could fully confirm. */
        var verifiedTrackKeys by mutableStateOf<Set<String>>(emptySet())
            private set

        var trackVerificationStatus by mutableStateOf(TrackVerification.Status.IDLE)
            private set

        /** The last YouTube search failed (refused, offline...): not the same thing as finding nothing. */
        var youtubeSearchFailed by mutableStateOf(false)
            private set
        var searchCorrectedQuery by mutableStateOf<String?>(null)
        /** What is proposed between the field and the results while words are being typed. */
        internal val suggester = com.alananasss.kittytune.data.search.SearchSuggester(
            scope = viewModelScope,
            loadIndex = { com.alananasss.kittytune.data.search.SearchLibrary.load(getApplication<Application>(), api, signedInToken()) },
            // Guests get them too: SoundCloud only wants its own app's client id for these.
            propose = { words -> if (isOfflineMode) emptyList() else api.autocomplete(words).collection.orEmpty().mapNotNull { it.query } },
        )

        private fun signedInToken(): String? =
            tokenManager.getAccessToken()?.takeIf { it.isNotEmpty() && !tokenManager.isGuestMode() && !isOfflineMode }

        val recentSearches = mutableStateListOf<String>()
        val recentVisits = com.alananasss.kittytune.data.search.RecentVisits.visits

        private fun recordSearch(query: String) {
            // Pause search history: nothing is written while the setting is on.
            if (playerPrefs.getPauseSearchHistory()) return
            viewModelScope.launch { com.alananasss.kittytune.data.RecentSearchRepository.record(query) }
        }

        fun forgetSearch(query: String) {
            viewModelScope.launch { com.alananasss.kittytune.data.RecentSearchRepository.forget(query) }
        }

        fun clearRecentSearches() {
            viewModelScope.launch { com.alananasss.kittytune.data.RecentSearchRepository.clear() }
            com.alananasss.kittytune.data.search.RecentVisits.clear()
        }

        fun forgetVisit(visit: com.alananasss.kittytune.data.search.RecentVisits.Visit) =
            com.alananasss.kittytune.data.search.RecentVisits.forget(visit)

        private fun noteOpened(visit: com.alananasss.kittytune.data.search.RecentVisits.Visit) {
            // "Don't record search history" must stop EVERYTHING from landing in the recent
            // searches: queries, artists, tracks and playlists alike.
            if (playerPrefs.getPauseSearchHistory()) return
            com.alananasss.kittytune.data.search.RecentVisits.record(visit)
            searchQuery.trim().takeIf { it.isNotEmpty() }?.let(::forgetSearch)
        }

        fun noteOpenedArtist(user: User) {
            if (playerPrefs.getPauseSearchHistory()) return
            com.alananasss.kittytune.data.search.SearchPicks.record(searchQuery, user.id)
            com.alananasss.kittytune.data.search.SearchPicks.recordKey(
                searchQuery,
                com.alananasss.kittytune.domain.TopResultRanker.pickKeyForArtist(user),
            )
            noteOpened(
                com.alananasss.kittytune.data.search.RecentVisits.Visit(
                    kind = com.alananasss.kittytune.data.search.RecentVisits.Kind.ARTIST,
                    key = user.profileNavId,
                    title = user.username.orEmpty(),
                    subtitle = null,
                    imageUrl = user.avatarUrl,
                    destination = user.profileNavId,
                    track = null,
                    isVerified = user.verified,
                    at = System.currentTimeMillis(),
                )
            )
        }

        fun noteOpenedTrack(track: Track) {
            if (!playerPrefs.getPauseSearchHistory()) {
                com.alananasss.kittytune.data.search.SearchPicks.recordKey(
                    searchQuery,
                    com.alananasss.kittytune.domain.TopResultRanker.pickKeyForTrack(track),
                )
            }
            noteOpened(
                com.alananasss.kittytune.data.search.RecentVisits.Visit(
                    kind = com.alananasss.kittytune.data.search.RecentVisits.Kind.TRACK,
                    key = track.id.toString(),
                    title = track.title.orEmpty(),
                    subtitle = track.displayArtist.ifBlank { track.user?.username.orEmpty() },
                    imageUrl = track.fullResArtwork,
                    destination = null,
                    track = track.copy(description = null, tagList = null, caption = null, waveformUrl = null, media = null),
                    isVerified = track.user?.verified == true,
                    at = System.currentTimeMillis(),
                )
            )
        }

        fun noteOpenedPlaylist(playlist: Playlist, destination: String) {
            if (!playerPrefs.getPauseSearchHistory()) {
                com.alananasss.kittytune.data.search.SearchPicks.recordKey(
                    searchQuery,
                    com.alananasss.kittytune.domain.TopResultRanker.pickKeyForPlaylist(playlist),
                )
            }
            noteOpened(
                com.alananasss.kittytune.data.search.RecentVisits.Visit(
                    kind = com.alananasss.kittytune.data.search.RecentVisits.Kind.PLAYLIST,
                    key = destination,
                    title = playlist.title.orEmpty(),
                    subtitle = playlist.user?.username,
                    imageUrl = playlist.artworkUrl ?: playlist.calculatedArtworkUrl,
                    destination = destination,
                    track = null,
                    isVerified = false,
                    at = System.currentTimeMillis(),
                )
            )
        }

        fun runRecentSearch(query: String) {
            suggester.close()
            searchQuery = query
            searchPageJob?.cancel()
            searchJob?.cancel()
            searchJob = viewModelScope.launch { performSearch(query) }
        }

        private var searchJob: Job? = null
        private var categoriesJob: Job? = null
        val personalizedCategories = mutableStateListOf<SearchCategory>()

        // Both lists are pure functions of the locale, but each read used to pay a full
        // [LocaleUtils.updateBaseContextLocale] - a Configuration copy plus a new Context -
        // and ~25 resource lookups, on every recomposition of the home screen that shows them.
        private var categoriesLocaleTag: String? = null
        private var cachedMoodCategories: List<SearchCategory> = emptyList()
        private var cachedGenreCategories: List<SearchCategory> = emptyList()
        private var cachedVisualCategories: List<SearchCategory> = emptyList()
        private var dynamicVisualCategories: List<SearchCategory>? = null

        fun loadSearchLandingCategories() {
            if (categoriesJob?.isActive == true) return
            categoriesJob = viewModelScope.launch {
                try {
                    val app = getApplication<android.app.Application>()
                    val hasAuth = !tokenManager.getAccessToken().isNullOrEmpty() ||
                            !SessionManager.harvestStoredSession(app).isNullOrEmpty()
                    if (hasAuth && !tokenManager.isGuestMode()) {
                        val landingJson = api.getSearchLandingPage()
                        val parsed = GenreData.parseSduiLandingCategories(landingJson, app)
                        if (parsed.isNotEmpty()) {
                            dynamicVisualCategories = parsed
                            cachedVisualCategories = parsed
                        }
                    }
                } catch (e: Exception) {
                    // Fallback to static official visual categories
                }
            }
        }

        private fun refreshCategoriesIfLocaleChanged() {
            val app = getApplication<android.app.Application>()
            val tag = com.alananasss.kittytune.utils.LocaleUtils.getLocale(app).toLanguageTag()
            if (tag == categoriesLocaleTag && cachedGenreCategories.isNotEmpty()) return
            val localized = com.alananasss.kittytune.utils.LocaleUtils.updateBaseContextLocale(app)
            categoriesLocaleTag = tag
            cachedMoodCategories = GenreData.getMoods(localized)
            cachedGenreCategories = GenreData.getGenres(localized)
            if (dynamicVisualCategories.isNullOrEmpty()) {
                cachedVisualCategories = GenreData.getVisualCategories(localized)
            }
        }

        val moodCategories: List<SearchCategory>
            get() {
                refreshCategoriesIfLocaleChanged()
                return cachedMoodCategories
            }
        val genreCategories: List<SearchCategory>
            get() {
                refreshCategoriesIfLocaleChanged()
                return cachedGenreCategories
            }
        val visualCategories: List<SearchCategory>
            get() {
                refreshCategoriesIfLocaleChanged()
                return dynamicVisualCategories ?: cachedVisualCategories
            }

        init {
            ArtistReleasesCache.init(application)
            observeArtistReleases()
            viewModelScope.launch {
                playerPrefs.verifiedFilterEnabledFlow().collect { enabled ->
                    val changed = verifiedFilterEnabled != enabled
                    verifiedFilterEnabled = enabled
                    if (!enabled) {
                        verifiedOnly = false
                        verifiedTrackKeys = emptySet()
                        trackVerificationStatus = TrackVerification.Status.IDLE
                    } else if (changed) {
                        verifiedOnly = true
                    }
                    if (changed && searchQuery.isNotBlank()) {
                        searchPageJob?.cancel()
            searchJob?.cancel()
                        searchJob = viewModelScope.launch { performSearch(searchQuery) }
                    }
                }
            }
            viewModelScope.launch { loadFromCache() }
            loadSearchLandingCategories()
            if (isOfflineMode) {
                isLoading = false
            }
            viewModelScope.launch {
                com.alananasss.kittytune.data.RecentSearchRepository.recent().collect { terms ->
                    recentSearches.clear()
                    recentSearches.addAll(terms)
                }
            }

            viewModelScope.launch {
                SessionManager.isClientIdValid.collect { isReady ->
                    if (isReady && !isOfflineMode) {
                        loadData()
                    }
                }
            }
            viewModelScope.launch {
                LikeRepository.likedTracks.map { tracks ->
                    tracks.take(20).map { Triple(it.id, it.genre, it.tagList) }
                }.distinctUntilChanged().collectLatest { tags ->
                    generatePersonalizedCategories(if (tags.size < 5) tags.distinctBy { it.first } else tags)
                }
            }
            viewModelScope.launch {
                com.alananasss.kittytune.data.BlockManager.blockedTrackIdsFlow.collect { blockedIds ->
                    if (blockedIds.isNotEmpty()) {
                        searchResultsTracks.removeAll { it.id in blockedIds }
                        searchResultsYoutube.removeAll { it.id in blockedIds }
                        searchResultsVk.removeAll { it.id in blockedIds }
                        searchResultsSpotify.removeAll { it.id in blockedIds }
                        searchResultsDeezerTracks.removeAll { it.id in blockedIds }
                        searchResultsTidalTracks.removeAll { it.id in blockedIds }
                        searchResultsQobuzTracks.removeAll { it.id in blockedIds }
                    }
                }
            }
            viewModelScope.launch {
                com.alananasss.kittytune.data.BlockManager.blockedArtistIdsFlow.collect { blockedArtists ->
                    if (blockedArtists.isNotEmpty()) {
                        searchResultsTracks.removeAll { it.user?.id in blockedArtists }
                        searchResultsArtists.removeAll { it.id in blockedArtists }
                        searchResultsYoutube.removeAll { it.user?.id in blockedArtists }
                        searchResultsVk.removeAll { it.user?.id in blockedArtists }
                        searchResultsSpotify.removeAll { it.user?.id in blockedArtists }
                        searchResultsDeezerTracks.removeAll { it.user?.id in blockedArtists }
                        searchResultsTidalTracks.removeAll { it.user?.id in blockedArtists }
                        searchResultsQobuzTracks.removeAll { it.user?.id in blockedArtists }
                    }
                }
            }
        }

        fun onSearchQueryChanged(query: String) {
            suggester.close()
            searchQuery = query
            searchPageJob?.cancel()
            searchJob?.cancel()

            val trimmed = query.trim()

            val togetherCode = com.alananasss.kittytune.data.together.TogetherLinks.extractCode(trimmed, allowRawCode = false)
            if (togetherCode != null) {
                viewModelScope.launch { _navigateTo.emit("together_invite/$togetherCode") }
                return
            }

            val isSoundCloudUrl = trimmed.contains("soundcloud.com") || trimmed.startsWith("soundcloud:") ||
                com.alananasss.kittytune.data.sharing.ShareLinks.isSoundCloudLink(trimmed)
            val isSpotifyUrl = trimmed.contains("open.spotify.com") || trimmed.contains("spotify.link") ||
                    trimmed.startsWith("spotify:") || trimmed.startsWith("spotify_") || trimmed.startsWith("station_spotify:")
            val isYoutubeUrl = trimmed.contains("youtube.com") || trimmed.contains("youtu.be") || trimmed.startsWith("yt_radio:")
            val isProviderUrl = ProviderLinks.looksLikeProviderUrl(trimmed)

            if (isSoundCloudUrl) {
                handleSoundCloudUrl(trimmed)
            } else if (isSpotifyUrl) {
                handleSpotifyUrl(trimmed)
            } else if (isYoutubeUrl) {
                handleYoutubeUrl(trimmed)
            } else if (isProviderUrl) {
                handleProviderUrl(trimmed)
            } else {
                suggester.typed(trimmed)
                if (trimmed.isBlank()) {
                    clearSearchResults()
                    return
                }
                searchJob = viewModelScope.launch {
                    delay(500)
                    performSearch(trimmed)
                }
            }
        }

        fun refreshData(forceReleases: Boolean = false) {
            if (isRefreshing) return

            // Network check before loading
            if (!NetworkUtils.isInternetAvailable(getApplication())) {
                isOfflineMode = true
                isRefreshing = false
                if (homeSections.isEmpty()) {
                    viewModelScope.launch {
                        loadFromCache()
                        if (homeSections.isEmpty()) {
                            loadOfflineFallbackSections()
                        }
                    }
                }
                return
            }

            isOfflineMode = false

            if (forceReleases) releaseRefresh.update { it + 1 }
            viewModelScope.launch {
                isRefreshing = true
                val token = tokenManager.getAccessToken()
                if (token.isNullOrEmpty()) loadGuestData() else loadAuthenticatedData()
                isRefreshing = false
            }
        }

        private suspend fun unshortenUrl(shortUrl: String): String = withContext(Dispatchers.IO) {
            try {
                // The shared client already follows redirects; the response is closed so its pooled
                // connection goes back instead of leaking. Only the request metadata is read here,
                // so the body was never consumed and the socket was never released.
                val client = com.alananasss.kittytune.data.network.ProxyManager.getOkHttpClient()
                val request = Request.Builder().url(shortUrl).head().build()
                client.newCall(request).execute().use { response -> response.request.url.toString() }
            } catch (e: Exception) {
                shortUrl
            }
        }

        private fun handleSoundCloudUrl(url: String) {
            isSearchLoading = true
            clearSearchResults()
            viewModelScope.launch {
                try {
                    // on.soundcloud.com and the old soundcloud.app.goo.gl links stand for a long link,
                    // expanded through shrinklink like the official app's LinkResolver.
                    var processedUrl = com.alananasss.kittytune.data.sharing.ShareLinks.expand(url)
                    if (processedUrl == url && url.contains("on.soundcloud.com")) {
                        processedUrl = unshortenUrl(url)
                    }
                    // m.soundcloud.com and www. pages are the same items as soundcloud.com.
                    processedUrl = processedUrl.replace(Regex("""^(https?://)(m\.|www\.)soundcloud\.com""", RegexOption.IGNORE_CASE), "$1soundcloud.com")
                    val sharedUrl = processedUrl
                    val decodedUrl = try { URLDecoder.decode(processedUrl, "UTF-8") } catch (e: Exception) { processedUrl }
                    val stationTrackRegex = Regex("track-stations:(\\d+)")
                    val stationArtistRegex = Regex("artist-stations:(\\d+)")
                    val scTrackUriRegex = Regex("soundcloud:tracks:(\\d+)")
                    val scPlaylistUriRegex = Regex("soundcloud:playlists:(\\d+)")
                    val scUserUriRegex = Regex("soundcloud:users:(\\d+)")

                    stationTrackRegex.find(decodedUrl)?.groupValues?.get(1)?.let { id ->
                        _navigateTo.emit("station:$id"); clearSearch(); isSearchLoading = false; return@launch
                    }
                    stationArtistRegex.find(decodedUrl)?.groupValues?.get(1)?.let { id ->
                        _navigateTo.emit("station_artist:$id"); clearSearch(); isSearchLoading = false; return@launch
                    }
                    scTrackUriRegex.find(decodedUrl)?.groupValues?.get(1)?.toLongOrNull()?.let { trackId ->
                        val track = withContext(Dispatchers.IO) {
                            try { api.fetchTrackByIdMobile(trackId) } catch (e: Exception) { null }
                        }
                        if (track != null) {
                            _playTrack.emit(track); clearSearch(); isSearchLoading = false; return@launch
                        }
                    }
                    scPlaylistUriRegex.find(decodedUrl)?.groupValues?.get(1)?.let { plId ->
                        plId.toLongOrNull()?.let { id ->
                            com.alananasss.kittytune.data.network.PlaylistSecretTokenStore.rememberFromUrl(id, decodedUrl)
                        }
                        _navigateTo.emit("playlist_detail/$plId"); clearSearch(); isSearchLoading = false; return@launch
                    }
                    scUserUriRegex.find(decodedUrl)?.groupValues?.get(1)?.let { userId ->
                        _navigateTo.emit("profile/$userId"); clearSearch(); isSearchLoading = false; return@launch
                    }

                    val urlSecretToken = com.alananasss.kittytune.data.network.PlaylistSecretTokenStore.extractFromUrl(decodedUrl)
                    val cleanUrl = com.alananasss.kittytune.data.network.PlaylistSecretTokenStore.sanitizeResolveUrl(decodedUrl)
                    val resolvedObject = api.resolveUrl(cleanUrl)
                    val kind = resolvedObject.get("kind")?.asString ?: ""
                    when (kind) {
                        "track" -> {
                            val track = gson.fromJson(resolvedObject, Track::class.java); _playTrack.emit(track); clearSearch()
                            com.alananasss.kittytune.ui.share.SharedByNotice.announce(sharedUrl, com.alananasss.kittytune.data.sharing.ShareLinks.Kind.TRACK)
                        }
                        "playlist", "album" -> {
                            com.alananasss.kittytune.ui.share.SharedByNotice.announce(sharedUrl, com.alananasss.kittytune.data.sharing.ShareLinks.Kind.PLAYLIST)
                            val playlist = gson.fromJson(resolvedObject, Playlist::class.java)
                            com.alananasss.kittytune.data.network.PlaylistSecretTokenStore.remember(playlist.id, playlist.secretToken ?: urlSecretToken)
                            com.alananasss.kittytune.data.network.PlaylistSecretTokenStore.rememberFromPlaylist(playlist)
                            _navigateTo.emit("playlist_detail/${playlist.id}")
                        }
                        "user" -> {
                            com.alananasss.kittytune.ui.share.SharedByNotice.announce(sharedUrl, com.alananasss.kittytune.data.sharing.ShareLinks.Kind.USER)
                            val user = gson.fromJson(resolvedObject, User::class.java); _navigateTo.emit("profile/${user.id}")
                        }
                        "system-playlist" -> {
                            val uri = resolvedObject.get("uri")?.asString ?: ""
                            val trackStationId = stationTrackRegex.find(uri)?.groupValues?.get(1)
                            val artistStationId = stationArtistRegex.find(uri)?.groupValues?.get(1)
                            if (trackStationId != null) {
                                _navigateTo.emit("station:$trackStationId"); clearSearch()
                            } else if (artistStationId != null) {
                                _navigateTo.emit("station_artist:$artistStationId"); clearSearch()
                            } else {
                                performSearch(url)
                            }
                        }
                        else -> performSearch(url)
                    }
                } catch (e: Exception) {
                    e.printStackTrace(); performSearch(url)
                }
            }
        }

        /**
         * Pasted Qobuz/Tidal/Deezer links point at an exact object. Resolve the id
         * instead of sending the URL through text search, which is what made a
         * pasted link return an arbitrary page of songs.
         *
         * When the link cannot be resolved the search stays empty on purpose: a
         * provider link is not a title, so searching for its text would only
         * produce something unrelated.
         */
        private fun handleProviderUrl(url: String) {
            isSearchLoading = true
            clearSearchResults()
            viewModelScope.launch {
                try {
                    var processedUrl = url
                    var link = ProviderLinks.parse(processedUrl)
                    if (link == null && ProviderLinks.isShortLink(processedUrl)) {
                        processedUrl = unshortenUrl(processedUrl)
                        link = ProviderLinks.parse(processedUrl)
                    }
                    if (link == null) return@launch

                    when (link.kind) {
                        ProviderLinks.Kind.TRACK -> {
                            val track = withContext(Dispatchers.IO) {
                                when (link.provider) {
                                    ProviderLinks.Provider.DEEZER ->
                                        com.alananasss.kittytune.data.deezer.DeezerSearchRepository.getTrack(link.id)
                                    ProviderLinks.Provider.TIDAL ->
                                        com.alananasss.kittytune.data.tidal.TidalSearchRepository.getTrack(getApplication(), link.id)
                                    ProviderLinks.Provider.QOBUZ ->
                                        com.alananasss.kittytune.data.qobuz.QobuzSearchRepository.getTrack(getApplication(), link.id)
                                }
                            }
                            if (track != null) {
                                _playTrack.emit(track)
                                clearSearch()
                            }
                        }
                        else -> {
                            _navigateTo.emit(link.urn)
                            clearSearch()
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    isSearchLoading = false
                }
            }
        }

        private fun handleSpotifyUrl(url: String) {
            isSearchLoading = true
            clearSearchResults()
            viewModelScope.launch {
                try {
                    var processedUrl = url
                    if (processedUrl.contains("spotify.link")) {
                        processedUrl = unshortenUrl(processedUrl)
                    }
                    val decodedUrl = try { URLDecoder.decode(processedUrl, "UTF-8") } catch (e: Exception) { processedUrl }
                    val cleanUrl = decodedUrl.substringBefore("?")

                    val stationTrackRegex = Regex("(?:spotify:station:track:|station/track/|spotify_radio:|station_spotify:)([a-zA-Z0-9]+)")
                    val stationArtistRegex = Regex("(?:spotify:station:artist:|station/artist/)([a-zA-Z0-9]+)")
                    stationTrackRegex.find(cleanUrl)?.groupValues?.get(1)?.let { id ->
                        _navigateTo.emit("playlist_detail/spotify_radio:$id")
                        clearSearch()
                        isSearchLoading = false
                        return@launch
                    }
                    stationArtistRegex.find(cleanUrl)?.groupValues?.get(1)?.let { id ->
                        _navigateTo.emit("playlist_detail/spotify_radio:$id")
                        clearSearch()
                        isSearchLoading = false
                        return@launch
                    }

                    val trackRegex = Regex("(?:spotify:track:|spotify_track:|open\\.spotify\\.com/track/)([a-zA-Z0-9]+)")
                    trackRegex.find(cleanUrl)?.groupValues?.get(1)?.let { trackId ->
                        val spotifyTrack = withContext(Dispatchers.IO) {
                            com.alananasss.kittytune.data.spotify.SpotifyRepository.getTrack(trackId)
                        }
                        if (spotifyTrack != null) {
                            _playTrack.emit(spotifyTrack.toTrack())
                            clearSearch()
                            isSearchLoading = false
                            return@launch
                        }
                    }

                    val playlistRegex = Regex("(?:spotify:playlist:|spotify_playlist:|open\\.spotify\\.com/playlist/)([a-zA-Z0-9]+)")
                    playlistRegex.find(cleanUrl)?.groupValues?.get(1)?.let { playlistId ->
                        _navigateTo.emit("playlist_detail/spotify:playlist:$playlistId")
                        clearSearch()
                        isSearchLoading = false
                        return@launch
                    }

                    val albumRegex = Regex("(?:spotify:album:|spotify_album:|open\\.spotify\\.com/album/)([a-zA-Z0-9]+)")
                    albumRegex.find(cleanUrl)?.groupValues?.get(1)?.let { albumId ->
                        _navigateTo.emit("playlist_detail/spotify:album:$albumId")
                        clearSearch()
                        isSearchLoading = false
                        return@launch
                    }

                    val artistRegex = Regex("(?:spotify:artist:|spotify_artist:|open\\.spotify\\.com/artist/)([a-zA-Z0-9]+)")
                    artistRegex.find(cleanUrl)?.groupValues?.get(1)?.let { artistId ->
                        _navigateTo.emit("spotify_artist:$artistId")
                        clearSearch()
                        isSearchLoading = false
                        return@launch
                    }

                    performSearch(url)
                } catch (e: Exception) {
                    e.printStackTrace()
                    performSearch(url)
                } finally {
                    isSearchLoading = false
                }
            }
        }

        var searchTrigger by mutableStateOf(0)
        fun activateSearch() {
            // Ne réinitialise le filtre que si la recherche était fermée : le champ peut gagner
            // le focus au retour d'un écran (onExpandedChange(true)) sans qu'on soit reparti de zéro.
            if (!isSearching) {
                if (!playerPrefs.getRememberSearchFilter()) {
                    activeFilter = SearchFilter.ALL
                } else {
                    try {
                        activeFilter = SearchFilter.valueOf(playerPrefs.getLastSearchFilter())
                    } catch (_: Exception) {
                        activeFilter = SearchFilter.ALL
                    }
                }
                verifiedOnly = verifiedFilterEnabled
                if (!verifiedOnly) {
                    verifiedTrackKeys = emptySet()
                    trackVerificationStatus = TrackVerification.Status.IDLE
                }
            }
            isSearching = true
            searchTrigger++
        }
        fun clearSearch() {
            searchJob?.cancel()
            warmStreamsJob?.cancel()
            isSearchLoading = false
            suggester.reset()
            searchQuery = ""
            isSearching = false
            if (!playerPrefs.getRememberSearchFilter()) {
                activeFilter = SearchFilter.ALL
            }
            verifiedOnly = verifiedFilterEnabled
            clearSearchResults()
        }

        fun onFilterChanged(filter: SearchFilter) {
            activeFilter = filter
            if (playerPrefs.getRememberSearchFilter()) {
                playerPrefs.setLastSearchFilter(filter.name)
            }
            if (searchQuery.isNotBlank()) {
                searchPageJob?.cancel()
            searchJob?.cancel()
                searchJob = viewModelScope.launch { performSearch(searchQuery) }
            }
        }

        /** Whether [track] may show the verified badge in the current result list. */
        fun isVerifiedMatch(track: Track): Boolean =
            verifiedFilterEnabled && verifiedOnly && TrackVerification.keyOf(track) in verifiedTrackKeys

        /**
         * Toggles the Verified filter for the current search. Turning it back off restores the
         * unfiltered list straight away by repeating the search, exactly like changing the
         * tracks/artists filter does. The feature itself has to be enabled in Settings first.
         */
        fun onVerifiedFilterChanged(enabled: Boolean) {
            if (!verifiedFilterEnabled || verifiedOnly == enabled) return
            verifiedOnly = enabled
            if (!enabled) {
                verifiedTrackKeys = emptySet()
                trackVerificationStatus = TrackVerification.Status.IDLE
            }
            if (searchQuery.isNotBlank()) {
                searchPageJob?.cancel()
            searchJob?.cancel()
                searchJob = viewModelScope.launch { performSearch(searchQuery) }
            }
        }

        private fun currentTrackResults(): MutableList<Track> = when (activeSearchSource) {
            SearchSource.SOUNDCLOUD -> searchResultsTracks
            SearchSource.YOUTUBE -> searchResultsYoutube
            SearchSource.SPOTIFY -> searchResultsSpotify
            SearchSource.VK -> searchResultsVk
            SearchSource.DEEZER -> searchResultsDeezerTracks
            SearchSource.TIDAL -> searchResultsTidalTracks
            SearchSource.QOBUZ -> searchResultsQobuzTracks
        }

        private fun excludedVerificationPlatform(): String? = when (activeSearchSource) {
            SearchSource.DEEZER -> "deezer"
            SearchSource.TIDAL -> "tidal"
            SearchSource.QOBUZ -> "qobuz"
            SearchSource.SPOTIFY -> "spotify"
            else -> null
        }

        /** Whether the active source/filter combination is showing a track list at all. */
        private fun trackSectionVisible(): Boolean =
            activeFilter == SearchFilter.ALL ||
                activeFilter == SearchFilter.TRACKS ||
                activeSearchSource == SearchSource.VK

        /**
         * Replaces the current source's track list with the verified ranking. When the filter is
         * off, or no catalogue could be reached, the list is left as it was: the filter has to
         * degrade to "unverified" rather than to "no results".
         */
        private suspend fun applyTrackVerification(query: String) {
            if (!verifiedFilterEnabled || !verifiedOnly || !trackSectionVisible()) {
                verifiedTrackKeys = emptySet()
                trackVerificationStatus = TrackVerification.Status.IDLE
                return
            }

            val target = currentTrackResults()
            if (target.isEmpty()) {
                verifiedTrackKeys = emptySet()
                trackVerificationStatus = TrackVerification.Status.IDLE
                return
            }

            val snapshot = target.toList()
            val outcome = TrackVerifier.verify(
                context = getApplication<Application>(),
                query = query,
                tracks = snapshot,
                excludedPlatform = excludedVerificationPlatform(),
            )

            withContext(Dispatchers.Main) {
                if (!verifiedOnly) return@withContext
                target.clear()
                target.addAll(BlockManager.filterBlocked(outcome.tracks))
                verifiedTrackKeys = outcome.verifiedKeys
                trackVerificationStatus = outcome.status
            }
        }

        /**
         * Adds another page of results. Only the new rows are verified so the part of the list the
         * reader has already scrolled through is not re-sorted and pulled out from under them.
         */
        private suspend fun appendVerifiedTracks(target: MutableList<Track>, incoming: List<Track>) {
            if (incoming.isEmpty()) return
            if (!verifiedOnly) {
                target.addAll(incoming)
                return
            }

            val hadResults = target.isNotEmpty()
            val outcome = try {
                TrackVerifier.verify(
                    context = getApplication<Application>(),
                    query = searchQuery,
                    tracks = incoming,
                    excludedPlatform = excludedVerificationPlatform(),
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }

            if (outcome == null) {
                target.addAll(incoming)
                return
            }

            target.addAll(BlockManager.filterBlocked(outcome.tracks))
            verifiedTrackKeys = verifiedTrackKeys + outcome.verifiedKeys
            if (outcome.verifiedKeys.isNotEmpty()) {
                trackVerificationStatus = TrackVerification.Status.VERIFIED
            } else if (!hadResults) {
                trackVerificationStatus = outcome.status
            }
        }

        fun onSearchSourceChanged(source: SearchSource) {
            if (activeSearchSource == source) return
            activeSearchSource = source
            if (searchQuery.isNotBlank()) {
                searchPageJob?.cancel()
            searchJob?.cancel()
                searchJob = viewModelScope.launch { performSearch(searchQuery) }
            }
        }

        private var searchPageJob: Job? = null
        private var searchGeneration = 0L

        private fun clearSearchResults() {
            searchGeneration++
            searchPageJob?.cancel()
            searchPageJob = null
            isSearchLoadingMore = false
            searchResultsTracks.clear(); searchResultsArtists.clear(); searchResultsAlbums.clear(); searchResultsPlaylists.clear(); searchResultsYoutube.clear()
            searchResultsYoutubeAlbums.clear(); searchResultsYoutubePlaylists.clear(); searchResultsYoutubeArtists.clear()
            searchResultsSpotify.clear(); searchResultsSpotifyAlbums.clear(); searchResultsSpotifyPlaylists.clear(); searchResultsSpotifyArtists.clear(); searchResultsSpotifyTopUris.clear()
            searchResultsVk.clear()
            searchResultsDeezerTracks.clear(); searchResultsDeezerAlbums.clear(); searchResultsDeezerPlaylists.clear(); searchResultsDeezerArtists.clear()
            searchResultsTidalTracks.clear(); searchResultsTidalAlbums.clear(); searchResultsTidalPlaylists.clear(); searchResultsTidalArtists.clear()
            searchResultsQobuzTracks.clear(); searchResultsQobuzAlbums.clear(); searchResultsQobuzPlaylists.clear(); searchResultsQobuzArtists.clear()
            verifiedTrackKeys = emptySet()
            trackVerificationStatus = TrackVerification.Status.IDLE
            tracksNextUrl = null; artistsNextUrl = null; albumsNextUrl = null; playlistsNextUrl = null
            vkSearchFetchedCount = 0
            youtubeContinuation = null
        }

        private fun hasCatalogResults(): Boolean = currentTrackResults().isNotEmpty() || when (activeSearchSource) {
            SearchSource.SOUNDCLOUD -> searchResultsArtists.isNotEmpty() || searchResultsAlbums.isNotEmpty() || searchResultsPlaylists.isNotEmpty()
            SearchSource.SPOTIFY -> searchResultsSpotifyArtists.isNotEmpty() || searchResultsSpotifyAlbums.isNotEmpty() || searchResultsSpotifyPlaylists.isNotEmpty()
            SearchSource.DEEZER -> searchResultsDeezerArtists.isNotEmpty() || searchResultsDeezerAlbums.isNotEmpty() || searchResultsDeezerPlaylists.isNotEmpty()
            SearchSource.TIDAL -> searchResultsTidalArtists.isNotEmpty() || searchResultsTidalAlbums.isNotEmpty() || searchResultsTidalPlaylists.isNotEmpty()
            SearchSource.QOBUZ -> searchResultsQobuzArtists.isNotEmpty() || searchResultsQobuzAlbums.isNotEmpty() || searchResultsQobuzPlaylists.isNotEmpty()
            SearchSource.YOUTUBE -> searchResultsYoutubeArtists.isNotEmpty() || searchResultsYoutubeAlbums.isNotEmpty() || searchResultsYoutubePlaylists.isNotEmpty()
            SearchSource.VK -> false
        }

        private suspend fun performSearch(query: String) {
            isSearchLoading = true; clearSearchResults()
            searchCorrectedQuery = null
            youtubeSearchFailed = false
            recordSearch(query)
            try {
                val isOffline = !NetworkUtils.isInternetAvailable(getApplication())
                if (isOffline) {
                    performOfflineSearch(query)
                    if (verifiedOnly && trackSectionVisible()) {
                        trackVerificationStatus = TrackVerification.Status.UNAVAILABLE
                    }
                    isSearchLoading = false
                    return
                }
                try {
                    when (activeSearchSource) {
                        SearchSource.SOUNDCLOUD -> performSoundCloudSearch(query)
                        SearchSource.YOUTUBE -> performYoutubeSearch(query)
                        SearchSource.SPOTIFY -> performSpotifySearch(query)
                        SearchSource.VK -> performVkSearch(query)
                        SearchSource.DEEZER -> performDeezerSearch(query)
                        SearchSource.TIDAL -> performTidalSearch(query)
                        SearchSource.QOBUZ -> performQobuzSearch(query)
                    }
                    if (!hasCatalogResults()) {
                        performOfflineSearch(query)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.printStackTrace()
                    performOfflineSearch(query)
                }

                // Clear the search loading state as soon as primary results arrive instead of waiting
                // for slower cross-catalog track verification badges (#83).
                isSearchLoading = false

                try {
                    applyTrackVerification(query)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.printStackTrace()
                    if (verifiedOnly && trackSectionVisible()) {
                        trackVerificationStatus = TrackVerification.Status.UNAVAILABLE
                    }
                }

                warmTopResults(query)
            } finally {
                isSearchLoading = false
            }
        }

        private var warmStreamsJob: kotlinx.coroutines.Job? = null

        /**
         * Looks up where the first results stream from while the reader is still reading the list, so pressing
         * one starts at once instead of after the sources have been asked (issue #66). Only once the query has
         * stood still for a moment, so typing does not set it off at every letter.
         */
        private fun warmTopResults(query: String) {
            warmStreamsJob?.cancel()
            val top = when (activeSearchSource) {
                SearchSource.SOUNDCLOUD -> searchResultsTracks
                SearchSource.SPOTIFY -> searchResultsSpotify
                SearchSource.DEEZER -> searchResultsDeezerTracks
                SearchSource.TIDAL -> searchResultsTidalTracks
                SearchSource.QOBUZ -> searchResultsQobuzTracks
                SearchSource.YOUTUBE -> searchResultsYoutube
                SearchSource.VK -> searchResultsVk
                else -> emptyList()
            }.take(WARMED_RESULTS).toList()
            if (top.isEmpty()) return
            warmStreamsJob = viewModelScope.launch {
                delay(WARM_AFTER_IDLE_MS)
                if (searchQuery.trim() != query.trim()) return@launch
                withContext(Dispatchers.IO) {
                    top.forEach { track ->
                        try { com.alananasss.kittytune.data.StreamResolver.resolveStreamWithDrm(getApplication(), track) } catch (_: Throwable) {}
                    }
                }
            }
        }

        suspend fun performOfflineSearch(query: String) {
            val cleanQuery = query.trim().lowercase()
            if (cleanQuery.isBlank()) {
                clearSearchResults()
                return
            }

            withContext(Dispatchers.IO) {
                val db = AppDatabase.getDatabase(getApplication()).downloadDao()

                // Match both sections in one pass. Keep Kotlin Unicode casing
                // for non-ASCII artist names and preserve the database order.
                val matchingTracks = ArrayList<LocalTrack>()
                val matchingArtists = LinkedHashMap<String, LocalTrack>()
                try {
                    for (row in db.getAllTracksList()) {
                        val artist = row.artist.lowercase()
                        val artistMatch = artist.contains(cleanQuery)
                        if (artistMatch) matchingArtists.putIfAbsent(artist.trim(), row)
                        if (artistMatch || row.title.lowercase().contains(cleanQuery)) matchingTracks.add(row)
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Other offline sources are still available.
                }
                val downloadedTracks: List<Track> = try {
                    matchingTracks.map {
                        it.toTrack(
                            artworkOverride = it.localArtworkPath.ifEmpty { it.artworkUrl },
                            isLiked = true
                        )
                    }
                } catch (e: Exception) {
                    emptyList<Track>()
                }

                // 2. Liked tracks
                val likedTracks: List<Track> = try {
                    LikeRepository.likedTracks.value.filter {
                        it.title?.lowercase()?.contains(cleanQuery) == true ||
                        (it.user?.username?.lowercase()?.contains(cleanQuery) == true)
                    }
                } catch (e: Exception) {
                    emptyList<Track>()
                }

                // 3. Cached Home & Mix tracks
                val homeTracks: List<Track> = try {
                    homeSections.flatMap { it.content.filterIsInstance<Track>() }.filter {
                        it.title?.lowercase()?.contains(cleanQuery) == true ||
                        (it.user?.username?.lowercase()?.contains(cleanQuery) == true)
                    }
                } catch (e: Exception) {
                    emptyList<Track>()
                }

                // 4. History tracks
                val historyTracks: List<Track> = try {
                    db.getHistory().first().filter {
                        it.title.lowercase().contains(cleanQuery) ||
                        it.subtitle.lowercase().contains(cleanQuery)
                    }.map {
                        Track(
                            id = it.numericId.takeIf { nid -> nid != 0L } ?: kotlin.math.abs(it.id.hashCode().toLong()),
                            title = it.title,
                            user = User(0L, it.subtitle, null),
                            artworkUrl = it.imageUrl,
                            durationMs = 0L,
                            permalinkUrl = it.originalUrl ?: "",
                            source = it.source
                        )
                    }
                } catch (e: Exception) {
                    emptyList<Track>()
                }

                val allMatchedTracks: List<Track> = (downloadedTracks + likedTracks + homeTracks + historyTracks)
                    .distinctBy { it.id }
                    .filter { it.user?.id !in BlockManager.blockedArtistIdsFlow.value }

                // 5. Saved Artists, Cached Artists & Artists from downloaded tracks
                val savedArtistsUsers: List<User> = try {
                    db.getAllSavedArtists().first().filter {
                        it.username.lowercase().contains(cleanQuery)
                    }.map {
                        User(
                            id = it.id,
                            username = it.username,
                            avatarUrl = it.avatarUrl,
                            trackCount = it.trackCount
                        )
                    }
                } catch (e: Exception) {
                    emptyList<User>()
                }

                val cachedArtistsUsers: List<User> = try {
                    ArtistProfileCache.getAllCachedArtists().filter {
                        it.username?.lowercase()?.contains(cleanQuery) == true
                    }
                } catch (e: Exception) {
                    emptyList<User>()
                }

                val downloadedArtists: List<User> = try {
                    matchingArtists.values.map {
                        User(
                            id = kotlin.math.abs(it.artist.hashCode().toLong()),
                            username = it.artist,
                            avatarUrl = it.localArtworkPath.ifEmpty { it.artworkUrl }
                        )
                    }
                } catch (e: Exception) {
                    emptyList<User>()
                }

                val allMatchedArtists: List<User> = (savedArtistsUsers + cachedArtistsUsers + downloadedArtists)
                    .distinctBy { it.username?.lowercase()?.trim() }
                    .filter { it.id !in BlockManager.blockedArtistIdsFlow.value }

                // 6. Downloaded Playlists & Home Playlists
                val downloadedPlaylists: List<Playlist> = try {
                    db.getDownloadedPlaylists().first().filter {
                        it.title.lowercase().contains(cleanQuery) ||
                        it.artist.lowercase().contains(cleanQuery)
                    }.map { local ->
                        Playlist(
                            id = local.id,
                            title = local.title,
                            artworkUrl = local.localCoverPath ?: local.artworkUrl,
                            calculatedArtworkUrl = local.localCoverPath,
                            trackCount = 0,
                            user = User(0, local.artist, null)
                        )
                    }
                } catch (e: Exception) {
                    emptyList<Playlist>()
                }

                val homePlaylists: List<Playlist> = try {
                    homeSections.flatMap { it.content.filterIsInstance<Playlist>() }.filter {
                        it.title?.lowercase()?.contains(cleanQuery) == true ||
                        (it.user?.username?.lowercase()?.contains(cleanQuery) == true)
                    }
                } catch (e: Exception) {
                    emptyList<Playlist>()
                }

                val allMatchedPlaylists: List<Playlist> = (downloadedPlaylists + homePlaylists).distinctBy { it.id }
                val matchedAlbums = allMatchedPlaylists.filter { it.isRealAlbum }
                val matchedNonAlbumPlaylists = allMatchedPlaylists.filterNot { it.isRealAlbum }

                withContext(Dispatchers.Main) {
                    searchResultsTracks.clear()
                    searchResultsArtists.clear()
                    searchResultsAlbums.clear()
                    searchResultsPlaylists.clear()

                    when (activeFilter) {
                        SearchFilter.ALL -> {
                            searchResultsTracks.addAll(allMatchedTracks)
                            searchResultsArtists.addAll(allMatchedArtists)
                            searchResultsAlbums.addAll(matchedAlbums)
                            searchResultsPlaylists.addAll(matchedNonAlbumPlaylists)
                        }
                        SearchFilter.TRACKS -> {
                            searchResultsTracks.addAll(allMatchedTracks)
                        }
                        SearchFilter.ARTISTS -> {
                            searchResultsArtists.addAll(allMatchedArtists)
                        }
                        SearchFilter.PLAYLISTS -> {
                            searchResultsAlbums.addAll(matchedAlbums)
                            searchResultsPlaylists.addAll(matchedNonAlbumPlaylists)
                        }
                    }
                }
            }
        }

        private suspend fun performDeezerSearch(query: String) {
            withContext(Dispatchers.IO) {
                try {
                    val result = com.alananasss.kittytune.data.deezer.DeezerSearchRepository.search(query, limit = 50)
                    withContext(Dispatchers.Main) {
                        searchResultsDeezerTracks.clear()
                        searchResultsDeezerTracks.addAll(BlockManager.filterBlocked(result.tracks))
                        searchResultsDeezerAlbums.clear()
                        searchResultsDeezerAlbums.addAll(result.albums)
                        searchResultsDeezerPlaylists.clear()
                        searchResultsDeezerPlaylists.addAll(result.playlists)
                        searchResultsDeezerArtists.clear()
                        searchResultsDeezerArtists.addAll(result.artists.filter { it.id !in BlockManager.blockedArtistIdsFlow.value })
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        private suspend fun performTidalSearch(query: String) {
            withContext(Dispatchers.IO) {
                try {
                    val result = com.alananasss.kittytune.data.tidal.TidalSearchRepository.search(getApplication(), query, limit = 50)
                    withContext(Dispatchers.Main) {
                        searchResultsTidalTracks.clear()
                        searchResultsTidalTracks.addAll(BlockManager.filterBlocked(result.tracks))
                        searchResultsTidalAlbums.clear()
                        searchResultsTidalAlbums.addAll(result.albums)
                        searchResultsTidalPlaylists.clear()
                        searchResultsTidalPlaylists.addAll(result.playlists)
                        searchResultsTidalArtists.clear()
                        searchResultsTidalArtists.addAll(result.artists.filter { it.id !in BlockManager.blockedArtistIdsFlow.value })
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        private suspend fun performQobuzSearch(query: String) {
            withContext(Dispatchers.IO) {
                try {
                    val result = com.alananasss.kittytune.data.qobuz.QobuzSearchRepository.search(getApplication(), query, limit = 50)
                    withContext(Dispatchers.Main) {
                        searchResultsQobuzTracks.clear()
                        searchResultsQobuzTracks.addAll(BlockManager.filterBlocked(result.tracks))
                        searchResultsQobuzAlbums.clear()
                        searchResultsQobuzAlbums.addAll(result.albums)
                        searchResultsQobuzPlaylists.clear()
                        searchResultsQobuzPlaylists.addAll(result.playlists)
                        searchResultsQobuzArtists.clear()
                        searchResultsQobuzArtists.addAll(result.artists.filter { it.id !in BlockManager.blockedArtistIdsFlow.value })
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        private suspend fun performVkSearch(query: String) {
            withContext(Dispatchers.IO) {
                try {
                    val vkApi = com.alananasss.kittytune.data.vk.VkApi(getApplication())
                    val results = vkApi.searchAudios(query)
                    withContext(Dispatchers.Main) {
                        vkSearchFetchedCount = results.tracks.size
                        searchResultsVk.clear()
                        searchResultsVk.addAll(BlockManager.filterBlocked(results.tracks))
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        private suspend fun performSpotifySearch(query: String) {
            withContext(Dispatchers.IO) {
                try {
                    val results = com.alananasss.kittytune.data.spotify.SpotifyRepository.search(query, limit = 30)
                    val artistMap = results.artists.associateBy { it.id }
                    val mappedTracks = results.tracks.map { track ->
                        val enrichedArtists = track.artists.map { a ->
                            val matched = artistMap[a.id]
                            if (matched != null) {
                                a.copy(
                                    verified = matched.verified,
                                    avatarUrl = matched.avatarUrl ?: a.avatarUrl
                                )
                            } else a
                        }.filter { it.name.isNotBlank() }.distinctBy { (it.id.ifBlank { it.name }).trim().lowercase() }
                        val firstA = enrichedArtists.firstOrNull()
                        val baseTrack = track.copy(artists = enrichedArtists).toTrack()
                        if (firstA != null) {
                            baseTrack.copy(
                                artists = enrichedArtists,
                                user = baseTrack.user?.copy(
                                    verified = firstA.verified,
                                    avatarUrl = firstA.avatarUrl ?: baseTrack.user?.avatarUrl
                                )
                            )
                        } else {
                            baseTrack.copy(artists = enrichedArtists)
                        }
                    }
                    withContext(Dispatchers.Main) {
                        searchResultsSpotify.clear()
                        searchResultsSpotify.addAll(BlockManager.filterBlocked(mappedTracks))
                        searchResultsSpotifyAlbums.clear()
                        searchResultsSpotifyAlbums.addAll(results.albums)
                        searchResultsSpotifyPlaylists.clear()
                        searchResultsSpotifyPlaylists.addAll(results.playlists)
                        searchResultsSpotifyArtists.clear()
                        searchResultsSpotifyArtists.addAll(results.artists)
                        searchResultsSpotifyTopUris.clear()
                        searchResultsSpotifyTopUris.addAll(results.topResultUris)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        private suspend fun fetchYoutubeRecommendations(seedTrack: Track): List<Track> {
            return withContext(Dispatchers.IO) {
                try {
                    val cleanTitle = seedTrack.title?.replace(Regex("(?i)(\\[.*?\\]|\\(.*?\\))"), "")?.trim() ?: ""
                    val artistName = seedTrack.user?.username ?: ""
                    val query = "$cleanTitle $artistName audio"

                    val hideVideos = playerPrefs.getHideVideoSongs()
                    val searchFilter = if (hideVideos) YouTube.SearchFilter.FILTER_SONG else YouTube.SearchFilter.FILTER_VIDEO
                    val searchRes = YouTube.search(query, searchFilter).getOrNull()
                    // Separate "hide YouTube Shorts" filter: shorts surface in search
                    // results as SS-prefixed playlists.
                    val hideShorts = playerPrefs.getHideYoutubeShorts()
                    val result = (if (searchRes != null && searchRes.items.isNotEmpty()) {
                        searchRes
                    } else {
                        YouTube.search(query, YouTube.SearchFilter.FILTER_ALL).getOrNull() ?: searchRes
                    })?.let { res ->
                        if (hideShorts) res.copy(
                            items = res.items.filterNot { it is com.zionhuang.innertube.models.PlaylistItem && it.id.startsWith("SS") }
                        ) else res
                    }
                    result?.items?.mapNotNull { item ->
                        if (item is SongItem) {
                            val displayArtist = item.artists.joinToString(", ") { it.name }.ifEmpty { "YouTube Music" }
                            Track(
                                id = kotlin.math.abs(item.id.hashCode().toLong()),
                                title = item.title,
                                user = User(0L, displayArtist, null),
                                artworkUrl = item.thumbnail,
                                durationMs = (item.duration ?: 0) * 1000L,
                                permalinkUrl = "https://youtube.com/watch?v=${item.id}",
                                publisherMetadata = TrackPublisherMetadata(
                                    albumTitle = item.album?.name,
                                    artist = displayArtist,
                                    explicit = item.explicit
                                ),
                                source = "youtube_music"
                            )
                        } else {
                            try {
                                val id = (item as? Any)?.let {
                                    it.javaClass.getMethod("getId").invoke(it) as? String
                                } ?: return@mapNotNull null

                                val title = (item as? Any)?.let {
                                    it.javaClass.getMethod("getTitle").invoke(it) as? String
                                } ?: return@mapNotNull null

                                Track(
                                    id = kotlin.math.abs(id.hashCode().toLong()),
                                    title = title,
                                    user = User(0L, "YouTube Music", null),
                                    artworkUrl = null,
                                    durationMs = 0L,
                                    permalinkUrl = "https://youtube.com/watch?v=$id",
                                    source = "youtube"
                                )
                            } catch (e: Exception) {
                                null
                            }
                        }
                    }?.take(5) ?: emptyList()
                } catch (e: Exception) {
                    e.printStackTrace()
                    emptyList()
                }
            }
        }

        private var youtubeContinuation: String? = null

        private suspend fun performYoutubeSearch(query: String) = coroutineScope {
            launch {
                val found = com.alananasss.kittytune.data.youtube.YoutubeSearchRepository.searchCatalog(query)
                withContext(Dispatchers.Main) {
                    searchResultsYoutubeArtists.clear(); searchResultsYoutubeArtists.addAll(found.artists)
                    searchResultsYoutubeAlbums.clear(); searchResultsYoutubeAlbums.addAll(found.albums)
                    searchResultsYoutubePlaylists.clear(); searchResultsYoutubePlaylists.addAll(found.playlists)
                }
            }
            withContext(Dispatchers.IO) {
                try {
                    val hideVideos = playerPrefs.getHideVideoSongs()
                    val searchFilter = if (hideVideos) YouTube.SearchFilter.FILTER_SONG else YouTube.SearchFilter.FILTER_VIDEO
                    val searchRes = YouTube.search(query, searchFilter).getOrThrow()
                    // Separate "hide YouTube Shorts" filter: shorts surface in search
                    // results as SS-prefixed playlists.
                    val hideShorts = playerPrefs.getHideYoutubeShorts()
                    val result = (if (searchRes.items.isNotEmpty()) {
                        searchRes
                    } else {
                        YouTube.search(query, YouTube.SearchFilter.FILTER_ALL).getOrNull() ?: searchRes
                    }).let { res ->
                        if (hideShorts) res.copy(
                            items = res.items.filterNot { it is com.zionhuang.innertube.models.PlaylistItem && it.id.startsWith("SS") }
                        ) else res
                    }
                    youtubeContinuation = result.continuation

                    val mappedTracks = result.items.mapNotNull { item ->
                        if (item is SongItem) {
                            val displayArtist = item.artists.joinToString(", ") { it.name }.ifEmpty { "YouTube Music" }
                            Track(
                                id = kotlin.math.abs(item.id.hashCode().toLong()),
                                title = item.title,
                                user = User(0L, displayArtist, null),
                                artworkUrl = item.thumbnail,
                                durationMs = (item.duration ?: 0) * 1000L,
                                permalinkUrl = "https://youtube.com/watch?v=${item.id}",
                                publisherMetadata = TrackPublisherMetadata(
                                    albumTitle = item.album?.name,
                                    artist = displayArtist,
                                    explicit = item.explicit
                                ),
                                source = "youtube_music"
                            )
                        } else {
                            try {
                                val id = (item as? Any)?.let {
                                    it.javaClass.getMethod("getId").invoke(it) as? String
                                } ?: return@mapNotNull null

                                val title = (item as? Any)?.let {
                                    it.javaClass.getMethod("getTitle").invoke(it) as? String
                                } ?: return@mapNotNull null

                                Track(
                                    id = kotlin.math.abs(id.hashCode().toLong()),
                                    title = title,
                                    user = User(0L, "YouTube Music", null),
                                    artworkUrl = null,
                                    durationMs = 0L,
                                    permalinkUrl = "https://youtube.com/watch?v=$id",
                                    source = "youtube"
                                )
                            } catch (e: Exception) {
                                null
                            }
                        }
                    }

                    withContext(Dispatchers.Main) {
                        searchResultsYoutube.clear()
                        searchResultsYoutube.addAll(BlockManager.filterBlocked(mappedTracks))
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.printStackTrace()
                    youtubeSearchFailed = true
                }
            }
        }
        private suspend fun retryWithRepairedQuery(query: String) {
            val found = searchResultsTracks.map { (it.title.orEmpty()) to it.displayArtist.ifBlank { it.user?.username.orEmpty() } }
            if (!SearchQueryRepair.needsRepair(query, found)) return
            val candidates = runCatching {
                com.alananasss.kittytune.data.deezer.DeezerSearchRepository.searchTracks(query, limit = 10)
            }.getOrDefault(emptyList()).map { it.title.orEmpty() to it.displayArtist.ifBlank { it.user?.username.orEmpty() } }
            val repaired = SearchQueryRepair.repairedQuery(query, candidates) ?: return
            if (searchQuery.trim() != query.trim()) return
            searchResultsTracks.clear(); searchResultsArtists.clear(); searchResultsAlbums.clear(); searchResultsPlaylists.clear()
            tracksNextUrl = null; artistsNextUrl = null; albumsNextUrl = null; playlistsNextUrl = null
            searchCorrectedQuery = repaired
            performSoundCloudSearch(repaired, isRetry = true)
        }

        private suspend fun performSoundCloudSearch(query: String, isRetry: Boolean = false) {
            coroutineScope {
                when (activeFilter) {
                    SearchFilter.ALL -> {
                        val tracksDef = async { try { api.searchTracks(query, limit = 15) } catch (e: Exception) { null } }
                        val usersDef = async { try { api.searchUsers(query, limit = 10) } catch (e: Exception) { null } }
                        val albumsDef = async { try { api.searchAlbumsPageMobile(query, limit = 12) } catch (e: Exception) { null } }
                        val playlistsDef = async { try { api.searchPlaylistsPageMobile(query, limit = 8) } catch (e: Exception) { null } }

                        tracksDef.await()?.let { searchResultsTracks.addAll(BlockManager.filterBlocked(it.collection)); tracksNextUrl = it.next_href }
                        usersDef.await()?.let { searchResultsArtists.addAll(it.collection.filter { artist -> artist.id !in BlockManager.blockedArtistIdsFlow.value }); artistsNextUrl = it.next_href }
                        albumsDef.await()?.let { res ->
                            searchResultsAlbums.addAll(res.collection.map { if (it.isRealAlbum) it else it.copy(isAlbum = true) })
                            albumsNextUrl = res.next_href
                        }
                        playlistsDef.await()?.let { searchResultsPlaylists.addAll(it.collection); playlistsNextUrl = it.next_href }
                    }
                    SearchFilter.TRACKS -> {
                        val response = api.searchTracks(query, limit = 30); searchResultsTracks.addAll(BlockManager.filterBlocked(response.collection)); tracksNextUrl = response.next_href
                    }
                    SearchFilter.ARTISTS -> {
                        val response = api.searchUsers(query, limit = 30); searchResultsArtists.addAll(response.collection.filter { artist -> artist.id !in BlockManager.blockedArtistIdsFlow.value }); artistsNextUrl = response.next_href
                    }
                    SearchFilter.PLAYLISTS -> {
                        val albumsDef = async { try { api.searchAlbumsPageMobile(query, limit = 15) } catch (e: Exception) { null } }
                        val playlistsDef = async { try { api.searchPlaylistsPageMobile(query, limit = 25) } catch (e: Exception) { null } }
                        albumsDef.await()?.let { res ->
                            searchResultsAlbums.addAll(res.collection.map { if (it.isRealAlbum) it else it.copy(isAlbum = true) })
                            albumsNextUrl = res.next_href
                        }
                        playlistsDef.await()?.let { res ->
                            searchResultsPlaylists.addAll(res.collection)
                            playlistsNextUrl = res.next_href
                        }
                    }
                }
            }
            if (!isRetry && activeFilter != SearchFilter.ARTISTS && activeFilter != SearchFilter.PLAYLISTS) {
                retryWithRepairedQuery(query)
            }
        }

        fun loadMoreSearchResults() {
            if (isSearchLoadingMore) return
            val generation = searchGeneration
            val query = searchQuery
            val source = activeSearchSource
            val filter = activeFilter
            isSearchLoadingMore = true
            searchPageJob = viewModelScope.launch {
                suspend fun checkRequest() {
                    currentCoroutineContext().ensureActive()
                    check(generation == searchGeneration && searchQuery == query && activeSearchSource == source && activeFilter == filter) { "Search changed" }
                }
                try {
                    if (activeSearchSource == SearchSource.VK) {
                        // Offset follows what the page returned, not what survived the verified
                        // filter: otherwise a page whose rows were all filtered would be fetched
                        // again forever and the list would never advance.
                        val currentCount = vkSearchFetchedCount
                        if (searchQuery.isNotBlank() && currentCount > 0) {
                            val vkApi = com.alananasss.kittytune.data.vk.VkApi(getApplication())
                            val results = vkApi.searchAudios(searchQuery, offset = currentCount)
                            checkRequest()
                            vkSearchFetchedCount = currentCount + results.tracks.size
                            if (results.tracks.isNotEmpty()) {
                                val newTracks = BlockManager.filterBlocked(results.tracks.filter { nt -> searchResultsVk.none { it.id == nt.id && it.user?.id == nt.user?.id } })
                                appendVerifiedTracks(searchResultsVk, newTracks)
                            }
                        }
                    } else if (activeSearchSource == SearchSource.YOUTUBE) {
                        val continuation = youtubeContinuation
                        if (continuation != null) {
                            val contResult = withContext(Dispatchers.IO) {
                                YouTube.searchContinuation(continuation).getOrNull()
                            }
                            checkRequest()
                            youtubeContinuation = contResult?.continuation
                            val newTracks = contResult?.items?.mapNotNull { item ->
                                if (item is SongItem) {
                                    val displayArtist = item.artists.joinToString(", ") { it.name }.ifEmpty { "YouTube Music" }
                                    Track(
                                        id = kotlin.math.abs(item.id.hashCode().toLong()),
                                        title = item.title,
                                        user = User(0L, displayArtist, null),
                                        artworkUrl = item.thumbnail,
                                        durationMs = (item.duration ?: 0) * 1000L,
                                        permalinkUrl = "https://youtube.com/watch?v=${item.id}",
                                        publisherMetadata = TrackPublisherMetadata(
                                            albumTitle = item.album?.name,
                                            artist = displayArtist,
                                            explicit = item.explicit
                                        ),
                                        source = "youtube"
                                    )
                                } else null
                            } ?: emptyList()
                            if (newTracks.isNotEmpty()) {
                                appendVerifiedTracks(
                                    searchResultsYoutube,
                                    BlockManager.filterBlocked(newTracks.filter { nt -> searchResultsYoutube.none { it.id == nt.id } }),
                                )
                            }
                        }
                    } else {
                        when (activeFilter) {
                            SearchFilter.TRACKS -> {
                                if (tracksNextUrl != null) {
                                    val response = api.getSearchTracksNextPage(tracksNextUrl!!)
                                    checkRequest()
                                    appendVerifiedTracks(searchResultsTracks, BlockManager.filterBlocked(response.collection))
                                    tracksNextUrl = response.next_href
                                }
                            }
                            SearchFilter.ARTISTS -> {
                                if (artistsNextUrl != null) {
                                    val response = api.getSearchUsersNextPage(artistsNextUrl!!); checkRequest(); searchResultsArtists.addAll(response.collection.filter { artist -> artist.id !in BlockManager.blockedArtistIdsFlow.value }); artistsNextUrl = response.next_href
                                }
                            }
                            SearchFilter.PLAYLISTS -> {
                                if (albumsNextUrl != null) {
                                    val response = api.getPlaylistsPageMobile(albumsNextUrl!!)
                                    checkRequest()
                                    searchResultsAlbums.addAll(response.collection.map { if (it.isRealAlbum) it else it.copy(isAlbum = true) })
                                    albumsNextUrl = response.next_href
                                }
                                if (playlistsNextUrl != null) {
                                    val response = api.getPlaylistsPageMobile(playlistsNextUrl!!); checkRequest(); searchResultsPlaylists.addAll(response.collection); playlistsNextUrl = response.next_href
                                }
                            }
                            else -> {}
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) { throw e
                } catch (e: Exception) { e.printStackTrace()
                } finally { if (generation == searchGeneration) isSearchLoadingMore = false }
            }
        }

        private fun getHomeCacheKey(): String {
            val langCode = com.alananasss.kittytune.utils.LocaleUtils.getLocale(getApplication()).language
            return "cached_home_data_$langCode"
        }

        private sealed interface FavoriteArtistTarget {
            val cacheKey: String

            data class SoundCloud(val artistId: Long) : FavoriteArtistTarget {
                override val cacheKey: String get() = "sc:$artistId"
            }
            data class Spotify(val spotifyId: String) : FavoriteArtistTarget {
                override val cacheKey: String get() = "sp:$spotifyId"
            }
        }

        private fun buildFavoriteArtistTargets(
            savedIds: List<Long>,
            likedSpotifyIds: Set<String>,
            includeSoundCloud: Boolean,
        ): List<FavoriteArtistTarget> {
            val targets = linkedSetOf<FavoriteArtistTarget>()
            for (artistId in savedIds) {
                val mappedSpotifyId = playerPrefs.getSpotifyArtistIdForStableId(artistId)
                if (!mappedSpotifyId.isNullOrBlank()) {
                    targets.add(FavoriteArtistTarget.Spotify(mappedSpotifyId))
                } else if (includeSoundCloud) {
                    targets.add(FavoriteArtistTarget.SoundCloud(artistId))
                }
            }
            for (spotifyId in likedSpotifyIds) {
                val cleanId = SpotifyRepository.extractId(spotifyId)
                if (cleanId.isNotBlank()) targets.add(FavoriteArtistTarget.Spotify(cleanId))
            }
            return targets.toList()
        }

        private fun observeArtistReleases() {
            val cacheReady = kotlinx.coroutines.CompletableDeferred<Unit>()
            viewModelScope.launch {
                try {
                    val cachedEntries = withContext(Dispatchers.IO) { ArtistReleasesCache.read() }
                    if (cachedEntries.isNotEmpty()) {
                        releasesMutex.withLock {
                            releasesByTarget.putAll(cachedEntries)
                        }
                        publishArtistReleasesLocked()
                    }
                } finally {
                    cacheReady.complete(Unit)
                }
            }

            viewModelScope.launch {
                streamReleasesSignal.collect { rawStream ->
                    cacheReady.await()
                    val artistIds = currentSoundCloudArtistIds
                    if (rawStream.isEmpty() || artistIds.isEmpty()) return@collect
                    var changed = false
                    releasesMutex.withLock {
                        changed = ArtistReleasesCache.mergeStreamItems(
                            streamItems = rawStream,
                            knownSoundCloudIds = artistIds,
                            entries = releasesByTarget,
                        )
                    }
                    if (changed) {
                        publishArtistReleasesLocked()
                        persistReleasesCacheLocked()
                    }
                }
            }

            viewModelScope.launch {
                val savedIds = DownloadManager.getSavedArtists()
                    .map { artists -> artists.map { it.id }.filter { it > 0L }.distinct() }
                    .distinctUntilChanged()
                var lastRefresh = 0
                combine(
                    savedIds,
                    com.alananasss.kittytune.data.local.PlayerPreferences.likedSpotifyArtistsVersion,
                    SessionManager.isClientIdValid,
                    releaseRefresh,
                ) { ids, _, ready, refresh ->
                    Triple(ids, ready, refresh)
                }.collectLatest { (ids, ready, refresh) ->
                    cacheReady.await()
                    val targets = buildFavoriteArtistTargets(
                        savedIds = ids,
                        likedSpotifyIds = playerPrefs.getLikedSpotifyArtists(),
                        includeSoundCloud = ready,
                    )
                    currentSoundCloudArtistIds = targets.filterIsInstance<FavoriteArtistTarget.SoundCloud>()
                        .mapTo(HashSet()) { it.artistId }
                    val targetKeys = targets.mapTo(HashSet(targets.size)) { it.cacheKey }

                    val targetsToLoad = releasesMutex.withLock {
                        if (ready) {
                            releasesByTarget.keys.retainAll(targetKeys)
                        } else {
                            // Keep cached SoundCloud releases while client_id is still initializing.
                            releasesByTarget.keys.retainAll { key -> key.startsWith("sc:") || key in targetKeys }
                        }
                        val now = System.currentTimeMillis()
                        val forceAll = refresh != lastRefresh
                        targets.filter { target ->
                            if (forceAll) {
                                true
                            } else {
                                val cached = releasesByTarget[target.cacheKey]
                                cached == null || (now - cached.fetchedAtMs) >= ArtistReleasesCache.REFRESH_TTL_MS
                            }
                        }
                    }
                    publishArtistReleasesLocked()
                    if (targets.isEmpty() || targetsToLoad.isEmpty() || !NetworkUtils.isInternetAvailable(getApplication())) {
                        lastRefresh = refresh
                        return@collectLatest
                    }

                    var dirty = false
                    var batchesDone = 0
                    try {
                        for (batch in targetsToLoad.chunked(4)) {
                            val results = coroutineScope {
                                batch.map { target -> async { target to fetchFavoriteArtistReleases(target) } }
                                    .awaitAll()
                            }
                            val fetchedAt = System.currentTimeMillis()
                            releasesMutex.withLock {
                                for ((target, releases) in results) {
                                    if (releases != null) {
                                        releasesByTarget[target.cacheKey] = ArtistReleasesCache.Entry(
                                            fetchedAtMs = fetchedAt,
                                            releases = releases,
                                        )
                                        dirty = true
                                    }
                                }
                            }
                            publishArtistReleasesLocked()
                            batchesDone++
                            if (dirty && batchesDone % 8 == 0) {
                                persistReleasesCacheLocked()
                                dirty = false
                            }
                        }
                        lastRefresh = refresh
                    } finally {
                        if (dirty) {
                            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                                persistReleasesCacheLocked()
                            }
                        }
                    }
                }
            }
        }

        private suspend fun publishArtistReleasesLocked() {
            val all = releasesMutex.withLock { releasesByTarget.values.flatMap { it.releases } }
            publishArtistReleases(all)
        }

        private suspend fun persistReleasesCacheLocked() {
            val snapshot = releasesMutex.withLock { HashMap(releasesByTarget) }
            withContext(Dispatchers.IO) { ArtistReleasesCache.write(snapshot) }
        }

        private fun publishArtistReleases(releases: List<ArtistRelease>) {
            val today = LocalDate.now()
            val tracks = releases.filterIsInstance<ArtistRelease.Song>().map { it.track }
            val records = releases.filterIsInstance<ArtistRelease.Record>().map { it.playlist }
            artistReleases = ArtistRelease.latestOf(tracks, records)
                .filter { release -> release.day?.isAfter(today.plusDays(1)) != true }
        }

        private suspend fun fetchFavoriteArtistReleases(target: FavoriteArtistTarget): List<ArtistRelease>? {
            val today = LocalDate.now()
            return when (target) {
                is FavoriteArtistTarget.Spotify -> fetchSpotifyArtistReleases(target.spotifyId, today)
                is FavoriteArtistTarget.SoundCloud -> fetchSoundCloudArtistReleases(target.artistId, today)
            }
        }

        private suspend fun fetchSpotifyArtistReleases(spotifyId: String, today: LocalDate): List<ArtistRelease>? = coroutineScope {
            val discographyDef = async {
                fetchReleaseData { SpotifyRepository.getArtistDiscographyPage(spotifyId, offset = 0, limit = 100)?.first }
            }
            val overviewDef = async {
                fetchReleaseData { SpotifyRepository.getArtist(spotifyId) }
            }
            val discography = discographyDef.await()
            val artist = overviewDef.await()
            if (discography == null && artist == null) return@coroutineScope null

            val artistFallback = artist?.name?.takeIf { it.isNotBlank() }
            val albums = buildList {
                addAll(discography.orEmpty())
                if (artist != null) {
                    addAll(artist.albums)
                    addAll(artist.singles)
                    addAll(artist.compilations)
                    addAll(artist.popularReleases)
                }
            }
                .sortedByDescending { com.alananasss.kittytune.ui.profile.ReleaseDate.parse(it.releaseDate) != null }
                .distinctBy { it.id }
                .map { album ->
                    val pl = album.toPlaylist()
                    val artistDisplay = album.artistName.takeIf { it.isNotBlank() && it != "Unknown Artist" } ?: artistFallback
                    if (artistDisplay != null) pl.copy(user = pl.user?.copy(username = artistDisplay)) else pl
                }

            ArtistRelease.latestOf(emptyList(), albums)
                .filter { it.day?.isAfter(today.plusDays(1)) != true }
        }

        private suspend fun fetchSoundCloudArtistReleases(artistId: Long, today: LocalDate): List<ArtistRelease>? = coroutineScope {
            val tracksDef = async {
                fetchReleaseData {
                    api.getUserTracks(artistId, limit = 20).collection
                        .filterNotNull()
                        .filter { it.user == null || it.user.id == artistId }
                        .distinctBy { it.id }
                }
            }
            val albumsDef = async {
                api.loadReleaseAlbums(
                    artistId = artistId,
                    limit = 15,
                    recentCutoff = today.minusDays(180),
                )
            }
            val loadedTracks = tracksDef.await()
            val loadedRecords = albumsDef.await()
            if (loadedTracks == null && loadedRecords == null) return@coroutineScope null

            ArtistRelease.latestOf(loadedTracks.orEmpty(), loadedRecords.orEmpty())
                .filter { it.day?.isAfter(today.plusDays(1)) != true }
                .forShelf()
        }

        private suspend fun loadFromCache() = withContext(Dispatchers.Default) {
            try {
                val json = prefs.getString(getHomeCacheKey(), null)
                if (json != null) {
                    val data: HomeCacheData? = gson.fromJson(json, HomeCacheData::class.java)
                    if (data == null) return@withContext
                    userProfile = data.user
                    if (data.sections.isNotEmpty()) {
                        homeSections.clear()
                        data.sections.forEach { section ->
                            val order = section.order
                            val content: List<Any> = if (order != null) {
                                val t = (section.tracks as? List<*>).orEmpty().filterIsInstance<Track>().iterator()
                                val p = (section.playlists as? List<*>).orEmpty().filterIsInstance<Playlist>().iterator()
                                val u = (section.users as? List<*>).orEmpty().filterIsInstance<User>().iterator()
                                val r = (section.reposts as? List<*>).orEmpty().filterIsInstance<com.alananasss.kittytune.domain.CaptionedRepostItem>().iterator()
                                order.mapNotNull { c ->
                                    when (c) {
                                        'T' -> if (t.hasNext()) t.next() else null
                                        'P' -> if (p.hasNext()) p.next() else null
                                        'U' -> if (u.hasNext()) u.next() else null
                                        'R' -> if (r.hasNext()) r.next() else null
                                        else -> null
                                    }
                                }
                            } else when (section.type) {
                                SectionType.TRACKS_ROW -> section.tracks
                                SectionType.STATIONS_ROW -> section.playlists
                                SectionType.ARTISTS_ROW -> section.users
                                SectionType.DISCOVERY_ROW -> section.tracks
                                SectionType.HIGHLIGHT_ROW -> section.tracks
                                SectionType.ARTIST_UPDATES_ROW -> emptyList()
                                SectionType.REPOSTS_ROW -> section.reposts
                            }
                            if (content.isNotEmpty()) {
                                val locTitle = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionTitle(section.title, getApplication())
                                val locSub = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionSubtitle(section.subtitle, getApplication())
                                val notes = section.notes?.takeIf { it.size == content.size }
                                homeSections.add(
                                    HomeSection(
                                        title = locTitle,
                                        subtitle = locSub,
                                        content = content,
                                        type = section.type,
                                        id = section.id,
                                        urn = section.urn,
                                        layout = section.layout,
                                        notes = notes,
                                        filters = section.filters,
                                        promo = section.promo,
                                        rows = section.rows,
                                        columns = section.columns,
                                        action = section.action,
                                    )
                                )
                            }
                        }
                    }
                }
            } catch (e: Exception) { e.printStackTrace() }
        }

        // Reading and parsing the cached home feed on the main thread froze the app's first frames;
        // it is a multi-hundred-millisecond Gson pass over every section. Same call order, off main.

        private fun saveToCache() {
            viewModelScope.launch(Dispatchers.Default) {
                try {
                    val sectionsCache = homeSections.map { section ->
                        HomeSectionCache(
                            title = section.title,
                            subtitle = section.subtitle,
                            type = section.type,
                            tracks = section.content.filterIsInstance<Track>(),
                            playlists = section.content.filterIsInstance<Playlist>(),
                            users = section.content.filterIsInstance<User>(),
                            reposts = section.content.filterIsInstance<com.alananasss.kittytune.domain.CaptionedRepostItem>(),
                            id = section.id,
                            urn = section.urn,
                            layout = section.layout,
                            notes = section.notes,
                            filters = section.filters,
                            promo = section.promo,
                            rows = section.rows,
                            columns = section.columns,
                            action = section.action,
                            order = section.content.joinToString("") { item ->
                                when (item) {
                                    is Track -> "T"
                                    is Playlist -> "P"
                                    is User -> "U"
                                    is com.alananasss.kittytune.domain.CaptionedRepostItem -> "R"
                                    else -> "?"
                                }
                            },
                        )
                    }
                    val data = HomeCacheData(userProfile, sectionsCache)
                    prefs.edit().putString(getHomeCacheKey(), gson.toJson(data)).apply()
                } catch (e: Exception) { e.printStackTrace() }
            }
        }

        private fun extractYoutubeVideoId(url: String): String? {
            val matcher = YOUTUBE_PATTERN.matcher(url)
            return if (matcher.find()) matcher.group() else null
        }

        private fun handleYoutubeUrl(url: String) {
            isSearchLoading = true
            clearSearchResults()
            viewModelScope.launch {
                try {
                    if (url.contains("list=") || url.contains("radio")) {
                        val encodedUrl = java.net.URLEncoder.encode(url, "UTF-8")
                        _navigateTo.emit("playlist_detail/yt_radio:$encodedUrl")
                        clearSearch()
                        isSearchLoading = false
                        return@launch
                    }

                    val videoId = extractYoutubeVideoId(url)
                    if (videoId != null) {
                        val result = withContext(Dispatchers.IO) {
                            try {
                                YouTube.next(WatchEndpoint(videoId = videoId)).getOrNull()
                            } catch (e: Exception) {
                                null
                            }
                        }

                        val item = result?.items?.firstOrNull()

                        val title = item?.title ?: "YouTube Track"
                        val author = item?.artists?.firstOrNull()?.name ?: "YouTube"
                        val art = item?.thumbnail ?: "https://img.youtube.com/vi/$videoId/maxresdefault.jpg"

                        val track = Track(
                            id = kotlin.math.abs(videoId.hashCode().toLong()),
                            title = title,
                            user = User(0L, author, null),
                            artworkUrl = art,
                            durationMs = 0L,
                            permalinkUrl = url,
                            source = "youtube"
                        )

                        _playTrack.emit(track)
                        clearSearch()
                    } else {
                        performSearch(url)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    performSearch(url)
                } finally {
                    isSearchLoading = false
                }
            }
        }

        fun loadData() {
            if (!NetworkUtils.isInternetAvailable(getApplication())) {
                isOfflineMode = true
                isLoading = false
                if (homeSections.isEmpty()) {
                    viewModelScope.launch {
                        loadFromCache()
                        if (homeSections.isEmpty()) {
                            loadOfflineFallbackSections()
                        }
                    }
                }
                return
            }
            isOfflineMode = false

            loadSearchLandingCategories()
            viewModelScope.launch {
                val token = tokenManager.getAccessToken()
                if (token.isNullOrEmpty()) loadGuestData() else loadAuthenticatedData()
            }
        }

        fun loadOfflineFallbackSections() {
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val db = AppDatabase.getDatabase(getApplication()).downloadDao()
                    val downloadedTracks = db.getAllTracksList().filter { it.localAudioPath.isNotEmpty() }
                    val downloadedPlaylists = db.getDownloadedPlaylists().firstOrNull() ?: emptyList<LocalPlaylist>()
                    val savedArtists = db.getAllSavedArtists().firstOrNull() ?: emptyList<LocalArtist>()

                    val sections = mutableListOf<HomeSection>()

                    if (downloadedTracks.isNotEmpty()) {
                        val tracks = downloadedTracks.map { it.toTrack(artworkOverride = it.localArtworkPath.ifEmpty { it.artworkUrl }, isLiked = true) }
                        sections.add(
                            HomeSection(
                                title = getApplication<Application>().getString(R.string.lib_downloads),
                                subtitle = getApplication<Application>().getString(R.string.lib_downloads_subtitle),
                                content = tracks,
                                type = SectionType.TRACKS_ROW,
                                id = "offline_downloads_tracks"
                            )
                        )
                    }

                    if (downloadedPlaylists.isNotEmpty()) {
                        val playlists = downloadedPlaylists.map { local ->
                            Playlist(
                                id = local.id,
                                title = local.title,
                                artworkUrl = local.localCoverPath ?: local.artworkUrl,
                                calculatedArtworkUrl = local.localCoverPath,
                                trackCount = 0,
                                user = User(0, local.artist, null)
                            )
                        }
                        sections.add(
                            HomeSection(
                                title = getApplication<Application>().getString(R.string.lib_playlists),
                                subtitle = getApplication<Application>().getString(R.string.lib_downloads_subtitle),
                                content = playlists,
                                type = SectionType.STATIONS_ROW,
                                id = "offline_downloads_playlists"
                            )
                        )
                    }

                    if (savedArtists.isNotEmpty()) {
                        val artists = savedArtists.map {
                            User(
                                id = it.id,
                                username = it.username,
                                avatarUrl = it.avatarUrl,
                                trackCount = it.trackCount
                            )
                        }
                        sections.add(
                            HomeSection(
                                title = getApplication<Application>().getString(R.string.lib_artists),
                                subtitle = "",
                                content = artists,
                                type = SectionType.ARTISTS_ROW,
                                id = "offline_saved_artists"
                            )
                        )
                    }

                    withContext(Dispatchers.Main) {
                        if (sections.isNotEmpty()) {
                            homeSections.clear()
                            homeSections.addAll(sections)
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        private suspend fun fetchDiscoverySection(localLikes: List<Track>): HomeSection? {
            return try {
                val validSeeds = localLikes.filter { it.id > 0 && (it.source == "soundcloud" || it.source.isNullOrEmpty()) }
                val seedTrack = if (validSeeds.isNotEmpty()) {
                    validSeeds.random()
                } else {
                    api.getCharts(limit = 10).collection.mapNotNull { it.track }.filter { it.id > 0 }.randomOrNull()
                }

                if (seedTrack == null || seedTrack.id <= 0) return null

                val related = api.getRelatedTracks(seedTrack.id, limit = 20)
                val discoveryTracks = related.collection
                    .filter { it.id != seedTrack.id }
                    .shuffled()
                    .take(8)

                if (discoveryTracks.isNotEmpty()) {
                    HomeSection(
                        title = getString(R.string.home_discovery_title),
                        subtitle = getString(R.string.home_discovery_subtitle),
                        content = discoveryTracks,
                        type = SectionType.DISCOVERY_ROW,
                        id = "discovery"
                    )
                } else {
                    null
                }
            } catch (e: Exception) {
                null
            }
        }

        private suspend fun readHomeHistory(): List<HistoryItem> = try {
            historyFlow.first()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            emptyList()
        }

        private suspend fun fetchHistoryBasedSection(history: List<HistoryItem>): HomeSection? {
            return try {
                val recentTracks = history.filter { it.type == "TRACK" }.take(10)
                if (recentTracks.isEmpty()) return null

                val seedItem = recentTracks.random()
                val seedTrack = Track(
                    id = seedItem.numericId,
                    title = seedItem.title,
                    user = User(0L, seedItem.subtitle, null),
                    artworkUrl = seedItem.imageUrl,
                    durationMs = 0L,
                    source = (seedItem.source as? String) ?: "soundcloud",
                    permalinkUrl = seedItem.originalUrl
                )

                coroutineScope {
                    val relatedSCDef = async {
                        try {
                            if (seedTrack.source == "soundcloud") {
                                api.getRelatedTracks(seedTrack.id, limit = 10).collection
                            } else {
                                api.searchTracks(seedTrack.title ?: "", limit = 10).collection
                            }
                        } catch (e: Exception) { emptyList() }
                    }
                    val relatedYTDef = async {
                        fetchYoutubeRecommendations(seedTrack)
                    }

                    val relatedSC = relatedSCDef.await()
                    val relatedYT = relatedYTDef.await()
                    val mixed = (relatedSC + relatedYT).shuffled()

                    if (mixed.isNotEmpty()) {
                        HomeSection(
                            title = getString(R.string.home_section_similar, seedItem.title),
                            subtitle = getString(R.string.home_section_similar_sub),
                            content = mixed,
                            type = SectionType.TRACKS_ROW,
                            id = "similar"
                        )
                    } else null
                }
            } catch (e: Exception) { null }
        }

        private suspend fun fetchPersonalizedSections(sourceTracks: List<Track>, username: String, historyItems: List<HistoryItem>): List<HomeSection> {
            val sections = mutableStateListOf<HomeSection>()

            val recentTracks = historyItems.filter { it.type == "TRACK" }.take(20).map {
                Track(
                    id = it.numericId,
                    title = it.title,
                    artworkUrl = it.imageUrl,
                    durationMs = 0L,
                    user = User(0, it.subtitle, null),
                    source = it.source,
                    permalinkUrl = it.originalUrl
                )
            }

            try {
                coroutineScope {
                    if (recentTracks.isNotEmpty()) {
                        val habitSeeds = recentTracks.distinctBy { it.id }.take(10)
                        val habitStations = habitSeeds.map { track ->
                            val isYoutube = track.source == "youtube" && !track.permalinkUrl.isNullOrEmpty()
                            val isSpotify = track.source == "spotify" || (track.permalinkUrl != null && track.permalinkUrl!!.contains("spotify"))
                            val spotifyTrackId = if (isSpotify) {
                                track.permalink?.ifBlank { null }
                                    ?: track.permalinkUrl?.substringAfter("track/")?.substringBefore("?")?.substringBefore("/")
                                    ?: track.user?.urn?.removePrefix("spotify:track:")
                                    ?: track.id.toString()
                            } else null
                            val permalink = if (isYoutube) {
                                "yt_radio:${track.permalinkUrl}"
                            } else if (isSpotify && spotifyTrackId != null) {
                                "spotify_radio:$spotifyTrackId"
                            } else {
                                "track_station_marker"
                            }
                            Playlist(
                                id = track.id,
                                title = getString(R.string.home_station_track_title, track.title ?: ""),
                                artworkUrl = track.fullResArtwork,
                                calculatedArtworkUrl = null,
                                trackCount = 0,
                                user = track.user,
                                permalinkUrl = permalink
                            )
                        }
                        if (habitStations.isNotEmpty()) {
                            sections.add(HomeSection(getString(R.string.home_habits_title), getString(R.string.home_habits_sub), habitStations, SectionType.STATIONS_ROW, id = "habits"))
                        }
                    }

                    if (sourceTracks.isNotEmpty()) {
                        val rediscoverySeeds = sourceTracks.shuffled().take(10)
                        val rediscoveryStations = rediscoverySeeds.map { track ->
                            val isYoutube = track.source == "youtube" && !track.permalinkUrl.isNullOrEmpty()
                            val isSpotify = track.source == "spotify" || (track.permalinkUrl != null && track.permalinkUrl!!.contains("spotify"))
                            val spotifyTrackId = if (isSpotify) {
                                track.permalink?.ifBlank { null }
                                    ?: track.permalinkUrl?.substringAfter("track/")?.substringBefore("?")?.substringBefore("/")
                                    ?: track.user?.urn?.removePrefix("spotify:track:")
                                    ?: track.id.toString()
                            } else null
                            val permalink = if (isYoutube) {
                                "yt_radio:${track.permalinkUrl}"
                            } else if (isSpotify && spotifyTrackId != null) {
                                "spotify_radio:$spotifyTrackId"
                            } else {
                                "track_station_marker"
                            }
                            Playlist(
                                id = track.id,
                                title = getString(R.string.home_station_track_title, track.title ?: ""),
                                artworkUrl = track.fullResArtwork,
                                calculatedArtworkUrl = null,
                                trackCount = 0,
                                user = track.user,
                                permalinkUrl = permalink
                            )
                        }
                        if (rediscoveryStations.isNotEmpty()) {
                            sections.add(HomeSection(getString(R.string.home_rediscovery_title), getString(R.string.home_rediscovery_sub), rediscoveryStations, SectionType.STATIONS_ROW, id = "rediscover"))
                        }
                    }

                    val recommendedAlbumsDef = async {
                        val finalAlbumList = mutableListOf<Playlist>()
                        try {
                            val favoriteArtistIds = sourceTracks.mapNotNull { it.user?.id }.filter { it > 0 }.distinct().shuffled().take(5)
                            if (favoriteArtistIds.isNotEmpty()) {
                                val artistAlbums = favoriteArtistIds.map { artistId ->
                                    async { try { api.fetchUserAlbumsPageMobile(artistId).collection } catch (e: Exception) { emptyList() } }
                                }.map { it.await() }.flatten()
                                finalAlbumList.addAll(artistAlbums)
                            }

                            val topGenres = sourceTracks.mapNotNull { it.genre }.filter { it.isNotBlank() }
                                .groupingBy { it }.eachCount()
                                .toList().sortedByDescending { it.second }.take(2).map { it.first }

                            if (topGenres.isNotEmpty()) {
                                val genreAlbums = topGenres.map { genre ->
                                    async { try { api.searchAlbumsPageMobile(genre, limit = 5).collection } catch (e: Exception) { emptyList() } }
                                }.map { it.await() }.flatten()
                                finalAlbumList.addAll(genreAlbums)
                            }
                        } catch (e: Exception) {
                            try {
                                val sampleGenres = listOf("Electronic", "Hip-Hop", "Indie", "R&B", "Synthwave", "House", "Pop", "Rock").shuffled().take(2)
                                sampleGenres.forEach { genre ->
                                    finalAlbumList.addAll(api.searchAlbumsPageMobile(genre, limit = 5).collection)
                                }
                            } catch (_: Exception) {}
                        }
                        if (finalAlbumList.isEmpty()) {
                            try {
                                val sampleGenres = listOf("Electronic", "Hip-Hop", "Indie", "R&B", "Synthwave", "House", "Pop", "Rock").shuffled().take(2)
                                sampleGenres.forEach { genre ->
                                    finalAlbumList.addAll(api.searchAlbumsPageMobile(genre, limit = 5).collection)
                                }
                            } catch (_: Exception) {}
                        }
                        finalAlbumList.distinctBy { it.id }.shuffled().take(10)
                    }

                    val artistStationsDef = async {
                        val artistCandidates = sourceTracks.mapNotNull { it.user }
                            .distinctBy { it.id }
                            .filter { it.id > 0 }
                            .shuffled()
                            .take(5)

                        if (artistCandidates.isNotEmpty()) {
                            artistCandidates.map { artist ->
                                Playlist(
                                    id = artist.id,
                                    title = getString(R.string.home_station_artist_title, artist.username ?: ""),
                                    artworkUrl = artist.avatarUrl,
                                    calculatedArtworkUrl = null,
                                    trackCount = 0,
                                    user = artist,
                                    permalinkUrl = "artist_station_marker"
                                )
                            }
                        } else {
                            emptyList()
                        }
                    }

                    val likedByDef = async {
                        val candidateIds = sourceTracks.mapNotNull { it.user?.id }.filter { it > 0 }.distinct().shuffled().take(10)
                        val validatedUsersDeferred = candidateIds.map { userId ->
                            async { try { val userFull = api.getUser(userId); if (userFull.likesCount > 0) userFull else null } catch (e: Exception) { null } }
                        }
                        val validatedUsers = validatedUsersDeferred.mapNotNull { it.await() }

                        if (validatedUsers.isNotEmpty()) {
                            validatedUsers.map { user ->
                                Playlist(
                                    id = user.id,
                                    title = getString(R.string.home_liked_by_user_title, user.username ?: ""),
                                    artworkUrl = user.avatarUrl,
                                    calculatedArtworkUrl = null,
                                    trackCount = user.likesCount,
                                    user = user,
                                    permalinkUrl = "liked_by_marker"
                                )
                            }
                        } else {
                            emptyList()
                        }
                    }

                    val seed1 = sourceTracks.take(10).randomOrNull() ?: sourceTracks.first()
                    val relatedDef1 = async {
                        try {
                            if (seed1.source == "soundcloud" && seed1.id > 0) {
                                api.getRelatedTracks(seed1.id, limit = 10).collection
                            } else {
                                api.searchTracks(seed1.title ?: "", limit = 10).collection
                            }
                        } catch (e: Exception) { emptyList() }
                    }

                    val newCrewDef = async {
                        val artists = sourceTracks.mapNotNull { it.user }.filter { it.id > 0 }.distinctBy { it.id }.shuffled().take(8)
                        val similarArtists = try {
                            val randomLike = sourceTracks.filter { it.id > 0 && it.source == "soundcloud" }.shuffled().firstOrNull()
                            if (randomLike != null) {
                                api.getRelatedTracks(randomLike.id, limit=10).collection.mapNotNull { it.user }.filter { it.id > 0 }
                            } else emptyList()
                        } catch(e:Exception) { emptyList() }
                        (artists + similarArtists).distinctBy { it.id }.shuffled().take(10)
                    }

                    val recommendedAlbums = recommendedAlbumsDef.await()
                    if (recommendedAlbums.isNotEmpty()) {
                        sections.add(HomeSection(getString(R.string.home_albums_for_you), null, recommendedAlbums, SectionType.STATIONS_ROW, id = "albums"))
                    }

                    val artistStations = artistStationsDef.await()
                    if(artistStations.isNotEmpty()){
                        sections.add(HomeSection(getString(R.string.home_discover_stations), getString(R.string.home_section_new_crew_sub), artistStations, SectionType.STATIONS_ROW, id = "stations"))
                    }

                    val likedByItems = likedByDef.await()
                    if (likedByItems.isNotEmpty()) {
                        sections.add(HomeSection(getString(R.string.home_liked_by_section_title), getString(R.string.home_liked_by_section_subtitle), likedByItems, SectionType.STATIONS_ROW, id = "liked_by"))
                    }

                    val related1 = relatedDef1.await()
                    if (related1.isNotEmpty()) sections.add(HomeSection(getString(R.string.home_section_similar, seed1.title ?: ""), getString(R.string.home_section_similar_sub), related1, SectionType.TRACKS_ROW, id = "similar"))

                    val newCrew = newCrewDef.await()
                    if (newCrew.isNotEmpty()) sections.add(HomeSection(getString(R.string.home_section_new_crew), getString(R.string.home_section_new_crew_sub), newCrew, SectionType.ARTISTS_ROW, id = "new_crew"))
                }
            } catch (e: Exception) { e.printStackTrace() }
            return sections
        }

        private suspend fun loadGuestData() {
            try {
                userProfile = null
                com.alananasss.kittytune.data.together.Together.soundCloudAvatarUrl = null
                val localLikes = LikeRepository.likedTracks.value
                val historyItems = readHomeHistory()
                val statsEvents = try { ListeningStatsRepository.getRecentEvents(0L, limit = 30) } catch (e: Exception) { emptyList() }

                val tracksFromStats = statsEvents.mapNotNull { ev ->
                    if (ev.trackId > 0) {
                        Track(
                            id = ev.trackId,
                            title = ev.trackTitle,
                            artworkUrl = ev.artworkUrl,
                            durationMs = 0L,
                            user = if (ev.artistName.isNotEmpty()) User(id = ev.artistId ?: 0L, username = ev.artistName, avatarUrl = ev.artistAvatarUrl) else null,
                            source = ev.source
                        )
                    } else null
                }

                val tracksFromHistory = historyItems.filter { it.type == "TRACK" && it.numericId > 0 }.map { item ->
                    Track(
                        id = item.numericId,
                        title = item.title,
                        artworkUrl = item.imageUrl,
                        durationMs = 0L,
                        user = User(0L, item.subtitle, null),
                        source = item.source,
                        permalinkUrl = item.originalUrl
                    )
                }

                val guestSeedTracks = (localLikes + tracksFromStats + tracksFromHistory).distinctBy { it.id }

                val allSections = mutableListOf<HomeSection>()

                coroutineScope {
                    val genericSectionsDef = async { fetchGenericGuestSections() }
                    val personalSectionsDef = async {
                        if (guestSeedTracks.isNotEmpty()) fetchPersonalizedSections(guestSeedTracks, getString(R.string.guest_user), historyItems) else emptyList()
                    }
                    val historySectionDef = async { fetchHistoryBasedSection(historyItems) }
                    val discoverySectionDef = async { fetchDiscoverySection(guestSeedTracks) }
                    val recommendationsDef = async { fetchTrackRecommendations(guestSeedTracks, historyItems) }

                    val genericSections = genericSectionsDef.await()
                    val personalSections = personalSectionsDef.await()
                    val historySection = historySectionDef.await()
                    val discoverySection = discoverySectionDef.await()
                    val recommendationsSection = recommendationsDef.await()

                    if (discoverySection != null) allSections.add(discoverySection)
                    if (recommendationsSection != null) allSections.add(recommendationsSection)
                    if (historySection != null) allSections.add(historySection)

                    allSections.addAll(personalSections)

                    // Aligned with Desktop: add guest generic shelves directly, avoiding duplicate albums
                    // if personalSections already supplied albums for you.
                    val hasPersonalAlbums = personalSections.any { it.id == "albums" }
                    allSections.addAll(
                        if (hasPersonalAlbums) genericSections.filterNot { it.id == "albums" } else genericSections
                    )
                }

                if (allSections.isNotEmpty()) {
                    val seenTitles = HashSet<String>()
                    val seenKeys = HashSet<String>()
                    val distinct = allSections.filter { s ->
                        seenKeys.add(s.key) && (s.title.isBlank() || seenTitles.add(s.title.lowercase()))
                    }
                    homeSections.clear(); homeSections.addAll(distinct); saveToCache()
                } else {
                    delay(2000)
                    if (homeSections.isEmpty()) loadGuestData()
                }
            } catch (e: Exception) { e.printStackTrace() }
        }

        private suspend fun fetchGenericGuestSections(): List<HomeSection> {
            val sections = mutableListOf<HomeSection>()
            try {
                coroutineScope {
                    val mixedDef = async { runCatching { fetchMixedSelections() }.getOrDefault(emptyList()) }
                    val trendingDef = async {
                        try {
                            api.getCharts(kind = "trending", genre = "soundcloud:genres:all-music").collection.mapNotNull { it.track }
                        } catch (e: Exception) {
                            emptyList()
                        }
                    }
                    val topDef = async {
                        try {
                            api.getCharts(kind = "top", genre = "soundcloud:genres:all-music").collection.mapNotNull { it.track }
                        } catch (e: Exception) {
                            emptyList()
                        }
                    }

                    val mixed = mixedDef.await()
                    if (mixed.isNotEmpty()) sections.addAll(mixed)

                    val trending = trendingDef.await()
                    if (trending.isNotEmpty()) {
                        sections.add(
                            HomeSection(
                                getString(R.string.home_trending),
                                null,
                                trending,
                                SectionType.TRACKS_ROW,
                                id = "trending"
                            )
                        )
                    }

                    val top = topDef.await()
                    if (top.isNotEmpty()) {
                        sections.add(
                            HomeSection(
                                getString(R.string.home_top_charts),
                                null,
                                top,
                                SectionType.TRACKS_ROW,
                                id = "top_charts"
                            )
                        )
                    }

                    val albumsDef = async {
                        val albumList = mutableListOf<Playlist>()
                        try {
                            // 1. Try fetching real albums/EPs from top trending artists
                            val trendingArtistIds = trending.mapNotNull { it.user?.id }.filter { it > 0 }.distinct().shuffled().take(5)
                            if (trendingArtistIds.isNotEmpty()) {
                                val artistAlbumsDeferred = trendingArtistIds.map { artistId ->
                                    async { try { api.fetchUserAlbumsPageMobile(artistId).collection } catch (e: Exception) { emptyList() } }
                                }
                                val artistAlbums = artistAlbumsDeferred.map { it.await() }.flatten()
                                albumList.addAll(artistAlbums)
                            }

                            // 2. If we need more albums, query albums from diverse rotating genres
                            if (albumList.size < 6) {
                                val sampleGenres = listOf("Electronic", "Hip-Hop", "Indie", "R&B", "Synthwave", "House", "Pop", "Rock", "Lo-Fi").shuffled().take(3)
                                val genreAlbumsDeferred = sampleGenres.map { genre ->
                                    async { try { api.searchAlbumsPageMobile(genre, limit = 5).collection } catch (e: Exception) { emptyList() } }
                                }
                                val genreAlbums = genreAlbumsDeferred.map { it.await() }.flatten()
                                albumList.addAll(genreAlbums)
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                        albumList.distinctBy { it.id }.shuffled().take(10)
                    }
                    val hiphopDef = async { try { api.searchTracks("Hip-Hop & Rap", limit = 20).collection } catch (e: Exception) { emptyList() } }
                    val electroDef = async { try { api.searchPlaylistsPageMobile("Electro House 2026", limit = 10).collection } catch (e: Exception) { emptyList() } }
                    val artistsDef = async {
                        try {
                            val l1 = api.searchUsers("Billboard", limit = 5).collection
                            val l2 = api.searchUsers("Official Music", limit = 5).collection
                            (l1 + l2).distinctBy { it.id }.shuffled()
                        } catch (e: Exception) {
                            emptyList()
                        }
                    }
                    val popDef = async { try { api.searchTracks("Pop Music Trending", limit = 20).collection } catch (e: Exception) { emptyList() } }

                    val albums = albumsDef.await()
                    if (albums.isNotEmpty()) {
                        sections.add(
                            HomeSection(
                                getString(R.string.home_albums_for_you),
                                null,
                                albums,
                                SectionType.STATIONS_ROW,
                                id = "albums"
                            )
                        )
                    }
                    val hiphop = hiphopDef.await()
                    if (hiphop.isNotEmpty()) sections.add(HomeSection(getString(R.string.category_genre_hiphop), null, hiphop, SectionType.TRACKS_ROW, id = "guest_hiphop"))
                    val electro = electroDef.await()
                    if (electro.isNotEmpty()) sections.add(HomeSection(getString(R.string.category_genre_electro), null, electro, SectionType.STATIONS_ROW, id = "guest_electro"))
                    val artists = artistsDef.await()
                    if (artists.isNotEmpty()) sections.add(HomeSection(getString(R.string.lib_artists), null, artists, SectionType.ARTISTS_ROW, id = "guest_artists"))
                    val pop = popDef.await()
                    if (pop.isNotEmpty()) sections.add(HomeSection(getString(R.string.category_genre_pop), null, pop, SectionType.TRACKS_ROW, id = "guest_pop"))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return sections
        }

        private suspend fun loadAuthenticatedData() {
            try {
                val me = api.getMePreferMobile()
                userProfile = me
                val pPrefs = com.alananasss.kittytune.data.local.PlayerPreferences(getApplication())
                if (me.consumerPlanTitle != null) {
                    pPrefs.rememberSoundCloudTier(me)
                } else {
                    runCatching { api.getAndroidConfiguration() }.getOrNull()?.let { cfg ->
                        val planId = cfg.consumerPlan?.planId?.lowercase()
                        pPrefs.setSoundCloudGoPlus(planId == "high_tier" || planId == "go_plus")
                    }
                }
                pPrefs.setCachedAvatarUrl(me.avatarUrl)
                com.alananasss.kittytune.data.together.Together.soundCloudAvatarUrl = me.avatarUrl
                val allSections = mutableListOf<HomeSection>()

                coroutineScope {
                    val historySnapshot = async { readHomeHistory() }
                    val streamDef = async {
                        try {
                            api.getMyStream(limit = 40).collection
                        } catch (e: Exception) { emptyList() }
                    }

                    val activitiesDef = async {
                        try {
                            api.getActivities(limit = 40).collection
                        } catch (e: Exception) { emptyList() }
                    }

                    LikeRepository.awaitReady()
                    val localLikes = LikeRepository.likedTracks.value
                    val sourceLikes = if (localLikes.size > 20) localLikes else {
                        try { api.getUserTrackLikes(me.id, limit = 50).collection.map { it.track } } catch(e:Exception) { emptyList() }
                    }


                    val historySectionDef = async { fetchHistoryBasedSection(historySnapshot.await()) }
                    val discoverySectionDef = async { fetchDiscoverySection(sourceLikes) }
                    val recommendationsDef = async { fetchTrackRecommendations(localLikes, historySnapshot.await()) }

                    val sduiDef = async { com.alananasss.kittytune.data.sections.HomeSdui.fetch() }

                    val discoverySection = discoverySectionDef.await()
                    if (discoverySection != null) allSections.add(discoverySection)

                    val sduiSections = sduiDef.await()
                    val sduiHasReposts = sduiSections?.any { it.layout == HomeLayout.REPOSTS } == true

                    val rawStream = streamDef.await()
                    if (rawStream.isNotEmpty()) {
                        streamReleasesSignal.tryEmit(rawStream)
                    }
                    val rawActivities = activitiesDef.await()

                    // 1. Official SoundCloud Captioned Reposts (from /home/query) only when SDUI didn't supply them
                    if (!sduiHasReposts) {
                        val officialRepostsSection = fetchHomeQueryReposts()
                        if (officialRepostsSection != null) {
                            allSections.add(officialRepostsSection)
                        } else {
                            // Fallback: only items that actually have a non-blank caption!
                            val streamReposts = rawStream
                                .filter { it.type == "track-repost" && it.user != null && it.track != null && !it.caption.isNullOrBlank() }
                                .map {
                                    com.alananasss.kittytune.domain.CaptionedRepostItem(
                                        reposter = it.user!!,
                                        track = it.track!!,
                                        caption = it.caption,
                                        createdAt = it.createdAt
                                    )
                                }

                            val activityReposts = rawActivities
                                .filter { it.type == "track-repost" && it.user != null && it.track != null && !it.caption.isNullOrBlank() }
                                .map {
                                    com.alananasss.kittytune.domain.CaptionedRepostItem(
                                        reposter = it.user!!,
                                        track = it.track!!,
                                        caption = it.caption,
                                        createdAt = it.createdAt
                                    )
                                }

                            val friendReposts = (streamReposts + activityReposts)
                                .distinctBy { "${it.reposter.id}_${it.track.id}" }

                            if (friendReposts.isNotEmpty()) {
                                allSections.add(
                                    HomeSection(
                                        title = getString(R.string.home_reposts_from_friends),
                                        subtitle = null,
                                        content = friendReposts,
                                        type = SectionType.REPOSTS_ROW,
                                        id = "reposts_from_friends"
                                    )
                                )
                            }
                        }
                    }

                    val streamTracks = rawStream
                        .filter { it.type == "track" || it.type == "track-repost" }
                        .mapNotNull { it.track }
                        .distinctBy { it.id }

                    if (streamTracks.isNotEmpty()) {
                        allSections.add(HomeSection(getString(R.string.home_stream), null, streamTracks, SectionType.HIGHLIGHT_ROW, id = "stream"))
                    }

                    val recommendationsSection = recommendationsDef.await()
                    if (recommendationsSection != null) allSections.add(recommendationsSection)

                    val historySection = historySectionDef.await()
                    if (historySection != null) allSections.add(historySection)

                    if (sourceLikes.isNotEmpty()) {
                        val personalSections = fetchPersonalizedSections(sourceLikes, me.username ?: getString(R.string.unknown_user), historySnapshot.await())
                        allSections.addAll(personalSections)
                    }

                    // SoundCloud's own GraphQL SDUI home when available, lazy mixed-selections fallback otherwise.
                    val soundCloudSections = sduiSections ?: fetchMixedSelections()
                    if (soundCloudSections.isNotEmpty()) {
                        val hasReposts = allSections.any { it.id == "reposts_from_friends" || it.type == SectionType.REPOSTS_ROW }
                        val toAdd = if (hasReposts) {
                            soundCloudSections.filterNot { it.id == "reposts_from_friends" || it.type == SectionType.REPOSTS_ROW }
                        } else {
                            soundCloudSections
                        }
                        if (toAdd.isNotEmpty()) {
                            val insertIndex = if (allSections.isNotEmpty()) 1.coerceAtMost(allSections.size) else 0
                            allSections.addAll(insertIndex, toAdd)
                        }
                    }
                }

                // One shelf per name: SoundCloud's own comes first because it was inserted near the top.
                val seenTitles = HashSet<String>()
                val seenKeys = HashSet<String>()
                val distinct = allSections.filter { section ->
                    seenKeys.add(section.key) && (section.title.isBlank() || seenTitles.add(section.title.lowercase()))
                }

                if (distinct.isNotEmpty()) {
                    homeSections.clear()
                    homeSections.addAll(distinct)
                    saveToCache()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        private suspend fun fetchTrackRecommendations(localLikes: List<Track>, historyItems: List<HistoryItem>): HomeSection? {
            return try {

                val seedTracks = mutableListOf<Track>()
                seedTracks.addAll(localLikes.filter { it.id > 0 && (it.source == "soundcloud" || it.source.isNullOrEmpty()) })
                seedTracks.addAll(historyItems
                    .filter { it.type == "TRACK" && it.numericId > 0 && (it.source == "soundcloud" || it.source.isNullOrEmpty()) }
                    .map {
                        Track(id = it.numericId, title = it.title, user = null, artworkUrl = null, durationMs = 0L)
                    }
                )

                if (seedTracks.isEmpty()) return null

                val seedsToUse = seedTracks.distinctBy { it.id }.shuffled().take(5)

                val recommendedTracks = coroutineScope {
                    val tasks = seedsToUse.map { seed ->
                        async {
                            try {
                                api.getRelatedTracks(seed.id, limit = 20).collection
                            } catch (e: Exception) {
                                emptyList<Track>()
                            }
                        }
                    }
                    tasks.awaitAll().flatten()
                }

                val likedIds = localLikes.map { it.id }.toSet()
                val historyIds = historyItems.map { it.numericId }.toSet()

                val finalTracks = recommendedTracks
                    .distinctBy { it.id }
                    .filter { !likedIds.contains(it.id) && !historyIds.contains(it.id) }
                    .shuffled()
                    .take(20)

                if (finalTracks.isNotEmpty()) {
                    HomeSection(
                        title = getString(R.string.home_recommended_tracks),
                        subtitle = getString(R.string.home_recommended_tracks_sub),
                        content = finalTracks,
                        type = SectionType.TRACKS_ROW,
                        id = "recommended"
                    )
                } else {
                    null
                }
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }

        /** The section whose genre chip is being applied, so its chips can show it is loading. */
        var replacingSectionKey by mutableStateOf<String?>(null)
            private set

        /**
         * A genre chip of SoundCloud's "Trending by genre": the same section, asked again with the chip's params,
         * replaces the one on the page. Nothing changes if the answer does not come.
         */
        fun applyHomeFilter(section: HomeSection, filter: HomeFilter) {
            if (filter.selected || replacingSectionKey != null) return
            replacingSectionKey = section.key
            viewModelScope.launch {
                try {
                    val fresh = com.alananasss.kittytune.data.sections.HomeSdui.replace(filter.params) ?: return@launch
                    val index = homeSections.indexOfFirst { it.key == section.key }
                    if (index >= 0) {
                        homeSections[index] = fresh.copy(title = section.title, subtitle = section.subtitle)
                        saveToCache()
                    }
                } finally {
                    replacingSectionKey = null
                }
            }
        }

        private suspend fun fetchMixedSelections(): List<HomeSection> {
            val sections = mutableListOf<HomeSection>()
            try {
                val response = api.getMixedSelections(limit = 20)
                for (selection in response.collection) {
                    if (selection.items?.collection.isNullOrEmpty()) continue
                    if (selection.urn?.contains("recently-played", ignoreCase = true) == true || 
                        selection.id?.contains("recently-played", ignoreCase = true) == true ||
                        selection.title?.equals("Recently Played", ignoreCase = true) == true) {
                        continue
                    }
                    val parsedItems = mutableListOf<Any>()

                    for (itemJson in selection.items.collection ?: emptyList()) {
                        try {
                            val jsonObj = itemJson.asJsonObject
                            val actualObj = if (jsonObj.has("item")) jsonObj.getAsJsonObject("item") else jsonObj

                            val kind = actualObj.get("kind")?.asString
                            when (kind) {
                                "track" -> parsedItems.add(gson.fromJson(actualObj, Track::class.java))
                                "track-repost", "repost" -> {
                                    val track = (if (actualObj.has("track")) actualObj.getAsJsonObject("track") else null)?.let { gson.fromJson(it, Track::class.java) }
                                    val user = (if (actualObj.has("reposter")) actualObj.getAsJsonObject("reposter") else actualObj.getAsJsonObject("user"))?.let { gson.fromJson(it, User::class.java) }
                                    val caption = actualObj.get("caption")?.asString
                                    val createdAt = actualObj.get("created_at")?.asString
                                    if (track != null && user != null && !caption.isNullOrBlank()) {
                                        parsedItems.add(com.alananasss.kittytune.domain.CaptionedRepostItem(user, track, caption, createdAt))
                                    }
                                }
                                "playlist", "system-playlist" -> {
                                    val pl = gson.fromJson(actualObj, Playlist::class.java)
                                    val locPlTitle = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionTitle(pl.title, getApplication())
                                    val locPlDesc = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionSubtitle(pl.description, getApplication())
                                    parsedItems.add(pl.copy(title = locPlTitle, description = locPlDesc))
                                }
                                "user" -> parsedItems.add(gson.fromJson(actualObj, User::class.java))
                            }
                        } catch (e: Exception) { e.printStackTrace() }
                    }

                    if (parsedItems.isNotEmpty()) {
                        val tracks = parsedItems.filterIsInstance<Track>()
                        val playlists = parsedItems.filterIsInstance<Playlist>()
                        val users = parsedItems.filterIsInstance<User>()
                        val reposts = parsedItems.filterIsInstance<com.alananasss.kittytune.domain.CaptionedRepostItem>()

                        val isLatest = selection.title?.contains("follow", ignoreCase = true) == true || 
                                       selection.id?.contains("follow", ignoreCase = true) == true ||
                                       selection.urn?.contains("follow", ignoreCase = true) == true

                        val rawTitle = selection.title ?: "Selection"
                        val rawDesc = selection.description
                        val locSectionTitle = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionTitle(rawTitle, getApplication())
                        val locSectionDesc = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionSubtitle(rawDesc, getApplication())

                        val derivedId = when {
                            rawTitle.contains("repost", ignoreCase = true) || rawTitle.contains("vos amis", ignoreCase = true) || rawTitle.contains("from friends", ignoreCase = true) -> "reposts_from_friends"
                            rawTitle.contains("discover", ignoreCase = true) || rawTitle.contains("station", ignoreCase = true) -> "stations"
                            rawTitle.contains("more of what you like", ignoreCase = true) -> "more_of_what_you_like"
                            rawTitle.contains("mixed for", ignoreCase = true) -> "mixed_for"
                            rawTitle.contains("trending", ignoreCase = true) -> "trending_by_genre"
                            rawTitle.contains("artists to watch", ignoreCase = true) -> "artists_to_watch"
                            rawTitle.contains("made for you", ignoreCase = true) -> "made_for_you"
                            rawTitle.contains("curated by soundcloud", ignoreCase = true) -> "curated_by_soundcloud"
                            rawTitle.contains("liked by", ignoreCase = true) -> "liked_by"
                            else -> selection.id ?: selection.urn
                        }

                        val selectionUrn = selection.urn ?: selection.id
                        if (reposts.isNotEmpty()) {
                            sections.add(HomeSection(locSectionTitle, locSectionDesc, reposts, SectionType.REPOSTS_ROW, "reposts_from_friends", urn = selectionUrn))
                        } else if (tracks.isNotEmpty() && playlists.isEmpty() && users.isEmpty()) {
                            sections.add(HomeSection(locSectionTitle, locSectionDesc, tracks, if (isLatest) SectionType.HIGHLIGHT_ROW else SectionType.TRACKS_ROW, derivedId, urn = selectionUrn))
                        } else if (playlists.isNotEmpty() && tracks.isEmpty() && users.isEmpty()) {
                            sections.add(HomeSection(locSectionTitle, locSectionDesc, playlists, SectionType.STATIONS_ROW, derivedId, urn = selectionUrn))
                        } else if (users.isNotEmpty() && tracks.isEmpty() && playlists.isEmpty()) {
                            sections.add(HomeSection(locSectionTitle, locSectionDesc, users, SectionType.ARTISTS_ROW, derivedId, urn = selectionUrn))
                        } else {
                            if (tracks.isNotEmpty()) {
                                sections.add(HomeSection(locSectionTitle, locSectionDesc, tracks, if (isLatest) SectionType.HIGHLIGHT_ROW else SectionType.TRACKS_ROW, derivedId, urn = selectionUrn))
                            } else if (playlists.isNotEmpty()) {
                                sections.add(HomeSection(locSectionTitle, locSectionDesc, playlists, SectionType.STATIONS_ROW, derivedId, urn = selectionUrn))
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return sections
        }

        private suspend fun fetchHomeQueryReposts(): HomeSection? {
            return try {
                val json = api.getHomeQuery()
                val sections = json.getAsJsonArray("sections") ?: return null
                val entities = json.getAsJsonObject("entities") ?: return null

                var targetSection: com.google.gson.JsonObject? = null
                for (secEl in sections) {
                    val sec = secEl.asJsonObject
                    val dataObj = sec.getAsJsonObject("data") ?: continue
                    val secType = dataObj.get("type")?.asString
                    val secTitle = dataObj.get("title")?.asString ?: ""
                    if (secType == "reposts_carousel" || 
                        secTitle.contains("reposts by people you follow", ignoreCase = true) ||
                        secTitle.contains("repost de vos amis", ignoreCase = true) ||
                        (secTitle.contains("repost", ignoreCase = true) && (secTitle.contains("follow", ignoreCase = true) || secTitle.contains("amis", ignoreCase = true) || secTitle.contains("friend", ignoreCase = true)))) {
                        targetSection = sec
                        break
                    }
                }

                val target = targetSection ?: return null
                val dataObj = target.getAsJsonObject("data") ?: return null
                val rawTitle = dataObj.get("title")?.asString ?: getString(R.string.home_reposts_from_friends)
                val rawDesc = dataObj.get("subtitle")?.asString
                val resultsArr = dataObj.getAsJsonArray("results") ?: return null

                val parsedReposts = mutableListOf<com.alananasss.kittytune.domain.CaptionedRepostItem>()
                for (urnEl in resultsArr) {
                    val urn = urnEl.asString
                    val entity = entities.getAsJsonObject(urn) ?: continue
                    val trData = entity.getAsJsonObject("data") ?: continue
                    val tr = if (trData.has("track_repost")) trData.getAsJsonObject("track_repost") else trData

                    val caption = tr.get("caption")?.asString
                    if (caption.isNullOrBlank()) continue

                    val createdAt = tr.get("created_at")?.asString

                    val reposterObj = tr.getAsJsonObject("reposter") ?: continue
                    val reposterUrn = reposterObj.get("urn")?.asString ?: ""
                    val reposterId = reposterObj.get("id")?.asLong
                        ?: reposterUrn.removePrefix("soundcloud:users:").toLongOrNull()
                        ?: 0L
                    val reposter = com.alananasss.kittytune.domain.User(
                        id = reposterId,
                        username = reposterObj.get("username")?.asString ?: getString(R.string.unknown_user),
                        avatarUrl = reposterObj.get("avatar_url")?.asString,
                        verified = reposterObj.get("verified")?.asBoolean ?: false
                    )

                    val trackObj = tr.getAsJsonObject("track") ?: continue
                    val trackUrn = trackObj.get("urn")?.asString ?: ""
                    val trackId = trackObj.get("id")?.asLong
                        ?: trackUrn.removePrefix("soundcloud:tracks:").toLongOrNull()
                        ?: 0L
                    trackObj.addProperty("id", trackId)

                    val artworkTemplate = trackObj.get("artwork_url_template")?.asString
                    if (artworkTemplate != null && !trackObj.has("artwork_url")) {
                        trackObj.addProperty("artwork_url", artworkTemplate.replace("{size}", "t500x500"))
                    }

                    val embeddedUser = trackObj.getAsJsonObject("_embedded")?.getAsJsonObject("user")
                    if (embeddedUser != null && !trackObj.has("user")) {
                        val userUrn = embeddedUser.get("urn")?.asString ?: ""
                        val userId = userUrn.removePrefix("soundcloud:users:").toLongOrNull() ?: 0L
                        embeddedUser.addProperty("id", userId)
                        trackObj.add("user", embeddedUser)
                    }

                    val track = try {
                        gson.fromJson(trackObj, com.alananasss.kittytune.domain.Track::class.java)
                    } catch (e: Exception) {
                        null
                    }

                    if (track != null) {
                        parsedReposts.add(
                            com.alananasss.kittytune.domain.CaptionedRepostItem(
                                reposter = reposter,
                                track = track,
                                caption = caption,
                                createdAt = createdAt
                            )
                        )
                    }
                }

                if (parsedReposts.isNotEmpty()) {
                    val locTitle = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionTitle(rawTitle, getApplication())
                    val locDesc = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionSubtitle(rawDesc, getApplication())
                    HomeSection(
                        title = locTitle,
                        subtitle = locDesc,
                        content = parsedReposts,
                        type = SectionType.REPOSTS_ROW,
                        id = "reposts_from_friends"
                    )
                } else null
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }

        private fun getIconForGenre(genre: String): ImageVector {
            val lowerCaseGenre = genre.lowercase(Locale.ROOT)
            return when {
                "phonk" in lowerCaseGenre -> Icons.Rounded.TimeToLeave
                "rock" in lowerCaseGenre -> Icons.Rounded.Whatshot
                "hip hop" in lowerCaseGenre || "rap" in lowerCaseGenre -> Icons.Rounded.Mic
                "house" in lowerCaseGenre || "techno" in lowerCaseGenre || "edm" in lowerCaseGenre -> Icons.Rounded.Nightlife
                "ambient" in lowerCaseGenre || "lo-fi" in lowerCaseGenre || "lofi" in lowerCaseGenre -> Icons.Rounded.Spa
                else -> Icons.Rounded.MusicNote
            }
        }

        private fun parseSoundCloudTags(tagList: String?): List<String> {
            if (tagList.isNullOrBlank()) return emptyList()
            val tags = mutableListOf<String>()
            val pattern = Pattern.compile("\"([^\"]*)\"|(\\S+)")
            val matcher = pattern.matcher(tagList)
            while (matcher.find()) {
                if (matcher.group(1) != null) {
                    tags.add(matcher.group(1)!!)
                } else {
                    tags.add(matcher.group(2)!!)
                }
            }
            return tags
        }

        private suspend fun generatePersonalizedCategories(
            tags: List<Triple<Long, String?, String?>>,
        ) {
            // HistoryItem has neither genre nor tags. Only the first 20 likes contribute.
            withContext(Dispatchers.Default) {
                val allTags = mutableListOf<String>()
                val excludedTags = setOf("music", "audio", "soundcloud", "song", "trap", "remix")

                tags.forEach { (_, genreTag, tagList) ->
                    genreTag?.let { genre ->
                        if (genre.isNotBlank() && genre.length > 2 && !excludedTags.contains(genre.lowercase(Locale.ROOT))) {
                            allTags.add(genre.trim())
                        }
                    }
                    tagList?.let { tags ->
                        parseSoundCloudTags(tags).forEach { tag ->
                            if (tag.isNotBlank() && tag.length > 2 && !excludedTags.contains(tag.lowercase(Locale.ROOT))) {
                                allTags.add(tag.trim())
                            }
                        }
                    }
                }

                val topTags = allTags
                    .groupingBy { it.lowercase(Locale.ROOT) }
                    .eachCount()
                    .toList()
                    .sortedByDescending { it.second }
                    .take(10)
                    .map { it.first }

                val newCategories = topTags.map { tag ->
                    SearchCategory(
                        id = tag,
                        title = tag.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() },
                        query = tag,
                        icon = getIconForGenre(tag)
                    )
                }
                withContext(Dispatchers.Main) {
                    personalizedCategories.clear()
                    personalizedCategories.addAll(newCategories)
                }
            }
        }
    }

