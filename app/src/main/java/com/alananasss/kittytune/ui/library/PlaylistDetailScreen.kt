package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.data.fetchTrackBatches
import com.alananasss.kittytune.audio.haptics.performAppHaptic
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable
import com.alananasss.kittytune.ui.common.hapticCombinedClickable
import com.alananasss.kittytune.ui.common.rememberAppHaptics
import com.alananasss.kittytune.ui.game.SnakeGameLauncher
import com.alananasss.kittytune.ui.game.SnakeGameMode
import com.alananasss.kittytune.ui.game.SnakeGameRequest
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import android.provider.MediaStore
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.view.HapticFeedbackConstants
import android.widget.Toast
import com.alananasss.kittytune.utils.GifUtils
import kotlinx.coroutines.flow.first
import com.alananasss.kittytune.utils.formatPlaylistTotalDuration
import com.alananasss.kittytune.data.network.PlaylistSecretTokenStore
import com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository
import com.alananasss.kittytune.data.network.artistStationUrn
import com.alananasss.kittytune.data.network.fetchTracksByIdStringMobile
import com.alananasss.kittytune.data.network.fetchTracksByIdsMobile
import com.alananasss.kittytune.data.network.getMePreferMobile
import com.alananasss.kittytune.data.network.getPlaylistByUrnMobile
import com.alananasss.kittytune.data.network.getPlaylistMobile
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import com.alananasss.kittytune.data.network.getPlaylistResultMobile
import com.alananasss.kittytune.data.network.playlistUrnForId
import com.alananasss.kittytune.data.network.resolvePlaylistMobile
import com.alananasss.kittytune.data.network.trackStationUrn
import com.alananasss.kittytune.data.HistoryRepository
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.alananasss.kittytune.ui.upload.TrackArtworkCropDialog
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.alananasss.kittytune.ui.common.viewableCover
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.theme.meltsIntoPage
import com.alananasss.kittytune.ui.theme.solidBackground
import com.alananasss.kittytune.data.AutoDownloadLibrary
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.LocalPlaylistCopy
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.LocalTrack
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.domain.PlaylistUpdateRequest
import com.alananasss.kittytune.domain.getHighResAvatarUrl
import com.alananasss.kittytune.ui.common.ShimmerBox
import com.alananasss.kittytune.ui.common.ShimmerCircle
import com.alananasss.kittytune.ui.common.ShimmerConnectedButtons
import com.alananasss.kittytune.ui.common.ShimmerHost
import com.alananasss.kittytune.ui.common.ShimmerLine
import com.alananasss.kittytune.ui.common.ShimmerTone
import com.alananasss.kittytune.ui.common.TrackListItemShimmer
import com.alananasss.kittytune.ui.common.MiniSocialProofAvatars
import com.alananasss.kittytune.ui.common.LocalPlayNextHandler
import com.alananasss.kittytune.ui.common.LocalTrackSwipeAction
import com.alananasss.kittytune.ui.common.SwipeToDeleteItem
import com.alananasss.kittytune.ui.common.SwipeToPlayNextItem
import com.alananasss.kittytune.data.local.TrackSwipeAction
import com.alananasss.kittytune.data.SocialProofRepository
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.ui.player.PlayerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import java.io.File
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import com.alananasss.kittytune.data.local.toTrack
import com.alananasss.kittytune.audio.automix.TransitionPlan
import com.alananasss.kittytune.audio.automix.TransitionPreset
import com.alananasss.kittytune.audio.automix.TransitionStore
import com.alananasss.kittytune.ui.player.mix.CamelotKeyBadge
import com.alananasss.kittytune.ui.player.mix.EditTransitionScreen
import com.alananasss.kittytune.ui.player.mix.TransitionPlayheadColor
import com.alananasss.kittytune.ui.player.mix.transitionPresetIcon
import com.alananasss.kittytune.ui.player.mix.transitionPresetTitle
import com.alananasss.kittytune.utils.makeTimeString


enum class TrackSortBy {
    RECENTLY_ADDED, FIRST_ADDED, TITLE_AZ, ARTIST_AZ
}

/**
 * What a Mix-mode row renders to the right of the track title: the analyzed tempo on the first
 * line, the Camelot badge (coloured by the wheel) plus the track's duration on the second.
 * [fit] is the harmonic fit against the currently playing track — kept for future colouring
 * of the whole card, not just the badge.
 */
data class MixBadgeUi(
    val bpm: Int,
    val camelot: String?,
    val fit: com.alananasss.kittytune.data.mix.MixPlaylistAnalyzer.MixKeyFit,
    val durationMs: Long?,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: String,
    onBackClick: () -> Unit,
    onNavigate: (String) -> Unit,
    playerViewModel: PlayerViewModel,
    youtubeRadioViewModel: YoutubeRadioViewModel = viewModel()
) {
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    val api = remember { RetrofitClient.create(context) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val prefs = remember { com.alananasss.kittytune.data.local.PlayerPreferences(context) }
    val showTotalDuration by remember(prefs) { prefs.getShowPlaylistTotalDurationFlow() }.collectAsState(initial = prefs.getShowPlaylistTotalDuration())
    val trackRemovalMethod by remember(prefs) { prefs.getTrackRemovalMethodFlow() }.collectAsState(initial = prefs.getTrackRemovalMethod())
    val trackSwipeAction by remember(prefs) { prefs.getTrackSwipeActionFlow() }.collectAsState(initial = prefs.getTrackSwipeAction())
    val isSwipeRemovalEnabled = trackRemovalMethod.isSwipeEnabled && trackSwipeAction == TrackSwipeAction.REMOVE
    val isTrackRemovalAllowed = trackRemovalMethod.isRemovalAllowed
    val storageTrigger by DownloadManager.storageTrigger.collectAsState()
    val isYoutubeRadio = playlistId.startsWith("yt_radio:")
    val isGuest = remember { TokenManager(context).isGuestMode() }
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val debouncedStorageTrigger by DownloadManager.debouncedStorageTrigger.collectAsState(0)

    val cachedSnapshot = remember(playlistId) { PlaylistDetailCache.get(playlistId) }
    val tracks = remember(playlistId) {
        mutableStateListOf<Track>().apply {
            if (cachedSnapshot != null) addAll(cachedSnapshot.tracks)
        }
    }
    val downloadedPlaylists = remember { mutableStateListOf<Playlist>() }

    val likedTracksRepo by LikeRepository.likedTracks.collectAsState()
    val likedPlaylistsRepo by LikeRepository.likedPlaylists.collectAsState()
    var isAlbum by remember(playlistId) { mutableStateOf(cachedSnapshot?.isAlbum ?: false) }

    var playlistTitle by remember(playlistId) { mutableStateOf(cachedSnapshot?.playlistTitle ?: "") }
    var isNotFound by remember(playlistId) { mutableStateOf(false) }
    var playlistSharing by remember(playlistId) { mutableStateOf<String?>(cachedSnapshot?.playlistSharing) }
    var playlistCover by remember(playlistId) { mutableStateOf<String?>(cachedSnapshot?.playlistCover) }
    var coverUpdateKey by remember { mutableLongStateOf(0L) }
    var playlistDescription by remember(playlistId) { mutableStateOf<String?>(cachedSnapshot?.playlistDescription) }
    var playlistTagList by remember(playlistId) { mutableStateOf<String?>(cachedSnapshot?.playlistTagList) }
    var playlistGenre by remember(playlistId) { mutableStateOf<String?>(cachedSnapshot?.playlistGenre) }
    var playlistSetType by remember(playlistId) { mutableStateOf<String?>(cachedSnapshot?.playlistSetType) }
    var playlistReleaseDate by remember(playlistId) { mutableStateOf<String?>(cachedSnapshot?.playlistReleaseDate) }
    var playlistCountdown by remember(playlistId) { mutableStateOf(cachedSnapshot?.playlistCountdown) }
    var playlistPermalink by remember(playlistId) { mutableStateOf<String?>(cachedSnapshot?.playlistPermalink) }
    var playlistUrn by remember(playlistId) { mutableStateOf<String?>(cachedSnapshot?.playlistUrn) }
    var playlistLikes by remember(playlistId) { mutableStateOf<Int?>(cachedSnapshot?.playlistLikes) }
    var playlistReposts by remember(playlistId) { mutableStateOf<Int?>(cachedSnapshot?.playlistReposts) }
    var playlistUpdated by remember(playlistId) { mutableStateOf<String?>(com.alananasss.kittytune.data.network.normalizeSoundCloudTimestampOrNull(cachedSnapshot?.playlistUpdated)) }
    var playlistDurationMs by remember(playlistId) { mutableStateOf<Long?>(cachedSnapshot?.playlistDurationMs) }
    var playlistUser by remember(playlistId) { mutableStateOf<User?>(cachedSnapshot?.playlistUser) }
    var playlistArtists by remember(playlistId) { mutableStateOf<List<com.alananasss.kittytune.data.spotify.SpotifyArtistRef>>(cachedSnapshot?.playlistArtists ?: emptyList()) }
    var isLoading by remember(playlistId) { mutableStateOf(cachedSnapshot == null) }
    var defaultIcon by remember { mutableStateOf<ImageVector?>(null) }
    // True when this radio was already saved to the library, so its snapshot is
    // shown instead of replacing it with a fresh (and potentially empty) fetch.
    var hasSavedRadio by remember(playlistId) { mutableStateOf(false) }

    val downloadProgress by DownloadManager.downloadProgress.collectAsState()
    val downloadBatches by DownloadManager.batches.collectAsState()
    val downloadedIds by DownloadManager.downloadedIds.collectAsState()



    val isDownloadedView = playlistId.startsWith("downloaded_section:")
    val isDeezerArtist = playlistId.startsWith("deezer:artist:")
    val isTidalArtist = playlistId.startsWith("tidal:artist:")
    val isQobuzArtist = playlistId.startsWith("qobuz:artist:")
    val isArtistStation = playlistId.startsWith("station_artist:")
    val isYoutubeArtist = playlistId.startsWith("youtube:artist:")
    val isArtistView = isYoutubeArtist || isDeezerArtist || isTidalArtist || isQobuzArtist || isArtistStation



    val decodedPlaylistId = remember(playlistId) {
        try {
            java.net.URLDecoder.decode(playlistId, "UTF-8")
        } catch (_: Exception) {
            playlistId
        }
    }

    /**
     * Display and provider-agnostic key for this route.
     *
     * Kept byte-for-byte as it has always been computed, because [stableId] is
     * derived from it and indexes the local download database. Normalizing it
     * "properly" would change every hash and orphan playlists the user already
     * downloaded, so it stays a frozen key rather than a source of truth.
     *
     * Spotify ids are NOT read from here. They go through [SpotifyRepository],
     * which normalizes them in one place via SpotifyIds; passing a half-stripped
     * string down here is what used to ship `spotify:playlist:playlist:<id>`
     * upstream and render an empty playlist.
     */
    val cleanIdStr = decodedPlaylistId
        .replace("spotify_playlist:", "")
        .replace("youtube:album:", "")
        .replace("youtube:playlist:", "")
        .replace("youtube:artist:", "")
        .replace("spotify_album:", "")
        .replace("spotify_radio:", "")
        .replace("station_spotify:", "")
        .replace("spotify:", "")
        .replace("deezer:album:", "")
        .replace("deezer:playlist:", "")
        .replace("deezer:artist:", "")
        .replace("deezer_radio:", "")
        .replace("tidal:album:", "")
        .replace("tidal:playlist:", "")
        .replace("tidal:artist:", "")
        .replace("tidal_radio:", "")
        .replace("qobuz:album:", "")
        .replace("qobuz:playlist:", "")
        .replace("qobuz:artist:", "")
        .replace("qobuz_radio:", "")
        .replace("station:", "")
        .replace("station_artist:", "")
        .replace("liked_by:", "")
        .replace("local_playlist:", "")
        .replace("yt_radio:", "")
        .replace("downloaded_section:", "")
        .replace("system_playlist:", "")

    val currentIdLong = cleanIdStr.toLongOrNull() ?: 0L

    val isSystemPlaylistRoute = playlistId.startsWith("system_playlist:") ||
            decodedPlaylistId.startsWith("system_playlist:") ||
            cleanIdStr.startsWith("soundcloud:system-playlists:") ||
            cleanIdStr.contains("discover/sets/") ||
            cleanIdStr.contains("your-playback")

    /**
     * Canonical id for external providers.
     *
     * Search/home build playlist ids with the provider-canonical hash
     * (SpotifyModels, DeezerSearchRepository, ...), while this screen used to
     * hash the cleaned route (`abs(cleanId.hashCode())`, or the raw numeric id
     * for Deezer). Same Spotify playlist therefore had two ids depending on
     * where it was liked from. External routes now use the canonical hash so
     * one playlist is one library entry; SoundCloud keeps the historic logic.
     */
    val suggestions = remember(currentIdLong) { PlaylistSuggestions(currentIdLong) }
    val stableId = remember(playlistId, cleanIdStr, currentIdLong, isSystemPlaylistRoute) {
        val lowerRoute = decodedPlaylistId.lowercase()
        when {
            lowerRoute.startsWith("spotify:album:") || lowerRoute.startsWith("spotify_album:") -> {
                val raw = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(decodedPlaylistId).trim()
                if (raw.isNotEmpty()) com.alananasss.kittytune.data.local.ExternalPlaylists.spotifyStableId(raw)
                else if (currentIdLong != 0L && !isSystemPlaylistRoute) currentIdLong else kotlin.math.abs(cleanIdStr.hashCode().toLong())
            }
            lowerRoute.startsWith("spotify:playlist:") || lowerRoute.startsWith("spotify_playlist:") -> {
                val raw = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(decodedPlaylistId).trim()
                if (raw.isNotEmpty()) com.alananasss.kittytune.data.local.ExternalPlaylists.spotifyStableId(raw)
                else if (currentIdLong != 0L && !isSystemPlaylistRoute) currentIdLong else kotlin.math.abs(cleanIdStr.hashCode().toLong())
            }
            lowerRoute.startsWith("spotify_radio:") || lowerRoute.startsWith("station_spotify:") -> {
                val raw = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(decodedPlaylistId).trim()
                if (raw.isNotEmpty()) com.alananasss.kittytune.data.local.ExternalPlaylists.spotifyStableId(raw)
                else if (currentIdLong != 0L && !isSystemPlaylistRoute) currentIdLong else kotlin.math.abs(cleanIdStr.hashCode().toLong())
            }
            lowerRoute.startsWith("deezer:playlist:") -> {
                if (cleanIdStr.isNotEmpty()) com.alananasss.kittytune.data.local.ExternalPlaylists.deezerPlaylistStableId(cleanIdStr)
                else if (currentIdLong != 0L && !isSystemPlaylistRoute) currentIdLong else kotlin.math.abs(cleanIdStr.hashCode().toLong())
            }
            lowerRoute.startsWith("deezer:album:") -> {
                if (cleanIdStr.isNotEmpty()) com.alananasss.kittytune.data.local.ExternalPlaylists.deezerAlbumStableId(cleanIdStr)
                else if (currentIdLong != 0L && !isSystemPlaylistRoute) currentIdLong else kotlin.math.abs(cleanIdStr.hashCode().toLong())
            }
            lowerRoute.startsWith("tidal:playlist:") -> {
                if (cleanIdStr.isNotEmpty()) com.alananasss.kittytune.data.local.ExternalPlaylists.tidalPlaylistStableId(cleanIdStr)
                else if (currentIdLong != 0L && !isSystemPlaylistRoute) currentIdLong else kotlin.math.abs(cleanIdStr.hashCode().toLong())
            }
            lowerRoute.startsWith("tidal:album:") -> {
                if (cleanIdStr.isNotEmpty()) com.alananasss.kittytune.data.local.ExternalPlaylists.tidalAlbumStableId(cleanIdStr)
                else if (currentIdLong != 0L && !isSystemPlaylistRoute) currentIdLong else kotlin.math.abs(cleanIdStr.hashCode().toLong())
            }
            lowerRoute.startsWith("tidal_radio:") -> {
                if (cleanIdStr.isNotEmpty()) com.alananasss.kittytune.data.local.ExternalPlaylists.tidalRadioStableId(cleanIdStr)
                else if (currentIdLong != 0L && !isSystemPlaylistRoute) currentIdLong else kotlin.math.abs(cleanIdStr.hashCode().toLong())
            }
            lowerRoute.startsWith("qobuz:playlist:") -> {
                if (cleanIdStr.isNotEmpty()) com.alananasss.kittytune.data.local.ExternalPlaylists.qobuzPlaylistStableId(cleanIdStr)
                else if (currentIdLong != 0L && !isSystemPlaylistRoute) currentIdLong else kotlin.math.abs(cleanIdStr.hashCode().toLong())
            }
            lowerRoute.startsWith("qobuz:album:") -> {
                if (cleanIdStr.isNotEmpty()) com.alananasss.kittytune.data.local.ExternalPlaylists.qobuzAlbumStableId(cleanIdStr)
                else if (currentIdLong != 0L && !isSystemPlaylistRoute) currentIdLong else kotlin.math.abs(cleanIdStr.hashCode().toLong())
            }
            lowerRoute.startsWith("deezer_radio:") -> {
                if (cleanIdStr.isNotEmpty()) com.alananasss.kittytune.data.local.ExternalPlaylists.deezerRadioStableId(cleanIdStr)
                else if (currentIdLong != 0L && !isSystemPlaylistRoute) currentIdLong else kotlin.math.abs(cleanIdStr.hashCode().toLong())
            }
            lowerRoute.startsWith("qobuz_radio:") -> {
                if (cleanIdStr.isNotEmpty()) com.alananasss.kittytune.data.local.ExternalPlaylists.qobuzRadioStableId(cleanIdStr)
                else if (currentIdLong != 0L && !isSystemPlaylistRoute) currentIdLong else kotlin.math.abs(cleanIdStr.hashCode().toLong())
            }
            else -> if (currentIdLong != 0L && !isSystemPlaylistRoute) currentIdLong else kotlin.math.abs(cleanIdStr.hashCode().toLong())
        }
    }

    /** Pre-fix id for migration: likes/rows stored under this must also count. */
    val legacyStableId = remember(playlistId, cleanIdStr, currentIdLong, isSystemPlaylistRoute) {
        com.alananasss.kittytune.data.local.ExternalPlaylists.legacyDetailStableId(cleanIdStr, currentIdLong, isSystemPlaylistRoute)
    }

    /**
     * The Spotify entity id for this route, or null when this is not a Spotify
     * route. Read from [decodedPlaylistId] rather than [cleanIdStr]: the Spotify
     * repositories normalize internally, so handing them the untouched route is
     * what keeps a full URN intact. Callers that receive null are not Spotify
     * routes and must not call into the repository.
     */
    val spotifyRouteId = remember(decodedPlaylistId) {
        val isSpotifyRoute = decodedPlaylistId.startsWith("spotify", ignoreCase = true) ||
                decodedPlaylistId.startsWith("station_spotify:", ignoreCase = true)
        if (!isSpotifyRoute) {
            null
        } else {
            com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(decodedPlaylistId)
                .takeIf { it.isNotBlank() }
        }
    }

    val playlistInDbCanonical by remember(stableId) {
        DownloadManager.isPlaylistInLibraryFlow(stableId)
    }.collectAsState(initial = null)
    val playlistInDb = playlistInDbCanonical ?: if (legacyStableId != stableId) {
        remember(legacyStableId) {
            DownloadManager.isPlaylistInLibraryFlow(legacyStableId)
        }.collectAsState(initial = null).value
    } else null

    val effectiveBatchId = if (playlistId == "likes") DownloadManager.LIKES_BATCH_ID else stableId

    val downloadBatch = downloadBatches[effectiveBatchId]
    val autoLikes by AutoDownloadLibrary.likesOn.collectAsState(initial = AutoDownloadLibrary.isLikesOn())
    val autoPlaylists by AutoDownloadLibrary.playlists.collectAsState(initial = emptyMap())
    val isPlaylistDownloading = downloadBatch != null

    var isUserCreated by remember { mutableStateOf(false) }
    var isLocalPlaylist by remember { mutableStateOf(false) }
    var showPlaylistOptionsSheet by remember { mutableStateOf(false) }
    var showLinkedPlaylists by remember { mutableStateOf(false) }
    var showPlaylistDetailsSheet by remember { mutableStateOf(false) }
    var showPlaylistSortSheet by remember { mutableStateOf(false) }
    var showTrackRemovalDialog by remember { mutableStateOf(false) }

    var playlistPermalinkUrl by remember { mutableStateOf<String?>(null) }
    val isAlbumOrPlaylist = if (stableId < 0) playlistInDb?.isUserCreated == true && !isYoutubeRadio
    else stableId != 0L && stableId == currentIdLong && LocalPlaylistCopy.isOnSoundCloud(stableId, playlistPermalinkUrl, playlistUrn) && playlistUrn?.contains("system-playlists") != true

    /**
     * Where tapping the creator's name should go, or null when there is nothing
     * resolvable to open.
     *
     * Only ever a real identifier. A playlist's creator name is a free-form
     * string, not an identity: for a Spotify community playlist the header shows
     * "By <owner name>" with `id == 0L`, no `urn` and no `permalink`. Routing on
     * that name built `profile:Hiver`, and the profile screen resolved it by
     * searching Spotify for an artist called "Hiver" — landing on an unrelated
     * verified profile with its own listener count. A name is never an identity,
     * so a name-only creator gets no link at all rather than a guessed one.
     *
     * Mirrors the desktop, which gates the same block on `id > 0` and renders
     * plain text otherwise.
     */
    val playlistCreatorNavId = remember(playlistUser) {
        com.alananasss.kittytune.domain.playlistCreatorNavId(playlistUser)
    }

    val isLikesScreen = playlistId == "likes" || playlistId.startsWith("liked_by:")
    val isSpotifyRadio = playlistId.startsWith("spotify_radio:") || playlistId.startsWith("station_spotify:")
    /*
     * A radio is saved under the route that knows how it was generated, not under
     * the playlist it happened to resolve to. Spotify's "radio" is often an
     * editorial playlist (or a synthetic one built from recommendations) and
     * YouTube's is a mix URL; neither can be fetched back from just its id, which
     * is why a liked radio used to open empty. Keeping the seed lets the library
     * reopen the same radio and match the tracks saved with it.
     */
    val radioRoutePermalink = remember(playlistId, spotifyRouteId) {
        when {
            playlistId.startsWith("yt_radio:") -> playlistId
            isSpotifyRadio -> spotifyRouteId?.let { "spotify_radio:$it" }
            playlistId.startsWith("tidal_radio:") -> playlistId
            playlistId.startsWith("deezer_radio:") -> playlistId
            playlistId.startsWith("qobuz_radio:") -> playlistId
            else -> null
        }
    }
    val isSpecialSystemScreen = isLikesScreen || playlistId == "downloads" || playlistId == "local_files" || isSystemPlaylistRoute || isSpotifyRadio || playlistId.startsWith("yt_radio:") || playlistId.startsWith("tidal_radio:") || playlistId.startsWith("deezer_radio:") || playlistId.startsWith("qobuz_radio:") || playlistId.startsWith("station:") || playlistId.startsWith("station_artist:") || playlistId.startsWith("spotify:")
    // Drag-and-drop is enabled for ANY playlist whose order the app can
    // persist: user-created, downloaded, local
    // (created in the app, id < 0), and anything saved to the library
    // (playlistInDb != null — importing creates refs with addedAt).
    //
    // isSpecialSystemScreen used to cut off the ENTIRE "spotify:" prefix — together with
    // imported spotify:playlist:… entries that do have refs in the database and whose
    // order is persisted by stableId. For them, drag-and-drop silently did nothing:
    // ReorderableItem simply was never built. Now imported playlists (playlists
    // that are neither radio nor albums) are exempted from that cut-off. Radio, stations,
    // albums, and system lists keep a fixed order.
    val isImportedReorderablePlaylist = playlistInDb != null &&
        (playlistId.startsWith("spotify:playlist:") || playlistId.startsWith("spotify_playlist:") ||
            playlistId.startsWith("deezer:playlist:") || playlistId.startsWith("tidal:playlist:") ||
            playlistId.startsWith("qobuz:playlist:") ||
            decodedPlaylistId.startsWith("spotify:playlist:") || decodedPlaylistId.startsWith("spotify_playlist:") ||
            decodedPlaylistId.startsWith("deezer:playlist:") || decodedPlaylistId.startsWith("tidal:playlist:") ||
            decodedPlaylistId.startsWith("qobuz:playlist:"))
    val isCanReorderGlobal = (isUserCreated || isDownloadedView || isLocalPlaylist || playlistInDb != null) &&
        (!isSpecialSystemScreen || isImportedReorderablePlaylist)

    val listState = rememberLazyListState()
    // Manual reorder counter: tracksToDisplay / tracksFilteredByVibe are
    // remember(...) lists, and mutating the SnapshotStateList does not change their keys.
    // Without this tick, drag-and-drop in a sorted/filtered view moved the
    // "raw" list while the screen kept showing a stale derived order.
    var reorderTick by remember { mutableStateOf(0) }
    val shareUrl = remember(playlistId, currentIdLong, playlistPermalinkUrl, playlistUser) {
        when {
            playlistId.startsWith("station_artist:") -> "https://soundcloud.com/discover/sets/artist-stations:$currentIdLong"
            playlistId.startsWith("station:") -> "https://soundcloud.com/discover/sets/track-stations:$currentIdLong"
            playlistId.startsWith("yt_radio:") -> {
                val decodedUrl = Uri.decode(cleanIdStr)
                val videoId = com.alananasss.kittytune.data.YouTubeLink.parse(decodedUrl)?.videoId
                if (videoId == null) return@remember decodedUrl
                "https://www.youtube.com/watch?v=$videoId&list=RD$videoId"
            }

            isSpotifyRadio -> spotifyRouteId?.let { "https://open.spotify.com/track/$it" } ?: ""

            playlistId.startsWith("liked_by:") -> {
                val user = playlistUser
                val profileUrl = playlistPermalinkUrl ?: user?.permalinkUrl
                if (profileUrl != null) {
                    "$profileUrl/likes"
                } else {
                    "https://soundcloud.com/discover/sets/liked-by::$currentIdLong"
                }
            }

            playlistId == "likes" -> {
                val user = playlistUser
                if (user != null && user.id > 0 && !user.permalinkUrl.isNullOrEmpty()) {
                    "${user.permalinkUrl}/likes"
                } else {
                    ""
                }
            }

            playlistId == "downloads" -> ""

            playlistId == "vk_likes" -> {
                val ownerId = playlistUser?.id ?: 0L
                if (ownerId > 0L) "https://vk.com/audios$ownerId" else "https://vk.com/audio"
            }

            playlistId.startsWith("vk_playlist:") -> {
                val parts = playlistId.removePrefix("vk_playlist:").split("_")
                val ownerId = parts.getOrNull(0).orEmpty()
                val vkPlaylistId = parts.getOrNull(1).orEmpty()
                val accessHash = parts.getOrNull(2).orEmpty()
                if (ownerId.isNotBlank() && vkPlaylistId.isNotBlank()) {
                    buildString {
                        append("https://vk.com/music/playlist/")
                        append(ownerId)
                        append("_")
                        append(vkPlaylistId)
                        if (accessHash.isNotBlank()) {
                            append("_")
                            append(accessHash)
                        }
                    }
                } else {
                    ""
                }
            }

            !playlistPermalinkUrl.isNullOrEmpty() -> playlistPermalinkUrl!!
            currentIdLong > 0 -> "https://soundcloud.com/playlists/$currentIdLong"
            else -> ""
        }
    }

    LaunchedEffect(playlistInDb, currentIdLong, playlistUser, playerViewModel.currentUserId) {
        if (isSpecialSystemScreen) {
            isLocalPlaylist = isDownloadedView
            isUserCreated = false
        } else {
            val currentUserId = playerViewModel.currentUserId.takeIf { it != 0L }
                ?: com.alananasss.kittytune.data.local.PlayerPreferences(context).getCachedUserId().takeIf { it != 0L }
            val currentUsername = playerViewModel.currentUser?.username
                ?: com.alananasss.kittytune.data.local.PlayerPreferences(context).getCachedUsername()

            val isOwnedByCurrentAccount = (playlistUser?.id != null && playlistUser?.id != 0L && playlistUser?.id == currentUserId) ||
                (!currentUsername.isNullOrBlank() && (playlistInDb?.artist?.equals(currentUsername, ignoreCase = true) == true || playlistUser?.username?.equals(currentUsername, ignoreCase = true) == true))

            val isLocalUser = currentIdLong < 0 || (playlistInDb?.isUserCreated == true) || isOwnedByCurrentAccount
            isLocalPlaylist = isDownloadedView || currentIdLong < 0
            isUserCreated = isLocalUser

            if (playlistInDb != null) {
                if (isLocalUser && !playlistInDb!!.isUserCreated) {
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                        try {
                            val dao = com.alananasss.kittytune.data.local.AppDatabase.getDatabase(context).downloadDao()
                            dao.updatePlaylist(playlistInDb!!.copy(isUserCreated = true))
                        } catch (_: Exception) {}
                    }
                }
                val dbTitle = playlistInDb!!.title
                if (!dbTitle.isNullOrBlank() && dbTitle != context.getString(R.string.untitled_track) && dbTitle != "Untitled Track") {
                    playlistTitle = dbTitle
                }
                val localCoverFile = java.io.File(context.filesDir, "playlist_cover_${currentIdLong}.jpg")
                val dbCover = playlistInDb!!.localCoverPath ?: if (localCoverFile.exists()) localCoverFile.absolutePath else playlistInDb!!.artworkUrl
                if (!dbCover.isNullOrBlank() && dbCover != playlistCover) {
                    playlistCover = dbCover
                    coverUpdateKey = System.currentTimeMillis()
                }
            } else if (currentIdLong > 0) {
                val localCoverFile = java.io.File(context.filesDir, "playlist_cover_${currentIdLong}.jpg")
                if (localCoverFile.exists() && playlistCover != localCoverFile.absolutePath) {
                    playlistCover = localCoverFile.absolutePath
                    coverUpdateKey = System.currentTimeMillis()
                }
            }
        }
    }

    // The order each removed track was taken from, to put it back there if that is undone.
    val removedFrom = remember(playlistId) { HashMap<Long, List<Long>>() }
    LaunchedEffect(stableId, playlistId) {
        DownloadManager.trackPutBack.collect { back ->
            if (back.playlistId != stableId || tracks.any { it.id == back.track.id }) return@collect
            val order = com.alananasss.kittytune.data.PlaylistTrackEdits.putBack(
                tracks.map { it.id }, back.track.id, removedFrom.remove(back.track.id) ?: back.order,
            )
            tracks.add(order.indexOf(back.track.id), back.track)
            PlaylistDetailCache.invalidate(playlistId)
        }
    }
    LaunchedEffect(stableId, playlistId) {
        DownloadManager.trackRemovedFromPlaylist.collect { (targetPlaylistId, removedTrackId) ->
            if (targetPlaylistId == stableId || (playlistId == "downloads" && targetPlaylistId == -2L)) {
                if (tracks.any { it.id == removedTrackId }) removedFrom[removedTrackId] = tracks.map { it.id }
                tracks.removeAll { it.id == removedTrackId }
                PlaylistDetailCache.invalidate(playlistId)
            }
        }
    }

    var tempCoverBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showCoverCropDialog by remember { mutableStateOf(false) }
    var pendingGifUri by remember { mutableStateOf<Uri?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null && stableId != 0L) {
                if (GifUtils.isGif(context.contentResolver, uri)) {
                    val size = GifUtils.contentSize(context.contentResolver, uri)
                    if (size < 0 || GifUtils.isAcceptableGifCoverSize(size)) {
                        pendingGifUri = uri
                    } else {
                        Toast.makeText(
                            context,
                            context.getString(R.string.gif_cover_too_large, GifUtils.MAX_GIF_COVER_MB),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    return@rememberLauncherForActivityResult
                }
                try {
                    val bitmap = if (Build.VERSION.SDK_INT < 28) {
                        @Suppress("DEPRECATION")
                        MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                    } else {
                        val source = ImageDecoder.createSource(context.contentResolver, uri)
                        ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                            decoder.isMutableRequired = true
                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        }
                    }
                    if (bitmap != null) {
                        tempCoverBitmap = bitmap
                        showCoverCropDialog = true
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    )

    if (showCoverCropDialog && tempCoverBitmap != null) {
        TrackArtworkCropDialog(
            bitmap = tempCoverBitmap!!,
            descRes = R.string.playlist_crop_artwork_desc,
            onDismiss = {
                showCoverCropDialog = false
                tempCoverBitmap = null
            },
            onSave = { croppedBitmap ->
                if (stableId != 0L) {
                    DownloadManager.updatePlaylistCover(
                        playlistId = stableId,
                        bitmap = croppedBitmap,
                        title = playlistTitle,
                        artist = playlistUser?.username
                    )
                    val newPath = java.io.File(context.filesDir, "playlist_cover_${stableId}.jpg").absolutePath
                    playlistCover = newPath
                    coverUpdateKey = System.currentTimeMillis()
                }
                showCoverCropDialog = false
                tempCoverBitmap = null
            }
        )
    }

    if (pendingGifUri != null) {
        GifCoverPreviewDialog(
            uri = pendingGifUri!!,
            onDismiss = { pendingGifUri = null },
            onConfirm = {
                if (stableId != 0L) {
                    DownloadManager.updatePlaylistCover(
                        playlistId = stableId,
                        uri = pendingGifUri!!,
                        title = playlistTitle,
                        artist = playlistUser?.username
                    )
                    val newPath = java.io.File(context.filesDir, "playlist_cover_${stableId}.jpg").absolutePath
                    playlistCover = newPath
                    coverUpdateKey = System.currentTimeMillis()
                    Toast.makeText(
                        context,
                        context.getString(R.string.gif_cover_set_done),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                pendingGifUri = null
            }
        )
    }

    val effectiveCoverModel: Any? = remember(playlistCover, coverUpdateKey) {
        if (playlistCover.isNullOrEmpty()) null
        else if (playlistCover!!.startsWith("/")) {
            coil.request.ImageRequest.Builder(context)
                .data(java.io.File(playlistCover!!))
                .memoryCacheKey("${playlistCover}_${coverUpdateKey}")
                .diskCacheKey("${playlistCover}_${coverUpdateKey}")
                .build()
        } else {
            playlistCover
        }
    }

    var showDeleteDialog by remember { mutableStateOf(false) }
    var showRemoveDownloadDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    var playlistSearchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var playlistSortBy by remember(playlistId) {
        mutableStateOf(if (playlistId == "downloads") DownloadsChoices.sort(context) else TrackSortBy.RECENTLY_ADDED)
    }
    var downloadsFilter by remember(playlistId) { mutableStateOf(DownloadsChoices.filter(context)) }
    // Closed every time the page opens, like the vibes of the likes.
    var showDownloadsFilter by remember(playlistId) { mutableStateOf(false) }
    val chooseDownloadsFilter: (DownloadsFilter) -> Unit = { downloadsFilter = it; DownloadsChoices.save(context, it) }

    // --- Playlist Mix (Spotify-Mix mode) ---------------------------------------------
    // Mix Mode turns every row into an analyzed DJ card (tempo + Camelot badge + duration),
    // renders a transition connector between every pair of rows, and exposes the smart-sort
    // action. Tapping a connector opens the full-screen transition editor.
    // One setting shared with the Automix sheet, instead of a state that reset on every visit (desktop tester's
    // list, 70). The mixer belongs to the user's own created playlists only: likes, stations, radios, charts and
    // other foreign lists never carry a mix.
    val mixModeSetting by com.alananasss.kittytune.data.mix.MixModePref.enabled.collectAsState()
    val isMixMode = isUserCreated && mixModeSetting
    // The pair being edited; non-null renders the full-screen EditTransitionScreen on top.
    var transitionEditor by remember { mutableStateOf<Pair<Track, Track>?>(null) }
    LaunchedEffect(isMixMode) { if (!isMixMode) transitionEditor = null }
    // The smart sort's order, as track ids. Kept separate from `tracks` so it survives
    // re-fetches and composes with the existing search/sort pipeline instead of fighting it.
    var mixOrderedIds by remember(playlistId) { mutableStateOf<List<Long>?>(null) }
    LaunchedEffect(isMixMode) { if (!isMixMode) mixOrderedIds = null }

    val currentPlayingTrack = playerViewModel.uiCurrentTrack
    // The reference the badges are coloured against: the key of the track playing right now.
    // Cold flow per playing track; flowOf(null) keeps the pipeline honest when Mix is off.
    val mixReferenceProfile by remember(isMixMode, currentPlayingTrack?.id) {
        if (isMixMode && currentPlayingTrack != null) {
            com.alananasss.kittytune.data.mix.MixPlaylistAnalyzer.profileFlow(context, currentPlayingTrack)
        } else {
            kotlinx.coroutines.flow.flowOf(null)
        }
    }.collectAsState(initial = null)
    val mixReferenceKey = mixReferenceProfile?.camelot

    val vibes by com.alananasss.kittytune.data.VibesRepository.vibes.collectAsState()
    var selectedVibeId by remember(playlistId) { mutableStateOf<String?>(null) }
    // Closed every time the page opens: the list comes first.
    var showVibes by remember(playlistId) { mutableStateOf(false) }

    LaunchedEffect(playlistId, likedTracksRepo.size, isGuest) {
        if (playlistId == "likes" && !isGuest) {
            com.alananasss.kittytune.data.VibesRepository.loadVibes(likedTracksRepo)
        }
    }

    val rawTracks = if (playlistId == "likes") likedTracksRepo else tracks

    val vibeChoices = remember(rawTracks, vibes, playlistId, reorderTick) { if (playlistId == "likes") vibeChoices(vibes, rawTracks) else emptyList() }
    val selectedChoice = vibeChoices.firstOrNull { it.vibe.id == selectedVibeId }
    val selectedVibe = selectedChoice?.vibe
    val tracksFilteredByVibe = remember(rawTracks, selectedVibe, reorderTick) {
        if (selectedVibe == null) rawTracks else rawTracks.filter { it.id in selectedVibe.trackIds }
    }

    val downloadedLikes = if (playlistId != "downloads") 0 else remember(likedTracksRepo, downloadedIds) { likedTracksRepo.count { it.id in downloadedIds } }
    val likesTitle = stringResource(R.string.lib_liked_tracks)
    // A page of downloads shows playlists too, so what it keeps is worked out apart from the plain lists.
    val downloads by remember(playlistId, rawTracks, downloadedPlaylists, downloadedLikes, likesTitle) {
        derivedStateOf {
            if (playlistId != "downloads") NO_DOWNLOADS
            else downloadsView(rawTracks, downloadedPlaylists, downloadedLikes, likesTitle, downloadsFilter, playlistSearchQuery, playlistSortBy)
        }
    }

    val tracksToDisplay = remember(tracksFilteredByVibe, playlistSearchQuery, playlistSortBy, mixOrderedIds, reorderTick, downloads) {
        val base = if (playlistId == "downloads") {
            downloads.tracks
        } else if (playlistSearchQuery.isEmpty() && playlistSortBy == TrackSortBy.RECENTLY_ADDED) {
            tracksFilteredByVibe
        } else {
            val filtered = if (playlistSearchQuery.isEmpty()) {
                tracksFilteredByVibe
            } else {
                tracksFilteredByVibe.filter {
                    it.title?.contains(playlistSearchQuery, ignoreCase = true) == true ||
                            it.user?.username?.contains(playlistSearchQuery, ignoreCase = true) == true
                }
            }
            when (playlistSortBy) {
                TrackSortBy.RECENTLY_ADDED -> filtered
                TrackSortBy.FIRST_ADDED -> filtered.reversed()
                TrackSortBy.TITLE_AZ -> filtered.sortedBy { it.title?.lowercase() ?: "" }
                TrackSortBy.ARTIST_AZ -> filtered.sortedBy { it.user?.username?.lowercase() ?: "" }
            }
        }
        // The smart mix order rides on top of the base pipeline: known ids first, in the
        // planned order; anything that arrived after the sort keeps its relative order.
        val orderedIds = mixOrderedIds
        if (orderedIds == null) base
        else {
            val byId = base.associateBy { it.id }
            val orderedSet = orderedIds.toHashSet()
            orderedIds.mapNotNull { byId[it] } + base.filter { it.id !in orderedSet }
        }
    }

    val latestTracks by androidx.compose.runtime.rememberUpdatedState(tracksToDisplay)
    val latestMixMode by androidx.compose.runtime.rememberUpdatedState(isMixMode)
    val applySmartMixSort: () -> Unit = {
        scope.launch {
            val source = tracksToDisplay.toList()
            if (source.size > 1) {
                val profiles = com.alananasss.kittytune.data.mix.MixPlaylistAnalyzer.profilesFor(context, source)
                val ordered = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.alananasss.kittytune.data.mix.MixQueuePlanner.greedyMixOrder(source) { profiles[it.id] }
                        .map { it.id }
                }
                if (!latestMixMode || source != latestTracks) return@launch
                mixOrderedIds = ordered
                Toast.makeText(context, R.string.mix_smart_sort_applied, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val reorderableState = rememberReorderableLazyListState(
        lazyListState = listState,
        onMove = { from, to ->
            if (!isCanReorderGlobal) return@rememberReorderableLazyListState
            val fromId = from.key as? Long ?: return@rememberReorderableLazyListState
            val toId = to.key as? Long ?: return@rememberReorderableLazyListState

            // ── Why by the DISPLAYED order, not by tracks ──────────────────────
            // The user drags a row through the list they SEE: that is tracksToDisplay
            // (search, sorting, the vibe filter, and the smart mix overlay
            // can all sit on top of tracks). Previously onMove reordered the "raw"
            // tracks: with any active transformation the indices did not match,
            // the move turned into a no-op and the row instantly snapped back —
            // "drag-and-drop does not work". Now the new sequence is built from
            // the visible layout and written back into every layer.
            val displayed = tracksToDisplay.toList()
            val displayFrom = displayed.indexOfFirst { it.id == fromId }
            val displayTo = displayed.indexOfFirst { it.id == toId }
            if (displayFrom == -1 || displayTo == -1 || displayFrom == displayTo) {
                return@rememberReorderableLazyListState
            }

            val newDisplayed = displayed.toMutableList().apply {
                // The library's standard formula: to.index is the insertion index after removal.
                add(displayTo, removeAt(displayFrom))
            }

            // 1) The smart sort overlay lives on top — sync it first.
            if (mixOrderedIds != null) {
                mixOrderedIds = newDisplayed.map { it.id }
            }

            // 2) Write the visible order back into the "raw" list: the shown tracks
            // go in the new order, while the hidden ones (filter/search) keep their relative
            // order in the tail.
            val displayedIds = newDisplayed.map { it.id }.toHashSet()
            val tail = tracks.filter { it.id !in displayedIds }
            val byId = tracks.associateBy { it.id }
            tracks.apply {
                clear()
                addAll(newDisplayed.mapNotNull { byId[it.id] })
                addAll(tail)
            }
            reorderTick++
            view.performAppHaptic(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
        }
    )

    var wasDragging by remember { mutableStateOf(false) }
    val isDragging = reorderableState.isAnyItemDragging
    LaunchedEffect(isDragging) {
        if (wasDragging && !isDragging) {
            val newOrder = tracks.map { it.id }
            // Refs are keyed by stableId — the same key that track
            // add/remove uses. This used to be currentIdLong: for regular
            // SoundCloud playlists the two matched, but for imported
            // spotify/deezer/tidal/qobuz lists the stable id is a hash, so
            // the order after drag-and-drop simply was not persisted.
            DownloadManager.reorderPlaylistTracks(stableId, newOrder)
            if (isUserCreated && !isDownloadedView && currentIdLong > 0) {
                DownloadManager.syncPlaylistOrderOnline(currentIdLong, newOrder)
                SoundCloudPlaylistRepository.invalidate(currentIdLong)
            }
            PlaylistDetailCache.invalidate(playlistId)
            playerViewModel.updatePlayingQueueOrderIfMatching(stableId, tracks.toList())
            if (isMixMode && tracks.size > 1) {
                val currentTracksSnapshot = tracks.toList()
                scope.launch {
                    val profiles = com.alananasss.kittytune.data.mix.MixPlaylistAnalyzer.profilesFor(context, currentTracksSnapshot)
                    com.alananasss.kittytune.data.mix.MixQueuePlanner.recomputeTransitionsForReorderedTracks(
                        context = context,
                        playlistKey = playlistId,
                        tracks = currentTracksSnapshot,
                        profiles = profiles
                    )
                }
            }
        }
        wasDragging = isDragging
    }

    val totalDurationMs = remember(tracksToDisplay, playlistDurationMs, playlistSearchQuery, showTotalDuration) {
        if (!showTotalDuration) 0L
        else playlistDurationMs?.takeIf { it > 0L && playlistSearchQuery.isEmpty() }
            ?: (if (playlistId == "downloads") rawTracks else tracksToDisplay).sumOf { it.actualDurationMs }
    }

    val isFullyDownloaded = remember(
        tracksToDisplay,
        downloadedIds,
        isPlaylistDownloading,
        isDownloadedView,
        playlistInDb,
        playlistId
    ) {
        if (tracksToDisplay.isEmpty() || isPlaylistDownloading) false
        else if (isDownloadedView) true
        else if (downloadedIds.size < tracksToDisplay.size) false
        else {
            val allInDb = playlistId == "likes" || (playlistInDb != null && playlistInDb?.isDownloaded == true)
            allInDb && tracksToDisplay.all { downloadedIds.contains(it.id) }
        }
    }
    val refreshTrigger =
        if (playlistId == "downloads" || playlistId == "local_files" || currentIdLong < 0L || isDownloadedView) debouncedStorageTrigger else 0

    // Bumped when parts are linked or unlinked, so the joined list is read again (issue #128).
    var linkRevision by remember { mutableStateOf(0) }
    LaunchedEffect(playlistId, refreshTrigger, linkRevision) {
        if (playlistId.startsWith("yt_radio:")) {
            val db = AppDatabase.getDatabase(context).downloadDao()
            val savedRadio = if (stableId != 0L) db.getPlaylist(stableId) else null
            val savedTracks = if (savedRadio != null) db.getTracksForPlaylistSync(stableId) else emptyList()
            if (savedRadio != null && savedTracks.isNotEmpty()) {
                hasSavedRadio = true
                playlistTitle = savedRadio.title
                playlistCover = savedRadio.localCoverPath ?: savedRadio.artworkUrl
                playlistUser = User(0, savedRadio.artist, null)
                playlistPermalinkUrl = savedRadio.permalinkUrl
                defaultIcon = Icons.Rounded.Radio
                tracks.clear()
                tracks.addAll(savedTracks.map { it.toTrack() })
                isLoading = false
            } else {
                hasSavedRadio = false
                val encodedUrl = playlistId.removePrefix("yt_radio:")
                val url = Uri.decode(encodedUrl)
                youtubeRadioViewModel.loadInitial(url)
            }
            return@LaunchedEffect
        }

        val isExternalOrLikedBy = playlistId.startsWith("spotify") ||
            playlistId.startsWith("station_spotify:") ||
            playlistId.startsWith("deezer:") ||
            playlistId.startsWith("tidal:") ||
            playlistId.startsWith("qobuz:") ||
            playlistId == "vk_likes" ||
            playlistId.startsWith("vk_playlist:") ||
            playlistId.startsWith("liked_by:")
        // SoundCloud playlists always revalidate via lightweight POST /playlists/fetch (~60 ms)
        // while showing the cached snapshot immediately, so newly added/removed/reordered tracks
        // show up right away on reopen instead of waiting 5 minutes.
        val freshCache = if (isExternalOrLikedBy) {
            PlaylistDetailCache.get(playlistId)?.takeIf { PlaylistDetailCache.isFresh(it) }
        } else null
        if (freshCache != null && tracks.isNotEmpty()) {
            isLoading = false
            return@LaunchedEffect
        }

        if (tracks.isEmpty() && downloadedPlaylists.isEmpty()) {
            isLoading = true
        }

        val loadStartedAt = System.currentTimeMillis()
        val newTracks = mutableListOf<Track>()
        val newDownloadedPlaylists = mutableListOf<Playlist>()
        // The whole track list SoundCloud holds for a playlist this account owns, when it was read in full.
        var ownedRemoteTrackIds: List<Long>? = null
        var ownedRemoteFetchedAt = 0L
        var soundCloudRevalidatedUnchanged = false

        try {
            if (playerViewModel.currentUserId == 0L) {
                playerViewModel.fetchUserProfile()
            }

            val db = AppDatabase.getDatabase(context).downloadDao()

            when {
                playlistId == "vk_likes" -> {
                    playlistTitle = context.getString(R.string.lib_vk_saved_tracks)
                    defaultIcon = null
                    val vkRepo = com.alananasss.kittytune.data.vk.VkRepository.getInstance(context)
                    val vkUser = vkRepo.tokenManager.getUser()
                    playlistCover = vkUser?.photoMax
                    playlistUser = User(vkRepo.tokenManager.userId, vkUser?.fullName ?: "VKontakte", vkUser?.photoMax)
                    try {
                        val result = vkRepo.getUserAudios(offset = 0, count = 200)
                        newTracks.addAll(result.tracks)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }

                playlistId.startsWith("vk_playlist:") -> {
                    val raw = playlistId.removePrefix("vk_playlist:")
                    val parts = raw.split("_")
                    val ownerId = parts.getOrNull(0)?.toLongOrNull() ?: 0L
                    val pId = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                    val accessHash = parts.getOrNull(2) ?: ""
                    val vkRepo = com.alananasss.kittytune.data.vk.VkRepository.getInstance(context)
                    val vkUser = vkRepo.tokenManager.getUser()
                    try {
                        val playlists = vkRepo.getPlaylists()
                        val currentPl = playlists.find { it.id == pId }
                        playlistTitle = currentPl?.title ?: "VK Playlist"
                        playlistCover = currentPl?.coverUrl
                        playlistUser = User(ownerId, vkUser?.fullName ?: "VKontakte", null)
                        val pTracks = vkRepo.getPlaylistAudios(ownerId, pId, accessHash)
                        newTracks.addAll(pTracks)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }

                playlistId == "likes" -> {
                    playlistTitle = context.getString(R.string.lib_liked_tracks)
                    defaultIcon = Icons.Rounded.Favorite
                    playlistUser = playerViewModel.currentUser ?: User(
                        id = playerViewModel.currentUserId,
                        username = prefs.getCachedUsername() ?: context.getString(R.string.me_artist),
                        avatarUrl = null
                    )
                }

                playlistId == "downloads" -> {
                    playlistTitle = context.getString(R.string.lib_downloads)
                    defaultIcon = Icons.Rounded.Folder
                    isLocalPlaylist = false
                    val (summaries, songs) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val playlists = db.downloadedPlaylistSummaries().map { it.asPlaylist() }
                        val downloaded = db.getAllTracksList().map { local ->
                            local.toTrack(
                                artworkOverride = local.localArtworkPath.ifEmpty { local.artworkUrl },
                                isLiked = true
                            )
                        }
                        playlists to downloaded
                    }
                    newDownloadedPlaylists.addAll(summaries)
                    newTracks.addAll(songs)
                }

                playlistId == "local_files" -> {
                    playlistTitle = context.getString(R.string.lib_local_media)
                    defaultIcon = Icons.Default.SdStorage
                    isLocalPlaylist = false
                    val allTracks = db.getAllTracksList()
                    val localFileTracks = allTracks.filter { it.id < 0 }
                    newTracks.addAll(localFileTracks.map { local ->
                        local.toTrack(
                            artworkOverride = local.localArtworkPath.ifEmpty { local.artworkUrl },
                            description = context.getString(
                                R.string.description_local_file,
                                local.localAudioPath
                            )
                        )
                    })
                }

                playlistId.startsWith("liked_by:") -> {
                    val targetUserId = currentIdLong
                    defaultIcon = Icons.Rounded.Favorite
                    val user = api.getUser(targetUserId)
                    playlistCover = user.avatarUrl.getHighResAvatarUrl() ?: user.avatarUrl
                    playlistUser = user
                    playlistPermalinkUrl = user.permalinkUrl

                    val allCollectedTracks = mutableListOf<Track>()
                    var likesResponse = api.getUserTrackLikes(targetUserId, limit = 200)
                    allCollectedTracks.addAll(likesResponse.collection.mapNotNull { it.track })

                    var nextUrl = likesResponse.next_href
                    var safetyPageCount = 0
                    while (nextUrl != null && safetyPageCount < 50) {
                        try {
                            val nextResponse = api.getTrackLikesNextPage(nextUrl!!)
                            allCollectedTracks.addAll(nextResponse.collection.mapNotNull { it.track })
                            nextUrl = nextResponse.next_href
                            safetyPageCount++
                        } catch (e: Exception) {
                            e.printStackTrace()
                            break
                        }
                    }
                    newTracks.addAll(allCollectedTracks.distinctBy { it.id })
                }

                else -> {
                    val isOffline = !com.alananasss.kittytune.utils.NetworkUtils.isInternetAvailable(context)
                    val isLocalUserPlaylist = currentIdLong < 0
                    // A saved radio is a snapshot: never let a fresh remote fetch
                    // replace (or fail to find) the tracks the user kept by liking it.
                    // Older builds saved the remote URL instead of the seed route, so
                    // recognise those rows too instead of leaving existing likes empty.
                    val savedRadio = if (stableId != 0L) db.getPlaylist(stableId)?.takeIf { local ->
                        radioRoutePermalink != null || local.permalinkUrl?.let { permalink ->
                            val lower = permalink.lowercase()
                            lower.startsWith("yt_radio:") ||
                                lower.startsWith("spotify_radio:") ||
                                lower.contains("youtube.com") ||
                                lower.contains("youtu.be") ||
                                (lower.contains("spotify") && local.title.contains("radio", ignoreCase = true))
                        } == true
                    } else null
                    val savedRadioTracks = if (savedRadio != null) db.getTracksForPlaylistSync(stableId) else emptyList()
                    // A route-based radio whose snapshot is still empty (liked from a card
                    // that had not loaded its tracks) should be fetched again instead of
                    // rendering an empty screen. Legacy rows without a route keep resolving
                    // locally so a numeric id is never mistaken for a SoundCloud playlist.
                    val forceLocal = isOffline || isDownloadedView || isLocalUserPlaylist ||
                        (savedRadio != null && (savedRadioTracks.isNotEmpty() || radioRoutePermalink == null))
                    val localPlaylist = if (stableId != 0L && forceLocal) savedRadio ?: db.getPlaylist(stableId) else null
                    if (localPlaylist != null) {
                        playlistTitle = localPlaylist.title
                        playlistCover = localPlaylist.localCoverPath ?: localPlaylist.artworkUrl
                        if (radioRoutePermalink != null) defaultIcon = Icons.Rounded.Radio

                        playlistUser = User(0, localPlaylist.artist, null)
                        isUserCreated = localPlaylist.isUserCreated || localPlaylist.id < 0 || isLocalUserPlaylist
                        isLocalPlaylist = isDownloadedView || isLocalUserPlaylist
                        playlistPermalinkUrl = localPlaylist.permalinkUrl

                        val playlistTracks = db.getTracksForPlaylistSync(stableId)
                        val filteredTracks = if (isDownloadedView) {
                            playlistTracks.filter { it.localAudioPath.isNotEmpty() }
                        } else {
                            playlistTracks
                        }

                        newTracks.addAll(filteredTracks.map { local -> local.toTrack() })

                        try {
                            val repaired = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                val broken = filteredTracks.filter { local ->
                                    local.id > 0 && (local.source.isBlank() || local.source == "soundcloud") &&
                                        !com.alananasss.kittytune.domain.hasExternalIdentity(null, local.permalinkUrl) &&
                                        !local.artworkUrl.startsWith("http") &&
                                        (local.localArtworkPath.isEmpty() || File(local.localArtworkPath).length() == 0L)
                                }
                                if (broken.isNotEmpty() && com.alananasss.kittytune.utils.NetworkUtils.isInternetAvailable(context)) {
                                    DownloadManager.repairMissingArtwork(broken)
                                } else emptyMap()
                            }
                            if (repaired.isNotEmpty()) {
                                for (i in newTracks.indices) {
                                    val t = newTracks[i]
                                    val online = repaired[t.id] ?: continue
                                    newTracks[i] = t.copy(artworkUrl = online.fullResArtwork, user = online.user ?: t.user)
                                }
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (e: Exception) {
                            Log.e("PlaylistDetailScreen", "Failed to fetch missing track artworks", e)
                        }
                    } else {
                        val isSystemPlaylistRoute = playlistId.startsWith("system_playlist:") || playlistId.startsWith("soundcloud:system-playlists:")
                        val isSpotifyAlbum = playlistId.startsWith("spotify:album:") || playlistId.startsWith("spotify_album:")
                        val isSpotifyPlaylist = playlistId.startsWith("spotify:playlist:") || playlistId.startsWith("spotify_playlist:")
                        val isSpotifyRadio = playlistId.startsWith("spotify_radio:") || playlistId.startsWith("station_spotify:")

                        val isDeezerAlbum = playlistId.startsWith("deezer:album:")
                        val isDeezerPlaylist = playlistId.startsWith("deezer:playlist:")

                        val isTidalAlbum = playlistId.startsWith("tidal:album:")
                        val isTidalPlaylist = playlistId.startsWith("tidal:playlist:")
                        val isTidalRadio = playlistId.startsWith("tidal_radio:")
                        val isDeezerRadio = playlistId.startsWith("deezer_radio:")
                        val isQobuzRadio = playlistId.startsWith("qobuz_radio:")

                        val isQobuzAlbum = playlistId.startsWith("qobuz:album:")
                        val isQobuzPlaylist = playlistId.startsWith("qobuz:playlist:")

                        val spotifyId = spotifyRouteId
                        if (isSpotifyAlbum) {
                            val album = spotifyId?.let {
                                com.alananasss.kittytune.data.spotify.SpotifyRepository.getAlbum(it)
                            }
                            if (album != null) {
                                isAlbum = true
                                playlistTitle = album.name
                                playlistCover = album.artworkUrl
                                playlistArtists = album.artists
                                val firstArtist = album.artists.firstOrNull()
                                playlistUser = User(
                                    id = kotlin.math.abs(firstArtist?.id?.hashCode()?.toLong() ?: 0L),
                                    username = album.artistName,
                                    avatarUrl = firstArtist?.avatarUrl ?: album.artworkUrl,
                                    urn = firstArtist?.id?.let { "spotify:artist:$it" },
                                    permalink = firstArtist?.id,
                                    verified = firstArtist?.verified ?: false
                                )
                                playlistReleaseDate = album.releaseDate
                                playlistPermalinkUrl = "https://open.spotify.com/album/${album.id}"
                                playlistUrn = "spotify:album:${album.id}"
                                newTracks.addAll(album.tracks.map { it.toTrack() })
                            }
                        } else if (isSpotifyPlaylist) {
                            val pl = spotifyId?.let {
                                com.alananasss.kittytune.data.spotify.SpotifyRepository.getPlaylist(it)
                            }
                            if (pl != null) {
                                isAlbum = false
                                playlistTitle = pl.name
                                playlistCover = pl.artworkUrl
                                playlistDescription = pl.description
                                playlistUser = User(
                                    id = 0L,
                                    username = pl.ownerName ?: "Spotify",
                                    avatarUrl = pl.artworkUrl
                                )
                                playlistPermalinkUrl = "https://open.spotify.com/playlist/${pl.id}"
                                playlistUrn = "spotify:playlist:${pl.id}"
                                newTracks.addAll(pl.tracks.map { it.toTrack() })
                            }
                        } else if (playlistId.startsWith("youtube:")) {
                            val yt = com.alananasss.kittytune.data.youtube.YoutubeSearchRepository
                            val pl = when {
                                playlistId.startsWith("youtube:album:") -> yt.getAlbum(cleanIdStr)
                                playlistId.startsWith("youtube:artist:") -> yt.getArtist(cleanIdStr)
                                else -> yt.getPlaylist(cleanIdStr)
                            }
                            if (pl != null) {
                                isAlbum = pl.isAlbum
                                playlistTitle = pl.title.orEmpty()
                                playlistCover = pl.artworkUrl
                                playlistDescription = pl.description
                                playlistUser = pl.user
                                playlistReleaseDate = pl.releaseDate
                                playlistPermalinkUrl = pl.permalinkUrl
                                playlistUrn = pl.urn
                                newTracks.addAll(pl.tracks ?: emptyList())
                            }
                        } else if (isDeezerAlbum) {
                            val pl = com.alananasss.kittytune.data.deezer.DeezerSearchRepository.getAlbum(cleanIdStr)
                            if (pl != null) {
                                isAlbum = true
                                playlistTitle = pl.title.orEmpty()
                                playlistCover = pl.artworkUrl
                                playlistUser = pl.user
                                playlistReleaseDate = pl.releaseDate
                                playlistPermalinkUrl = pl.permalinkUrl
                                playlistUrn = pl.urn
                                newTracks.addAll(pl.tracks ?: emptyList())
                            }
                        } else if (isDeezerPlaylist) {
                            val pl = com.alananasss.kittytune.data.deezer.DeezerSearchRepository.getPlaylist(cleanIdStr)
                            if (pl != null) {
                                isAlbum = false
                                playlistTitle = pl.title.orEmpty()
                                playlistCover = pl.artworkUrl
                                playlistDescription = pl.description
                                playlistUser = pl.user
                                playlistPermalinkUrl = pl.permalinkUrl
                                playlistUrn = pl.urn
                                newTracks.addAll(pl.tracks ?: emptyList())
                            }
                        } else if (isDeezerArtist) {
                            val pl = com.alananasss.kittytune.data.deezer.DeezerSearchRepository.getArtist(cleanIdStr)
                            if (pl != null) {
                                isAlbum = false
                                playlistTitle = pl.title.orEmpty()
                                playlistCover = pl.artworkUrl
                                playlistUser = pl.user
                                playlistPermalinkUrl = pl.permalinkUrl
                                playlistUrn = pl.urn
                                newTracks.addAll(pl.tracks ?: emptyList())
                            }
                        } else if (isTidalAlbum) {
                            val pl = com.alananasss.kittytune.data.tidal.TidalSearchRepository.getAlbum(context, cleanIdStr)
                            if (pl != null) {
                                isAlbum = true
                                playlistTitle = pl.title.orEmpty()
                                playlistCover = pl.artworkUrl
                                playlistUser = pl.user
                                playlistReleaseDate = pl.releaseDate
                                playlistPermalinkUrl = pl.permalinkUrl
                                playlistUrn = pl.urn
                                newTracks.addAll(pl.tracks ?: emptyList())
                            }
                        } else if (isTidalPlaylist) {
                            val pl = com.alananasss.kittytune.data.tidal.TidalSearchRepository.getPlaylist(context, cleanIdStr)
                            if (pl != null) {
                                isAlbum = false
                                playlistTitle = pl.title.orEmpty()
                                playlistCover = pl.artworkUrl
                                playlistDescription = pl.description
                                playlistUser = pl.user
                                playlistPermalinkUrl = pl.permalinkUrl
                                playlistUrn = pl.urn
                                newTracks.addAll(pl.tracks ?: emptyList())
                            }
                        } else if (isTidalArtist) {
                            val pl = com.alananasss.kittytune.data.tidal.TidalSearchRepository.getArtist(context, cleanIdStr)
                            if (pl != null) {
                                isAlbum = false
                                playlistTitle = pl.title.orEmpty()
                                playlistCover = pl.artworkUrl
                                playlistUser = pl.user
                                playlistPermalinkUrl = pl.permalinkUrl
                                playlistUrn = pl.urn
                                newTracks.addAll(pl.tracks ?: emptyList())
                            }
                        } else if (isTidalRadio) {
                            // TIDAL builds a radio around the seed itself: the seed, then
                            // the tracks it considers close. The route keeps the seed id
                            // so the same radio can be reopened from the library.
                            val radioTracks = com.alananasss.kittytune.data.tidal.TidalSearchRepository
                                .getRadio(context, cleanIdStr)
                            // TIDAL refuses to build a radio for some tracks; showing the
                            // track itself beats an empty screen.
                            val radio = radioTracks.ifEmpty {
                                listOfNotNull(
                                    com.alananasss.kittytune.data.tidal.TidalSearchRepository
                                        .getTrack(context, cleanIdStr)
                                )
                            }
                            if (radio.isNotEmpty()) {
                                val seed = radio.first()
                                isAlbum = false
                                playlistTitle = context.getString(R.string.tidal_radio_title, seed.title ?: "")
                                playlistCover = seed.artworkUrl
                                defaultIcon = Icons.Rounded.Radio
                                playlistUser = User(
                                    id = kotlin.math.abs("TIDAL".hashCode().toLong()),
                                    username = "TIDAL",
                                    avatarUrl = seed.artworkUrl
                                )
                                playlistPermalinkUrl = "https://tidal.com/browse/track/$cleanIdStr"
                                playlistUrn = "tidal_radio:$cleanIdStr"
                                newTracks.addAll(radio)
                            }
                        } else if (isQobuzAlbum) {
                            val pl = com.alananasss.kittytune.data.qobuz.QobuzSearchRepository.getAlbum(context, cleanIdStr)
                            if (pl != null) {
                                isAlbum = true
                                playlistTitle = pl.title.orEmpty()
                                playlistCover = pl.artworkUrl
                                playlistUser = pl.user
                                playlistReleaseDate = pl.releaseDate
                                playlistPermalinkUrl = pl.permalinkUrl
                                playlistUrn = pl.urn
                                newTracks.addAll(pl.tracks ?: emptyList())
                            }
                        } else if (isQobuzPlaylist) {
                            val pl = com.alananasss.kittytune.data.qobuz.QobuzSearchRepository.getPlaylist(context, cleanIdStr)
                            if (pl != null) {
                                isAlbum = false
                                playlistTitle = pl.title.orEmpty()
                                playlistCover = pl.artworkUrl
                                playlistDescription = pl.description
                                playlistUser = pl.user
                                playlistPermalinkUrl = pl.permalinkUrl
                                playlistUrn = pl.urn
                                newTracks.addAll(pl.tracks ?: emptyList())
                            }
                        } else if (isQobuzArtist) {
                            val pl = com.alananasss.kittytune.data.qobuz.QobuzSearchRepository.getArtist(context, cleanIdStr)
                            if (pl != null) {
                                isAlbum = false
                                playlistTitle = pl.title.orEmpty()
                                playlistCover = pl.artworkUrl
                                playlistUser = pl.user
                                playlistPermalinkUrl = pl.permalinkUrl
                                playlistUrn = pl.urn
                                newTracks.addAll(pl.tracks ?: emptyList())
                            }
                        } else if (isDeezerRadio) {
                            // Deezer's own artist radio: a station around the artist,
                            // not just their greatest hits.
                            val radioTracks = com.alananasss.kittytune.data.deezer.DeezerSearchRepository
                                .getRadio(cleanIdStr)
                            if (radioTracks.isNotEmpty()) {
                                val seed = radioTracks.first()
                                isAlbum = false
                                playlistTitle = context.getString(
                                    R.string.deezer_radio_title,
                                    seed.user?.username ?: "Deezer"
                                )
                                playlistCover = seed.artworkUrl
                                defaultIcon = Icons.Rounded.Radio
                                playlistUser = User(
                                    id = seed.user?.id ?: 0L,
                                    username = seed.user?.username ?: "Deezer",
                                    avatarUrl = seed.user?.avatarUrl
                                )
                                playlistPermalinkUrl = "https://www.deezer.com/artist/$cleanIdStr"
                                playlistUrn = "deezer_radio:$cleanIdStr"
                                newTracks.addAll(radioTracks)
                            }
                        } else if (isQobuzRadio) {
                            // A Qobuz station around the seed: the album it belongs
                            // to, the artist, and the artists Qobuz lists as similar.
                            val radioTracks = com.alananasss.kittytune.data.qobuz.QobuzSearchRepository
                                .getRadio(cleanIdStr)
                            if (radioTracks.isNotEmpty()) {
                                val seed = radioTracks.first()
                                isAlbum = false
                                playlistTitle = context.getString(R.string.qobuz_radio_title, seed.title ?: "")
                                playlistCover = seed.artworkUrl
                                defaultIcon = Icons.Rounded.Radio
                                playlistUser = User(
                                    id = seed.user?.id ?: 0L,
                                    username = seed.user?.username ?: "Qobuz",
                                    avatarUrl = seed.user?.avatarUrl
                                )
                                playlistPermalinkUrl = "https://open.qobuz.com/track/$cleanIdStr"
                                playlistUrn = "qobuz_radio:$cleanIdStr"
                                newTracks.addAll(radioTracks)
                            }
                        } else if (isSpotifyRadio) {
                            val isArtistStation = playlistId.startsWith("station_artist:") || playlistId.startsWith("spotify:artist:") || playlistId.startsWith("spotify_artist:")
                            var radioPlaylist = spotifyId?.let {
                                com.alananasss.kittytune.data.spotify.SpotifyRepository.getRadio(it, isArtist = isArtistStation)
                            }
                            if (radioPlaylist == null) {
                                radioPlaylist = spotifyId?.let {
                                    com.alananasss.kittytune.data.spotify.SpotifyRepository.getRadio(it, isArtist = !isArtistStation)
                                }
                            }
                            if (radioPlaylist != null) {
                                isAlbum = false
                                playlistTitle = radioPlaylist.name
                                playlistCover = radioPlaylist.artworkUrl
                                defaultIcon = Icons.Rounded.Radio
                                playlistUser = User(
                                    id = kotlin.math.abs("Spotify".hashCode().toLong()),
                                    username = radioPlaylist.ownerName ?: "Spotify",
                                    avatarUrl = radioPlaylist.artworkUrl
                                )
                                playlistPermalinkUrl = "https://open.spotify.com/playlist/${radioPlaylist.id}"
                                playlistUrn = "spotify:playlist:${radioPlaylist.id}"
                                newTracks.addAll(radioPlaylist.tracks.map { it.toTrack() })
                            } else {
                                val seedTrack = spotifyId?.let {
                                com.alananasss.kittytune.data.spotify.SpotifyRepository.getTrack(it)
                            }
                                val radioTitle = if (seedTrack != null) context.getString(R.string.spotify_radio_title, seedTrack.name) else "Spotify Radio"
                                playlistTitle = radioTitle
                                playlistCover = seedTrack?.artworkUrl
                                defaultIcon = Icons.Rounded.Radio
                                isAlbum = false
                                if (seedTrack != null) {
                                    playlistUser = User(
                                        id = kotlin.math.abs(seedTrack.artists.firstOrNull()?.id?.hashCode()?.toLong() ?: 0L),
                                        username = seedTrack.artistName,
                                        avatarUrl = seedTrack.artists.firstOrNull()?.avatarUrl ?: seedTrack.artworkUrl,
                                        urn = seedTrack.artists.firstOrNull()?.id?.let { "spotify:artist:$it" }
                                    )
                                    playlistPermalinkUrl = seedTrack.shareUrl
                                    val radioList = spotifyId?.let {
                                        com.alananasss.kittytune.data.spotify.SpotifyRepository.getRadioTracks(it)
                                    }.orEmpty()
                                    newTracks.addAll(radioList.map { it.toTrack() })
                                } else {
                                    val artist = spotifyId?.let {
                                        com.alananasss.kittytune.data.spotify.SpotifyRepository.getArtist(it)
                                    }
                                    if (artist != null) {
                                        playlistTitle = "${artist.name} Radio"
                                        playlistCover = artist.avatarUrl ?: artist.headerImageUrl
                                        playlistUser = User(
                                            id = kotlin.math.abs(artist.id.hashCode().toLong()),
                                            username = artist.name,
                                            avatarUrl = artist.avatarUrl,
                                            urn = "spotify:artist:${artist.id}"
                                        )
                                        newTracks.addAll(artist.topTracks.map { it.toTrack() })
                                    }
                                }
                            }
                        } else if (isSystemPlaylistRoute || currentIdLong > 0L) {
                            val isArtistStation = playlistId.startsWith("station_artist:")
                            val isTrackStation = playlistId.startsWith("station:")

                            val likedTrack = if (isTrackStation) {
                                LikeRepository.likedTracks.value.find { it.id == currentIdLong }
                            } else null
                            val historyItem = if (isTrackStation && likedTrack == null) {
                                try {
                                    HistoryRepository.getHistory().first().find { it.numericId == currentIdLong }
                                } catch (e: Exception) { null }
                            } else null

                            val isLocalSpotifyTrack = (likedTrack != null && (likedTrack.source == "spotify" || likedTrack.permalinkUrl?.contains("spotify") == true)) ||
                                    (historyItem != null && (historyItem.source == "spotify" || historyItem.originalUrl?.contains("spotify") == true))

                            val localFallback = if (stableId != 0L) db.getPlaylist(stableId) else null
                            val isLocalSpotify = localFallback?.permalinkUrl?.contains("spotify") == true

                            if (isLocalSpotifyTrack) {
                                val spotifyTrackId = likedTrack?.let {
                                    it.permalinkUrl?.substringAfter("track/")?.substringBefore("?")?.substringBefore("/")
                                        ?: it.permalink?.removePrefix("spotify:track:")
                                        ?: it.user?.urn?.removePrefix("spotify:track:")
                                } ?: historyItem?.let {
                                    it.originalUrl?.substringAfter("track/")?.substringBefore("?")?.substringBefore("/")
                                } ?: cleanIdStr

                                var radioPlaylist = com.alananasss.kittytune.data.spotify.SpotifyRepository.getRadio(spotifyTrackId, isArtist = false)
                                if (radioPlaylist == null) {
                                    radioPlaylist = com.alananasss.kittytune.data.spotify.SpotifyRepository.getRadio(spotifyTrackId, isArtist = true)
                                }
                                if (radioPlaylist != null) {
                                    isAlbum = false
                                    playlistTitle = radioPlaylist.name
                                    playlistCover = radioPlaylist.artworkUrl
                                    defaultIcon = Icons.Rounded.Radio
                                    playlistUser = User(
                                        id = kotlin.math.abs("Spotify".hashCode().toLong()),
                                        username = radioPlaylist.ownerName ?: "Spotify",
                                        avatarUrl = radioPlaylist.artworkUrl
                                    )
                                    playlistPermalinkUrl = "https://open.spotify.com/playlist/${radioPlaylist.id}"
                                    playlistUrn = "spotify:playlist:${radioPlaylist.id}"
                                    newTracks.addAll(radioPlaylist.tracks.map { it.toTrack() })
                                } else {
                                    val seedTrack = com.alananasss.kittytune.data.spotify.SpotifyRepository.getTrack(spotifyTrackId)
                                    val fallbackTitle = likedTrack?.title ?: historyItem?.title ?: "Spotify Radio"
                                    val radioTitle = if (seedTrack != null) context.getString(R.string.spotify_radio_title, seedTrack.name) else context.getString(R.string.spotify_radio_title, fallbackTitle)
                                    playlistTitle = radioTitle
                                    playlistCover = seedTrack?.artworkUrl ?: likedTrack?.artworkUrl ?: historyItem?.imageUrl
                                    defaultIcon = Icons.Rounded.Radio
                                    isAlbum = false
                                    if (seedTrack != null) {
                                        playlistUser = User(
                                            id = kotlin.math.abs(seedTrack.artists.firstOrNull()?.id?.hashCode()?.toLong() ?: 0L),
                                            username = seedTrack.artistName,
                                            avatarUrl = seedTrack.artists.firstOrNull()?.avatarUrl ?: seedTrack.artworkUrl,
                                            urn = seedTrack.artists.firstOrNull()?.id?.let { "spotify:artist:$it" }
                                        )
                                        playlistPermalinkUrl = seedTrack.shareUrl
                                        val radioList = com.alananasss.kittytune.data.spotify.SpotifyRepository.getRadioTracks(spotifyTrackId)
                                        newTracks.addAll(radioList.map { it.toTrack() })
                                    } else if (likedTrack != null) {
                                        newTracks.add(likedTrack)
                                    }
                                }
                            } else if (localFallback != null) {
                                playlistTitle = localFallback.title
                                playlistCover = localFallback.localCoverPath ?: localFallback.artworkUrl
                                playlistUser = User(0, localFallback.artist, null)
                                isUserCreated = localFallback.isUserCreated || localFallback.id < 0
                                isAlbum = localFallback.isAlbum
                                playlistPermalinkUrl = localFallback.permalinkUrl
                            }
                            isLocalPlaylist = isDownloadedView

                            if (isLocalSpotify && localFallback != null) {
                                val permalink = localFallback.permalinkUrl ?: ""
                                val isAlbumType = localFallback.isAlbum || permalink.contains("/album/")
                                val spotifyId = com.alananasss.kittytune.data.spotify.SpotifyRepository
                                    .extractId(permalink)

                                if (isAlbumType) {
                                    val album = com.alananasss.kittytune.data.spotify.SpotifyRepository.getAlbum(spotifyId)
                                    if (album != null) {
                                        isAlbum = true
                                        playlistTitle = album.name
                                        playlistCover = album.artworkUrl
                                        playlistUser = User(
                                            id = kotlin.math.abs(album.artists.firstOrNull()?.id?.hashCode()?.toLong() ?: 0L),
                                            username = album.artistName,
                                            avatarUrl = album.artists.firstOrNull()?.avatarUrl ?: album.artworkUrl,
                                            urn = album.artists.firstOrNull()?.id?.let { "spotify:artist:$it" }
                                        )
                                        playlistReleaseDate = album.releaseDate
                                        playlistPermalinkUrl = "https://open.spotify.com/album/${album.id}"
                                        playlistUrn = "spotify:album:${album.id}"
                                        newTracks.addAll(album.tracks.map { it.toTrack() })
                                    }
                                } else {
                                    val pl = com.alananasss.kittytune.data.spotify.SpotifyRepository.getPlaylist(spotifyId)
                                    if (pl != null) {
                                        isAlbum = false
                                        playlistTitle = pl.name
                                        playlistCover = pl.artworkUrl
                                        playlistDescription = pl.description
                                        playlistUser = User(
                                            id = 0L,
                                            username = pl.ownerName ?: "Spotify",
                                            avatarUrl = pl.artworkUrl
                                        )
                                        playlistPermalinkUrl = "https://open.spotify.com/playlist/${pl.id}"
                                        playlistUrn = "spotify:playlist:${pl.id}"
                                        newTracks.addAll(pl.tracks.map { it.toTrack() })
                                    }
                                }
                            } else {
                                if (currentIdLong > 0L) {
                                    PlaylistSecretTokenStore.rememberFromUrl(currentIdLong, localFallback?.permalinkUrl)
                                }
                                val routeSecretToken = PlaylistSecretTokenStore.extractFromUrl(decodedPlaylistId)
                                    ?: PlaylistSecretTokenStore.extractFromUrl(playlistId)
                                if (currentIdLong > 0L && routeSecretToken != null) {
                                    PlaylistSecretTokenStore.remember(currentIdLong, routeSecretToken)
                                }
                                val directUrn = when {
                                    isSystemPlaylistRoute && !(cleanIdStr.startsWith("http://") || cleanIdStr.startsWith("https://") || cleanIdStr.contains("soundcloud.com") || cleanIdStr.contains("discover/sets/")) -> cleanIdStr
                                    isArtistStation && currentIdLong > 0L -> artistStationUrn(currentIdLong)
                                    isTrackStation && currentIdLong > 0L -> trackStationUrn(currentIdLong)
                                    !isSystemPlaylistRoute && currentIdLong > 0L && (localFallback?.permalinkUrl == null || (!localFallback.permalinkUrl.contains("discover/sets") && !localFallback.permalinkUrl.contains("your-playback") && !localFallback.permalinkUrl.contains("system-playlists"))) -> playlistUrnForId(currentIdLong)
                                    else -> null
                                }
                                if (tracks.isEmpty() && directUrn != null && !isSystemPlaylistRoute && !isArtistStation && !isTrackStation) {
                                    val diskCached = SoundCloudPlaylistRepository.fetcher.peekCached(directUrn)
                                    if (diskCached != null) {
                                        isAlbum = diskCached.isRealAlbum
                                        playlistTitle = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionTitle(diskCached.title ?: playlistTitle, context)
                                        if (!diskCached.fullResArtwork.isNullOrBlank()) playlistCover = diskCached.fullResArtwork
                                        playlistUser = diskCached.user ?: playlistUser
                                        playlistSharing = diskCached.sharing
                                        playlistDescription = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionSubtitle(diskCached.description, context)
                                        playlistTagList = diskCached.tagList
                                        playlistGenre = diskCached.genre
                                        playlistSetType = diskCached.setType
                                        playlistReleaseDate = diskCached.releaseDate
                                        playlistCountdown = diskCached.releaseCountdown
                                        playlistPermalink = diskCached.permalink
                                        playlistPermalinkUrl = diskCached.permalinkUrl
                                        playlistUrn = diskCached.urn
                                        playlistDurationMs = diskCached.durationMs
                                        playlistLikes = diskCached.likesCount
                                        playlistReposts = diskCached.repostsCount
                                        playlistUpdated = com.alananasss.kittytune.data.network.resolvePlaylistUpdatedTimestamp(diskCached.lastModified, diskCached.createdAt)
                                        diskCached.tracks?.let { cachedList ->
                                            if (cachedList.isNotEmpty()) {
                                                tracks.addAll(cachedList)
                                                isLoading = false
                                            }
                                        }
                                    }
                                }
                                val playlistFetchedAt = System.currentTimeMillis()
                                val playlistObj = when {
                                    isOffline && directUrn != null -> {
                                        SoundCloudPlaylistRepository.fetcher.peekCached(directUrn)
                                            ?: throw java.io.IOException("Offline and playlist not cached: $directUrn")
                                    }
                                    isSystemPlaylistRoute -> {
                                        if (cleanIdStr.startsWith("http://") || cleanIdStr.startsWith("https://") || cleanIdStr.contains("soundcloud.com") || cleanIdStr.contains("discover/sets/")) {
                                            val fullUrl = if (cleanIdStr.startsWith("http")) cleanIdStr else "https://soundcloud.com/${cleanIdStr.removePrefix("/")}"
                                            api.resolvePlaylistMobile(fullUrl)
                                        } else {
                                            api.getPlaylistByUrnMobile(cleanIdStr)
                                        }
                                    }
                                    isArtistStation -> api.getPlaylistByUrnMobile(artistStationUrn(currentIdLong))
                                    isTrackStation -> api.getPlaylistByUrnMobile(trackStationUrn(currentIdLong))
                                    localFallback?.permalinkUrl != null && (localFallback.permalinkUrl.contains("discover/sets") || localFallback.permalinkUrl.contains("your-playback") || localFallback.permalinkUrl.contains("system-playlists")) -> {
                                        val fallbackUrl = localFallback.permalinkUrl!!
                                        val fullUrl = if (fallbackUrl.startsWith("http")) fallbackUrl else "https://soundcloud.com/${fallbackUrl.removePrefix("/")}"
                                        api.resolvePlaylistMobile(fullUrl)
                                    }
                                    else -> {
                                        try {
                                            val res = api.getPlaylistResultMobile(
                                                urn = playlistUrnForId(currentIdLong),
                                                secretToken = routeSecretToken,
                                            )
                                            if (res.fromCache) {
                                                soundCloudRevalidatedUnchanged = true
                                            }
                                            res.playlist
                                        } catch (e: Exception) {
                                            if (e is retrofit2.HttpException && e.code() == 404) {
                                                var resolvedPl: Playlist? = null
                                                val cachedUserId = com.alananasss.kittytune.data.local.PlayerPreferences(context).getCachedUserId().takeIf { it != 0L }
                                                    ?: playerViewModel.currentUserId.takeIf { it != 0L }
                                                    ?: try { api.getMePreferMobile().id } catch (_: Exception) { 0L }

                                                if (cachedUserId != 0L) {
                                                    for (yr in listOf(2027, 2026, 2025, 2024, 2023, 2022, 2021, 2020)) {
                                                        val urn = "soundcloud:system-playlists:your-playback:$cachedUserId:$yr"
                                                        val sysUrn = "system_playlist:$urn"
                                                        val h1 = kotlin.math.abs(urn.hashCode().toLong())
                                                        val h2 = kotlin.math.abs(sysUrn.hashCode().toLong())
                                                        val h3 = com.alananasss.kittytune.ui.yearlyplayback.YearlyPlaybackViewModel.extractPlaylistId(urn)
                                                        if (currentIdLong == h1 || currentIdLong == h2 || currentIdLong == h3) {
                                                            resolvedPl = try { api.getPlaylistByUrnMobile(urn) } catch (_: Exception) { null }
                                                            if (resolvedPl != null) break
                                                        }
                                                    }
                                                }

                                                if (resolvedPl == null) {
                                                    val hist = try {
                                                        db.getHistoryItemById(currentIdLong, "playlist:$currentIdLong")
                                                            ?: db.getHistoryItemById(currentIdLong, playlistId)
                                                    } catch (_: Exception) { null }

                                                    if (hist != null) {
                                                        val origUrl = hist.originalUrl
                                                        if (!origUrl.isNullOrBlank()) {
                                                            val urnToFetch = when {
                                                                origUrl.startsWith("system_playlist:") -> origUrl.removePrefix("system_playlist:")
                                                                origUrl.startsWith("soundcloud:system-playlists:") -> origUrl
                                                                else -> null
                                                            }
                                                            if (urnToFetch != null) {
                                                                resolvedPl = try { api.getPlaylistByUrnMobile(urnToFetch) } catch (_: Exception) { null }
                                                            }
                                                        }
                                                        if (resolvedPl == null && (hist.title.contains("Playback", ignoreCase = true) || hist.title.contains("Wrapped", ignoreCase = true))) {
                                                            val yr = Regex("\\b(20\\d\\d)\\b").find(hist.title)?.value
                                                            if (yr != null && cachedUserId != 0L) {
                                                                val urn = "soundcloud:system-playlists:your-playback:$cachedUserId:$yr"
                                                                resolvedPl = try { api.getPlaylistByUrnMobile(urn) } catch (_: Exception) { null }
                                                            }
                                                        }
                                                    }
                                                }

                                                if (resolvedPl != null) {
                                                    val plObj = resolvedPl
                                                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                                        try {
                                                            db.deleteHistoryItem("playlist:$currentIdLong")
                                                            db.deleteHistoryItem(playlistId)
                                                            HistoryRepository.addToHistory(plObj)
                                                        } catch (_: Exception) {}
                                                    }
                                                    resolvedPl
                                                } else if (!localFallback?.permalinkUrl.isNullOrEmpty()) {
                                                    val fallbackUrl = localFallback!!.permalinkUrl!!
                                                    val fullUrl = if (fallbackUrl.startsWith("http")) fallbackUrl else "https://soundcloud.com/${fallbackUrl.removePrefix("/")}"
                                                    api.resolvePlaylistMobile(fullUrl)
                                                } else {
                                                    throw e
                                                }
                                            } else {
                                                throw e
                                            }
                                        }
                                    }
                                }
                                isAlbum = playlistObj.isRealAlbum

                            val rawFetchedTitle = playlistObj.title.takeIf { !it.isNullOrBlank() } ?: playlistTitle
                            playlistTitle = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionTitle(rawFetchedTitle, context)
                            val localCoverFile = java.io.File(context.filesDir, "playlist_cover_${stableId}.jpg")
                            val localInDb = db.getPlaylist(stableId)
                            val hasLocalCover = localInDb?.localCoverPath?.isNotEmpty() == true || localCoverFile.exists()
                            if (!playlistObj.artworkUrl.isNullOrBlank()) {
                                playlistCover = playlistObj.fullResArtwork
                            } else if (hasLocalCover) {
                                playlistCover = localInDb?.localCoverPath ?: localCoverFile.absolutePath
                            } else if (!playlistObj.fullResArtwork.isNullOrBlank()) {
                                playlistCover = playlistObj.fullResArtwork
                            }
                            if (localInDb != null) {
                                db.updatePlaylist(
                                    localInDb.copy(
                                        title = playlistObj.title.takeIf { !it.isNullOrBlank() } ?: localInDb.title,
                                        artworkUrl = playlistObj.fullResArtwork.takeIf { !it.isNullOrBlank() } ?: localInDb.artworkUrl,
                                        artist = playlistObj.user?.username ?: localInDb.artist,
                                        permalinkUrl = playlistObj.permalinkUrl ?: localInDb.permalinkUrl,
                                        trackCount = playlistObj.trackCount ?: playlistObj.tracks?.size ?: localInDb.trackCount,
                                        isAlbum = playlistObj.isRealAlbum
                                    )
                                )
                            }
                            playlistUser = playlistObj.user ?: playlistUser
                            val currentUserId = playerViewModel.currentUserId.takeIf { it != 0L }
                                ?: com.alananasss.kittytune.data.local.PlayerPreferences(context).getCachedUserId().takeIf { it != 0L }
                            val currentUsername = playerViewModel.currentUser?.username
                                ?: com.alananasss.kittytune.data.local.PlayerPreferences(context).getCachedUsername()
                            val isOwnedByCurrentAccount = (playlistUser?.id != null && playlistUser?.id != 0L && playlistUser?.id == currentUserId) ||
                                (!currentUsername.isNullOrBlank() && (playlistObj.user?.username?.equals(currentUsername, ignoreCase = true) == true || playlistUser?.username?.equals(currentUsername, ignoreCase = true) == true))
                            isUserCreated = currentIdLong < 0 || (localInDb?.isUserCreated == true) || isOwnedByCurrentAccount
                            if (isOwnedByCurrentAccount && currentIdLong > 0 && stableId == currentIdLong &&
                                !isSystemPlaylistRoute && !isArtistStation && !isTrackStation &&
                                com.alananasss.kittytune.data.PlaylistTrackEdits.isComplete(playlistObj.trackCount, playlistObj.tracks)
                            ) {
                                ownedRemoteTrackIds = playlistObj.tracks.orEmpty().map { it.id }
                                ownedRemoteFetchedAt = playlistFetchedAt
                            }
                            playlistSharing = playlistObj.sharing
                            playlistDescription = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionSubtitle(playlistObj.description, context)
                            playlistTagList = playlistObj.tagList
                            playlistGenre = playlistObj.genre
                            playlistSetType = playlistObj.setType
                            playlistReleaseDate = playlistObj.releaseDate
                            playlistCountdown = playlistObj.releaseCountdown
                            playlistPermalink = playlistObj.permalink
                            playlistUrn = playlistObj.urn
                            playlistDurationMs = playlistObj.durationMs
                            playlistLikes = playlistObj.likesCount
                            playlistReposts = playlistObj.repostsCount
                            playlistUpdated = com.alananasss.kittytune.data.network.resolvePlaylistUpdatedTimestamp(playlistObj.lastModified, playlistObj.createdAt)
                            playlistPermalinkUrl = playlistObj.permalinkUrl.takeIf { !it.isNullOrBlank() }
                                ?: if (isArtistStation) "https://soundcloud.com/discover/sets/artist-stations:$currentIdLong"
                                else if (isTrackStation) "https://soundcloud.com/discover/sets/track-stations:$currentIdLong"
                                else null
                            val rawTracks = playlistObj.tracks ?: emptyList()
                            val incompleteIds =
                                rawTracks.filter { it.title.isNullOrBlank() || it.user == null }.map { it.id }

                            if (incompleteIds.isNotEmpty()) {
                                val fetchedTracksMap = fetchTrackBatches<Track>(incompleteIds, { it.id }) { ids ->
                                    api.fetchTracksByIdStringMobile(ids)
                                }
                                val hydratedList = rawTracks.map { track ->
                                    if (track.title.isNullOrBlank() || track.user == null) fetchedTracksMap[track.id]
                                        ?: track else track
                                }
                                newTracks.addAll(hydratedList)
                            } else {
                                newTracks.addAll(rawTracks)
                            }

                            // A long playlist's parts are the rest of it (issue #128): read them all and put
                            // their tracks after the head's, in order, as SoundCloud holds them.
                            val partIds = com.alananasss.kittytune.data.PlaylistPartsStore.partsOf(stableId)
                            if (partIds.isNotEmpty() && stableId == currentIdLong) {
                                val parts = kotlinx.coroutines.coroutineScope {
                                    partIds.map { id ->
                                        async {
                                            runCatching { api.getPlaylistMobile(id, forceRefresh = true) }
                                                .onFailure { e ->
                                                    // Deleted on the website: it is no longer part of anything.
                                                    if (e is retrofit2.HttpException && e.code() == 404) {
                                                        com.alananasss.kittytune.data.PlaylistPartsStore.removePart(stableId, id)
                                                    }
                                                }
                                                .getOrNull()
                                        }
                                    }.awaitAll()
                                }
                                val partTracks = parts.flatMap { it?.tracks.orEmpty() }
                                val missing = partTracks.filter { it.title.isNullOrBlank() || it.user == null }.map { it.id }
                                val fetched = if (missing.isEmpty()) emptyMap() else runCatching {
                                    api.fetchTracksByIdsMobile(missing).associateBy { it.id }
                                }.getOrDefault(emptyMap())
                                val seen = newTracks.map { it.id }.toHashSet()
                                newTracks.addAll(partTracks.map { fetched[it.id] ?: it }.filter { seen.add(it.id) })
                                // The whole chain is SoundCloud's list now; read incompletely, nothing is reconciled.
                                // A part gone for good (404) is unlinked above and does not hold the reconcile back.
                                val stillLinked = com.alananasss.kittytune.data.PlaylistPartsStore.partsOf(stableId).toSet()
                                val allRead = partIds.zip(parts).all { (id, p) ->
                                    id !in stillLinked || (p != null && com.alananasss.kittytune.data.PlaylistTrackEdits.isComplete(p.trackCount, p.tracks))
                                }
                                ownedRemoteTrackIds = ownedRemoteTrackIds?.takeIf { allRead }?.plus(partTracks.map { it.id })
                                localInDb?.let { db.updatePlaylist(it.copy(trackCount = newTracks.size)) }
                            }
                        }
                    }
                }
            }
        }

            if (stableId != 0L && playlistId != "likes" && playlistId != "downloads" && playlistId != "local_files" && !playlistId.startsWith("vk_playlist:")) {
                // For a playlist this account owns, SoundCloud is the truth. A local ref it does not hold —
                // a track past its 500, or one removed on another device — used to be added back here, so
                // the phone showed 503 tracks where SoundCloud and the desktop had 500 (issue #171).
                val droppedRefs = ownedRemoteTrackIds?.let { remoteIds ->
                    DownloadManager.reconcileOwnedPlaylistRefs(stableId, remoteIds, ownedRemoteFetchedAt)
                }.orEmpty()
                val localDbTracks = db.getTracksForPlaylistSync(stableId).filter {
                    it.id !in droppedRefs && (!isDownloadedView || it.localAudioPath.isNotEmpty())
                }
                if (localDbTracks.isNotEmpty()) {
                    val localMappedTracks = localDbTracks.map { local -> local.toTrack() }
                    if (newTracks.isEmpty()) {
                        newTracks.addAll(localMappedTracks)
                    } else {
                        val seenIds = newTracks.mapTo(hashSetOf()) { it.id }
                        for (lt in localMappedTracks) {
                            if (seenIds.add(lt.id)) {
                                newTracks.add(lt)
                            }
                        }
                        // Manual track order in someone else's (non-user-created) playlist lives only
                        // in local refs (addedAt) — it must not be synced to the server.
                        // Previously every fresh network request wiped the manual reorder
                        // with the server order; now the user's order
                        // is restored on top of the network list. For imported
                        // spotify/deezer/tidal/qobuz playlists this also works:
                        // the branch used to be cut off by the umbrella isSpecialSystemScreen.
                        if (!isUserCreated && !isDownloadedView &&
                            (!isSpecialSystemScreen || isImportedReorderablePlaylist) &&
                            newTracks.size > 1
                        ) {
                            val rank = localDbTracks.mapIndexed { index, local -> local.id to index }.toMap()
                            val knownCount = newTracks.count { rank.containsKey(it.id) }
                            if (rank.isNotEmpty() && knownCount > 1) {
                                val known = newTracks.filter { rank.containsKey(it.id) }
                                    .sortedBy { rank[it.id]!! }
                                val unknown = newTracks.filter { !rank.containsKey(it.id) }
                                newTracks.clear()
                                newTracks.addAll(known + unknown)
                            }
                        }
                    }
                }
            }

            if (playlistId != "likes") {
                val keepExistingTracks = soundCloudRevalidatedUnchanged &&
                    tracks.size == newTracks.size &&
                    tracks.indices.all { i -> tracks[i].id == newTracks[i].id }
                if (!keepExistingTracks) {
                    tracks.clear()
                    tracks.addAll(newTracks)
                }
                if (newTracks.isEmpty() && PlaylistDetailCache.isCacheableId(playlistId)) {
                    PlaylistDetailCache.invalidate(playlistId)
                } else if (newTracks.isNotEmpty() && PlaylistDetailCache.isCacheableId(playlistId)) {
                    PlaylistDetailCache.put(
                        playlistId,
                        PlaylistDetailCache.Snapshot(
                            playlistTitle = playlistTitle,
                            playlistCover = playlistCover,
                            playlistUser = playlistUser,
                            playlistArtists = playlistArtists,
                            isAlbum = isAlbum,
                            isUserCreated = isUserCreated,
                            isLocalPlaylist = isLocalPlaylist,
                            playlistSharing = playlistSharing,
                            playlistDescription = playlistDescription,
                            playlistGenre = playlistGenre,
                            playlistTagList = playlistTagList,
                            playlistSetType = playlistSetType,
                            playlistReleaseDate = playlistReleaseDate,
                            playlistCountdown = playlistCountdown,
                            playlistPermalink = playlistPermalink,
                            playlistPermalinkUrl = playlistPermalinkUrl,
                            playlistUrn = playlistUrn,
                            playlistDurationMs = playlistDurationMs,
                            playlistLikes = playlistLikes,
                            playlistReposts = playlistReposts,
                            playlistUpdated = playlistUpdated,
                            tracks = newTracks.toList(),
                            fetchedAtMs = loadStartedAt,
                            stableId = stableId,
                        )
                    )
                }
            }

            if (playlistId == "downloads") {
                downloadedPlaylists.clear()
                downloadedPlaylists.addAll(newDownloadedPlaylists)
            }

        } catch (e: Exception) {
            e.printStackTrace()
            if (e is retrofit2.HttpException && e.code() == 404) {
                isNotFound = true
                if (playlistId.contains("your-playback")) {
                    val yr = playlistId.substringAfterLast(":", "")
                    if (yr.isNotEmpty()) {
                        playlistTitle = "SoundCloud Playback $yr"
                    }
                }
            }
        } finally {
            isLoading = false
        }
    }

    if (playlistId.startsWith("yt_radio:") && !hasSavedRadio) {
        playlistTitle = youtubeRadioViewModel.playlistTitle
        playlistCover = youtubeRadioViewModel.playlistCover
        playlistUser = youtubeRadioViewModel.playlistUser
        tracks.clear()
        tracks.addAll(youtubeRadioViewModel.tracks)
        isLoading = youtubeRadioViewModel.isLoading
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(if (isUserCreated) R.string.dialog_delete_playlist_title else R.string.dialog_delete_playlist_from_lib_title)) },
            text = { Text(stringResource(R.string.dialog_delete_playlist_msg)) },
            confirmButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) {
                    if (stableId != 0L) {
                        DownloadManager.deletePlaylist(
                            playlistId = stableId,
                            forceUserCreated = isUserCreated,
                            forcePermalink = playlistPermalinkUrl
                        )
                    }
                    showDeleteDialog = false
                    onBackClick()
                }) {
                    Text(stringResource(R.string.btn_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) {
                    showDeleteDialog = false
                }) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }

    if (showRemoveDownloadDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveDownloadDialog = false },
            title = { Text(stringResource(R.string.dialog_remove_download_title)) },
            text = { Text(stringResource(R.string.dialog_remove_download_msg)) },
            confirmButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) {
                    if (playlistId == "likes") {
                        DownloadManager.removeDownloads(tracksToDisplay)
                    } else if (stableId != 0L) {
                        DownloadManager.removePlaylistDownloads(stableId, tracksToDisplay)
                    }

                    showRemoveDownloadDialog = false
                    if (isDownloadedView) {
                        onBackClick()
                    }

                }) { Text(stringResource(R.string.btn_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) {
                    showRemoveDownloadDialog = false
                }) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }

    if (showRenameDialog) {
        EditPlaylistScreen(
            initialTitle = playlistTitle,
            initialDescription = playlistDescription,
            initialSharing = playlistSharing,
            initialTagList = playlistTagList,
            initialGenre = playlistGenre,
            initialSetType = playlistSetType,
            initialReleaseDate = playlistReleaseDate,
            initialPermalink = playlistPermalink,
            playlistUser = playlistUser,
            onDismissRequest = { showRenameDialog = false },
            onSave = { newTitle, newDesc, newSharing, newTags, newGenre, newSetType, newReleaseDate, newPermalink ->
                if (currentIdLong != 0L) {
                    DownloadManager.editPlaylistMetadata(
                        playlistId = currentIdLong,
                        newTitle = newTitle,
                        newDescription = newDesc,
                        newSharing = newSharing,
                        newTagList = newTags,
                        newPermalink = newPermalink,
                        newGenre = newGenre,
                        newSetType = newSetType,
                        newReleaseDate = newReleaseDate,
                        syncToCloud = isUserCreated && !isDownloadedView && currentIdLong > 0
                    )
                    playlistTitle = newTitle
                    playlistDescription = newDesc
                    playlistSharing = newSharing
                    playlistTagList = newTags
                    playlistGenre = newGenre
                    playlistSetType = newSetType
                    playlistReleaseDate = newReleaseDate
                    playlistPermalink = newPermalink
                }
                showRenameDialog = false
            }
        )
    }

    val playbackContext = remember(playlistId, playlistTitle, playlistCover, playlistUser, isAlbum, isArtistView, playlistUrn) {
        val creatorName = playlistUser?.username
        val isVerified = playlistUser?.verified == true
        val effectiveNavId = when {
            playlistUrn?.startsWith("soundcloud:system-playlists:") == true -> "system_playlist:$playlistUrn"
            isSystemPlaylistRoute -> if (playlistId.startsWith("system_playlist:")) playlistId else "system_playlist:$cleanIdStr"
            else -> playlistId
        }

        when {
            playlistId == "likes" -> PlaybackContext(
                context.getString(R.string.context_playlist, context.getString(R.string.lib_liked_tracks)),
                "likes",
                playlistCover,
                artistName = null
            )

            playlistId == "downloads" -> PlaybackContext(
                context.getString(R.string.context_playlist, context.getString(R.string.lib_downloads)),
                "downloads",
                playlistCover,
                artistName = null
            )

            isArtistView -> PlaybackContext(
                context.getString(R.string.generic_artist) + " • " + playlistTitle,
                effectiveNavId,
                playlistCover,
                artistName = playlistTitle,
                isVerified = isVerified
            )

            playlistId.startsWith("station") || playlistId.startsWith("yt_radio:") -> PlaybackContext(
                context.getString(R.string.context_station, playlistTitle),
                effectiveNavId,
                playlistCover,
                artistName = null,
                isVerified = isVerified
            )

            isAlbum -> PlaybackContext(
                context.getString(R.string.context_album, playlistTitle),
                effectiveNavId,
                playlistCover,
                artistName = creatorName,
                isVerified = isVerified
            )

            else -> PlaybackContext(
                context.getString(R.string.context_playlist, playlistTitle),
                effectiveNavId,
                playlistCover,
                artistName = creatorName,
                isVerified = isVerified
            )
        }
    }

    if (showPlaylistSortSheet) {
        com.alananasss.kittytune.ui.common.KittyModalBottomSheet(
            onDismissRequest = { showPlaylistSortSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                val options = listOf(
                    TrackSortBy.RECENTLY_ADDED to stringResource(R.string.sort_recently_added),
                    TrackSortBy.FIRST_ADDED to stringResource(R.string.sort_first_added),
                    TrackSortBy.TITLE_AZ to stringResource(R.string.sort_title_az),
                    TrackSortBy.ARTIST_AZ to stringResource(R.string.sort_artist_az)
                )

                options.forEach { (sortType, label) ->
                    val isSelected = playlistSortBy == sortType
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                view.performAppHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                playlistSortBy = sortType
                                if (playlistId == "downloads") DownloadsChoices.save(context, sortType)
                                showPlaylistSortSheet = false
                            }
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        if (isSelected) {
                            Spacer(modifier = Modifier.weight(1f))
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // Mix mode adds the harmonic smart sort on top of the plain orders.
                if (isMixMode) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                view.performAppHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                showPlaylistSortSheet = false
                                applySmartMixSort()
                            }
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.mix_smart_sort),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Icon(
                            Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }

    val backgroundColor = MaterialTheme.colorScheme.solidBackground

    val windowSizeInfo = com.alananasss.kittytune.ui.common.rememberWindowSizeInfo()

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Scaffold(containerColor = Color.Transparent) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    if (playlistId == "likes") {
                        // The colour of the liked songs, from the top of their page: the covers' colours mixed and
                        // drawn toward the theme, drifting and shimmering while the likes are playing, fading out
                        // when they are not (desktop PR #77, mobile UI — the flat gradient stood here before).
                        Box(modifier = Modifier.fillMaxWidth().height(500.dp).meltsIntoPage()) {
                            LikesAura(
                                likes = rawTracks,
                                playerViewModel = playerViewModel,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier.fillMaxSize().background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            backgroundColor.copy(alpha = 0.3f),
                                            backgroundColor.copy(alpha = 0.8f),
                                            backgroundColor
                                        )
                                    )
                                )
                            )
                        }
                    } else if (!playlistCover.isNullOrEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().height(500.dp).meltsIntoPage()) {
                            AsyncImage(
                                model = effectiveCoverModel,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize().blur(100.dp).alpha(0.6f),
                                contentScale = ContentScale.Crop
                            )
                            Box(
                                modifier = Modifier.fillMaxSize().background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            backgroundColor.copy(alpha = 0.3f),
                                            backgroundColor.copy(alpha = 0.8f),
                                            backgroundColor
                                        )
                                    )
                                )
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(300.dp).background(
                                Brush.verticalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        MaterialTheme.colorScheme.background
                                    )
                                )
                            )
                        )
                    }

                    Box(
                        modifier = if (windowSizeInfo.isTablet) Modifier.widthIn(max = 820.dp)
                            .fillMaxSize() else Modifier.fillMaxSize()
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 180.dp)
                        ) {
                            item {
                                Spacer(modifier = Modifier.statusBarsPadding().height(90.dp))
                                Column(modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 16.dp)) {
                                    val isHeaderLoading = isLoading && playlistId != "likes" && playlistTitle.isBlank() && playlistCover.isNullOrEmpty() && defaultIcon == null
                                    Box {
                                        Card(
                                            shape = if (isArtistView) CircleShape else RoundedCornerShape(12.dp),
                                            elevation = CardDefaults.cardElevation(12.dp),
                                            modifier = Modifier.size(160.dp)
                                        ) {
                                            if (!playlistCover.isNullOrEmpty()) AsyncImage(
                                                model = effectiveCoverModel,
                                                contentDescription = null,
                                                modifier = Modifier.fillMaxSize().viewableCover(playlistCover),
                                                contentScale = ContentScale.Crop
                                            )
                                            else if (defaultIcon != null) Box(
                                                modifier = Modifier.fillMaxSize()
                                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    defaultIcon!!,
                                                    null,
                                                    modifier = Modifier.size(64.dp),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            else if (isHeaderLoading) ShimmerBox(
                                                modifier = Modifier.fillMaxSize(),
                                                shape = if (isArtistView) CircleShape else RoundedCornerShape(12.dp),
                                                tone = ShimmerTone.OnContainer
                                            )
                                            else Box(
                                                Modifier.fillMaxSize()
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    if (isArtistView) Icons.Rounded.Person else Icons.Default.MusicNote,
                                                    null,
                                                    modifier = Modifier.size(64.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        if (isUserCreated) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                                modifier = Modifier.align(Alignment.BottomEnd)
                                                    .offset(x = 8.dp, y = 8.dp).hapticClickable {
                                                    photoPickerLauncher.launch(
                                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                    )
                                                }) {
                                                Icon(
                                                    Icons.Outlined.Image,
                                                    stringResource(R.string.storage_change_btn),
                                                    modifier = Modifier.padding(8.dp),
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(20.dp))
                                    if (isHeaderLoading) {
                                        ShimmerLine(Modifier.width(220.dp).height(28.dp))
                                        Spacer(Modifier.height(8.dp))
                                        ShimmerLine(Modifier.width(140.dp).height(16.dp), tone = ShimmerTone.Accent)
                                    } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = playlistTitle,
                                            style = MaterialTheme.typography.headlineMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (playlistSharing == "private" || playlistSharing == "secret") {
                                            Spacer(Modifier.width(8.dp))
                                            Icon(
                                                imageVector = androidx.compose.material.icons.Icons.Rounded.Lock,
                                                contentDescription = "Private",
                                                modifier = Modifier.size(24.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    // An album sung mostly by one artist is credited to that artist, not the account
                                    // that posted it: the tracks carry the real credit (desktop PR #77).
                                    val headerArtistName = remember(rawTracks.size, isAlbum, playlistUser) {
                                        if (isAlbum && playlistUser?.urn?.startsWith("spotify") != true) {
                                            albumCreditFor(rawTracks)
                                        } else {
                                            playlistUser?.username
                                        }
                                    }
                                    if (isArtistView) {
                                        val providerBadge = when {
                                            isQobuzArtist -> stringResource(R.string.generic_artist) + " • Qobuz"
                                            isDeezerArtist -> stringResource(R.string.generic_artist) + " • Deezer"
                                            isYoutubeArtist -> stringResource(R.string.generic_artist) + " • YouTube"
                                            isTidalArtist -> stringResource(R.string.generic_artist) + " • TIDAL"
                                            else -> stringResource(R.string.generic_artist)
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                            ) {
                                                Text(
                                                    text = providerBadge,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    } else if (playlistUser != null && playlistCreatorNavId != null) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .hapticClickable {
                                                    val creator = playlistUser!!
                                                    if (playlistArtists.count { it.id.isNotBlank() } > 1) {
                                                        playerViewModel.navigateToArtistChoice(
                                                            playlistArtists,
                                                            creator.id
                                                        )
                                                    } else {
                                                        onNavigate(playlistCreatorNavId!!)
                                                    }
                                                }
                                                .padding(vertical = 4.dp, horizontal = 2.dp)
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    R.string.playlist_by_user,
                                                    headerArtistName ?: ""
                                                ),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            if (playlistUser?.verified == true) {
                                                Spacer(Modifier.width(4.dp))
                                                Icon(
                                                    Icons.Rounded.Verified,
                                                    null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    } else if (playlistUser?.username != null) {
                                        Text(
                                            text = stringResource(
                                                R.string.playlist_by_user,
                                                headerArtistName ?: ""
                                            ),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onBackground
                                                .copy(alpha = 0.7f)
                                        )
                                    }
                                    }
                                    Spacer(Modifier.height(8.dp))

                                    val durationText = if (showTotalDuration) formatPlaylistTotalDuration(context.resources, totalDurationMs) else ""

                                    val trackCountText = when {
                                        isArtistView -> {
                                            val count = tracksToDisplay.size
                                            if (count == 0 && playlistSearchQuery.isNotEmpty()) {
                                                stringResource(R.string.no_tracks_found_filter)
                                            } else {
                                                val base = stringResource(R.string.new_releases_popular_tracks) + " • " + pluralStringResource(R.plurals.playlist_num_tracks, count, count)
                                                if (durationText.isNotEmpty()) "$base • $durationText" else base
                                            }
                                        }
                                        playlistId.startsWith("yt_radio:") -> stringResource(R.string.radio) + " • YouTube"
                                        isLoading && playlistId != "likes" -> "..."
                                        else -> {
                                            // The page of downloads says what there is in all, whatever its filter leaves.
                                            val count = if (playlistId == "downloads") rawTracks.size else tracksToDisplay.size
                                            if (count == 0 && playlistSearchQuery.isNotEmpty()) {
                                                stringResource(R.string.no_tracks_found_filter)
                                            } else {
                                                // Order matters: the count and the TOTAL LISTEN
                                            // TIME come first, the release date trails last —
                                            // the date must never displace the duration. On
                                            // albums the duration shows even when the general
                                            // playlist-duration switch is off.
                                            val albumDurationText = if (isAlbum && durationText.isEmpty()) {
                                                formatPlaylistTotalDuration(context.resources, tracksToDisplay.sumOf { it.actualDurationMs })
                                            } else durationText
                                            var base = pluralStringResource(R.plurals.playlist_num_tracks, count, count)
                                            if (albumDurationText.isNotEmpty()) base = "$base • $albumDurationText"
                                            if (isAlbum) {
                                                val releaseText = when (remember { prefs.getAlbumReleaseDateDisplay() }) {
                                                    com.alananasss.kittytune.data.local.ReleaseDateDisplay.OFF -> null
                                                    com.alananasss.kittytune.data.local.ReleaseDateDisplay.FULL ->
                                                        playlistReleaseDate?.let { com.alananasss.kittytune.ui.profile.ReleaseDate.text(it) }
                                                    com.alananasss.kittytune.data.local.ReleaseDateDisplay.SHORT ->
                                                        playlistReleaseDate?.let { com.alananasss.kittytune.ui.profile.ReleaseDate.shortText(it) }
                                                }
                                                if (!releaseText.isNullOrEmpty()) base = "$base • $releaseText"
                                            }
                                            base
                                            }
                                        }
                                    }

                                    if (isLoading && playlistId != "likes") {
                                        ShimmerLine(Modifier.width(120.dp).height(13.dp))
                                    } else if (trackCountText.isNotEmpty()) {
                                        Text(
                                            text = trackCountText,
                                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }

                                    if (!isArtistView) {
                                        PlaylistHeaderDetails(
                                            likes = playlistLikes,
                                            reposts = playlistReposts,
                                            updated = playlistUpdated,
                                            releaseDate = playlistReleaseDate.takeIf { isAlbum },
                                            description = playlistDescription,
                                            genre = playlistGenre,
                                            tagList = playlistTagList,
                                            onTag = { tag ->
                                                onNavigate("tag:${android.net.Uri.encode(tag)}")
                                            },
                                        )
                                    }

                                    Spacer(Modifier.height(16.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Start
                                    ) {
                                        if (((isLocalPlaylist && !isDownloadedView) || isUserCreated) && !isYoutubeRadio) {
                                            IconButton(
                                                onClick = hapticAction(HapticKind.UI) { newPlaylistName = playlistTitle; showRenameDialog = true },
                                                shapes = IconButtonDefaults.shapes()
                                            ) {
                                                Icon(
                                                    Icons.Outlined.Edit,
                                                    stringResource(R.string.profile_edit),
                                                    tint = MaterialTheme.colorScheme.onBackground
                                                )
                                            }
                                        }
                                        if (playlistId != "downloads" && playlistId != "likes" && playlistId != "local_files") {

                                            if (isUserCreated && !isDownloadedView) {
                                                IconButton(
                                                    onClick = hapticAction(HapticKind.UI) { showDeleteDialog = true },
                                                    shapes = IconButtonDefaults.shapes()
                                                ) {
                                                    Icon(
                                                        Icons.Default.Delete,
                                                        stringResource(R.string.btn_delete),
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            } else {
                                                val altSysId = playlistUrn?.let { com.alananasss.kittytune.ui.yearlyplayback.YearlyPlaybackViewModel.extractPlaylistId(it) }
                                                val isPlaylistLiked = likedPlaylistsRepo.contains(stableId) || likedPlaylistsRepo.contains(legacyStableId) || (altSysId != null && likedPlaylistsRepo.contains(altSysId))
                                                IconButton(
                                                    onClick = hapticAction(HapticKind.UI) {
                                                        val savedPermalink = radioRoutePermalink ?: playlistPermalinkUrl
                                                        if (!isPlaylistLiked) {
                                                            val targetPlaylist = Playlist(
                                                                id = stableId,
                                                                title = playlistTitle,
                                                                artworkUrl = playlistCover,
                                                                calculatedArtworkUrl = null,
                                                                // Everything in it, not what a search or a filter
                                                                // leaves; unknown while loading.
                                                                trackCount = rawTracks.size.takeIf { it > 0 },
                                                                user = playlistUser ?: User(0, playlistUser?.username ?: "", null),
                                                                tracks = rawTracks.toList(),
                                                                isAlbum = isAlbum,
                                                                // Save the route that can reopen this radio, not the
                                                                // transient remote playlist it resolved to.
                                                                permalinkUrl = savedPermalink ?: shareUrl,
                                                                urn = playlistUrn
                                                            )
                                                            DownloadManager.importPlaylistToLibrary(
                                                                playlist = targetPlaylist,
                                                                tracks = rawTracks.toList(),
                                                                syncToCloud = radioRoutePermalink == null && !com.alananasss.kittytune.data.local.ExternalPlaylists.isExternalProvider(
                                                                    savedPermalink ?: shareUrl,
                                                                    playlistUrn
                                                                ) && !playlistId.startsWith("spotify") && !playlistId.startsWith("station_spotify"),
                                                                likePlaylist = true
                                                            )
                                                            if (legacyStableId != stableId && likedPlaylistsRepo.contains(legacyStableId)) {
                                                                LikeRepository.togglePlaylistLike(
                                                                    legacyStableId,
                                                                    false,
                                                                    savedPermalink,
                                                                    playlistUrn
                                                                )
                                                            }
                                                        } else {
                                                            LikeRepository.togglePlaylistLike(
                                                                stableId,
                                                                false,
                                                                savedPermalink,
                                                                playlistUrn
                                                            )
                                                            if (legacyStableId != stableId) {
                                                                LikeRepository.togglePlaylistLike(
                                                                    legacyStableId,
                                                                    false,
                                                                    savedPermalink,
                                                                    playlistUrn
                                                                )
                                                            }
                                                        }
                                                    },
                                                    shapes = IconButtonDefaults.shapes()
                                                ) {
                                                    if (isPlaylistLiked) {
                                                        Icon(
                                                            Icons.Rounded.Favorite,
                                                            stringResource(R.string.lib_liked_tracks),
                                                            tint = MaterialTheme.colorScheme.primary
                                                        )
                                                    } else {
                                                        Icon(
                                                            Icons.Outlined.FavoriteBorder,
                                                            stringResource(R.string.menu_add_playlist),
                                                            tint = MaterialTheme.colorScheme.onBackground
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (!isYoutubeRadio && playlistId != "downloads" && tracksToDisplay.isNotEmpty()) {
                                            Spacer(Modifier.width(8.dp))
                                            DownloadSplitButton(
                                                title = playlistTitle,
                                                shown = tracksToDisplay,
                                                savedIds = downloadedIds,
                                                batch = downloadBatch,
                                                isFullyDownloaded = isFullyDownloaded,
                                                // Whole or in part: fetching some songs or stopping early leaves a list half saved.
                                                canRemove = isFullyDownloaded || (tracksToDisplay.any { it.id in downloadedIds } &&
                                                    (playlistId == "likes" || playlistInDb?.isDownloaded == true)),
                                                start = { chosen ->
                                                    if (playlistId == "likes") {
                                                        DownloadManager.downloadBatch(chosen, DownloadManager.LIKES_BATCH_ID, playlistTitle, chosen.first().artworkUrl)
                                                    } else if (stableId != 0L) {
                                                        val playlist = Playlist(
                                                            id = stableId,
                                                            title = playlistTitle,
                                                            artworkUrl = playlistCover,
                                                            calculatedArtworkUrl = null,
                                                            trackCount = tracks.size,
                                                            user = playlistUser,
                                                            tracks = null,
                                                            permalinkUrl = playlistPermalinkUrl ?: shareUrl.takeIf { "-stations:" in it },
                                                            urn = playlistUrn,
                                                            isAlbum = isAlbum
                                                        )
                                                        DownloadManager.downloadPlaylist(playlist, tracks.toList(), chosen)
                                                    }
                                                },
                                                onRemove = { showRemoveDownloadDialog = true },
                                                onOpenSettings = { onNavigate("storage") },
                                                auto = when {
                                                    playlistId == "likes" -> autoLikes
                                                    // Radios and other services' lists change by themselves, or cannot be read again.
                                                    isAlbumOrPlaylist -> stableId in autoPlaylists
                                                    else -> null
                                                },
                                                onAutoChange = { on ->
                                                    if (playlistId == "likes") AutoDownloadLibrary.setLikes(on)
                                                    else if (on) AutoDownloadLibrary.keepPlaylist(Playlist(stableId, playlistTitle, playlistCover, null, tracks.size, playlistUser, null, permalinkUrl = playlistPermalinkUrl, urn = playlistUrn, isAlbum = isAlbum))
                                                    else AutoDownloadLibrary.setPlaylist(stableId, on = false)
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            if (playlistCountdown != null) item(key = "release_countdown") {
                                com.alananasss.kittytune.ui.release.AlbumReleaseCountdown(playlistCountdown, playlistCover, Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp))
                            }

                            item {
                                if (playlistId == "downloads") {
                                    DownloadsInProgress(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp))
                                } else {
                                    // Kept while it folds away, when there is no batch to draw any more.
                                    var lastBatch by remember { mutableStateOf(downloadBatch) }
                                    if (downloadBatch != null) lastBatch = downloadBatch
                                    AnimatedVisibility(
                                        visible = isPlaylistDownloading,
                                        enter = fadeIn() + expandVertically(),
                                        exit = fadeOut() + shrinkVertically()
                                    ) {
                                        lastBatch?.let {
                                            DownloadBatchCard(it, downloadProgress, Modifier.padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp))
                                        }
                                    }
                                }
                            }

                            if (isLoading && playlistId != "likes") {
                                item(key = "playlist_tracks_shimmer") {
                                    ShimmerHost(Modifier.fillMaxWidth()) {
                                        Column(Modifier.fillMaxWidth()) {
                                            if (rawTracks.isEmpty()) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 24.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                ) {
                                                    ShimmerConnectedButtons(
                                                        height = 50.dp,
                                                        fillWidth = true,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    ShimmerCircle(size = 48.dp)
                                                    ShimmerCircle(size = 48.dp)
                                                }
                                                Spacer(Modifier.height(12.dp))
                                            }
                                            repeat(12) { idx ->
                                                TrackListItemShimmer(index = idx)
                                            }
                                        }
                                    }
                                }
                            } else {
                                val isReallyEmpty = rawTracks.isEmpty()
                                        && (playlistId != "downloads" || downloadedPlaylists.isEmpty())
                                        && !isYoutubeRadio

                                if (isReallyEmpty) {
                                    item {
                                        EmptyPlaylistView(
                                            playlistId = playlistId,
                                            isUserCreated = isUserCreated,
                                            isNotFound = isNotFound,
                                            onBackClick = onBackClick,
                                            onOpenLibrary = { onNavigate("library") },
                                        )
                                    }
                                } else {
                                    if (isYoutubeRadio && rawTracks.isEmpty()) {
                                        item {
                                            Box(
                                                modifier = Modifier.fillMaxWidth().height(200.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                ContainedLoadingIndicator()
                                            }
                                        }
                                    }
                                    if (rawTracks.isNotEmpty() || playlistId == "downloads") {
                                        item(key = "search_and_buttons") {
                                            if (tracksToDisplay.isNotEmpty()) {
                                                // In Mix mode the playlist's play control transforms into the
                                                // Pioneer-CDJ-style round button — the green disc with the double
                                                // rim and the soft glow Spotify shows at the top of a mixed
                                                // playlist. Out of Mix mode the row stays the plain Play/Shuffle pair.
                                                AnimatedContent(
                                                    targetState = isMixMode,
                                                    transitionSpec = {
                                                        (fadeIn(animationSpec = tween(220)) +
                                                            scaleIn(initialScale = 0.86f, animationSpec = tween(220))) togetherWith
                                                            (fadeOut(animationSpec = tween(180)) +
                                                            scaleOut(targetScale = 0.92f, animationSpec = tween(180)))
                                                    },
                                                    label = "mix_play_transform",
                                                ) { mixOn ->
                                                    val isThisContextActive = playerViewModel.currentContext?.navigationId == playbackContext.navigationId
                                                    val isThisPlaying = isThisContextActive && playerViewModel.isPlaying
                                                    val isThisShuffle = isThisContextActive && playerViewModel.shuffleEnabled
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                    ) {
                                                        if (mixOn) {
                                                            MixCdjPlayButton(
                                                                onClick = hapticAction(HapticKind.UI) {
                                                                    if (isThisContextActive) {
                                                                        playerViewModel.togglePlayPause()
                                                                    } else {
                                                                        playerViewModel.playPlaylist(
                                                                            tracksToDisplay,
                                                                            0,
                                                                            playbackContext
                                                                        )
                                                                    }
                                                                },
                                                            )
                                                        }
                                                        if (!mixOn) {
                                                            Button(
                                                                onClick = hapticAction(HapticKind.UI) {
                                                                    if (isThisContextActive && !isThisShuffle) {
                                                                        playerViewModel.togglePlayPause()
                                                                    } else {
                                                                        playerViewModel.playPlaylist(
                                                                            tracksToDisplay,
                                                                            0,
                                                                            playbackContext
                                                                        )
                                                                    }
                                                                },
                                                                colors = ButtonDefaults.buttonColors(
                                                                    containerColor = MaterialTheme.colorScheme.primary,
                                                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                                                ),
                                                                shapes = ButtonDefaults.shapes(),
                                                                modifier = Modifier.weight(1f).height(50.dp)
                                                            ) {
                                                                if (isThisContextActive && !isThisShuffle) {
                                                                    com.alananasss.kittytune.ui.common.PlayingBars(
                                                                        isPlaying = isThisPlaying,
                                                                        modifier = Modifier.size(18.dp),
                                                                        color = MaterialTheme.colorScheme.onPrimary,
                                                                    )
                                                                } else {
                                                                    Icon(Icons.Default.PlayArrow, null)
                                                                }
                                                                Spacer(Modifier.width(8.dp))
                                                                Text(
                                                                    stringResource(
                                                                        when {
                                                                            isThisPlaying && !isThisShuffle -> R.string.btn_playing
                                                                            isThisContextActive && !isThisPlaying && !isThisShuffle -> R.string.btn_resume
                                                                            else -> R.string.btn_play
                                                                        }
                                                                    ),
                                                                    style = MaterialTheme.typography.titleMedium,
                                                                    fontWeight = FontWeight.Bold,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                        }
                                                        FilledTonalButton(
                                                            onClick = {
                                                                if (isThisContextActive && isThisShuffle) {
                                                                    playerViewModel.togglePlayPause()
                                                                } else {
                                                                    playerViewModel.playPlaylistShuffled(
                                                                        tracksToDisplay,
                                                                        context = playbackContext
                                                                    )
                                                                }
                                                            },
                                                            colors = ButtonDefaults.filledTonalButtonColors(
                                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                                contentColor = MaterialTheme.colorScheme.onSurface
                                                            ),
                                                            shapes = ButtonDefaults.shapes(),
                                                            modifier = Modifier.weight(1f).height(50.dp)
                                                        ) {
                                                            if (isThisContextActive && isThisShuffle) {
                                                                com.alananasss.kittytune.ui.common.PlayingBars(
                                                                    isPlaying = isThisPlaying,
                                                                    modifier = Modifier.size(18.dp),
                                                                    color = MaterialTheme.colorScheme.onSurface,
                                                                )
                                                            } else {
                                                                Icon(Icons.Default.Shuffle, null)
                                                            }
                                                            Spacer(Modifier.width(8.dp))
                                                            Text(
                                                                stringResource(
                                                                    when {
                                                                        isThisPlaying && isThisShuffle -> R.string.btn_shuffling
                                                                        isThisContextActive && !isThisPlaying && isThisShuffle -> R.string.btn_resume
                                                                        else -> R.string.btn_shuffle
                                                                    }
                                                                ),
                                                                style = MaterialTheme.typography.titleMedium,
                                                                fontWeight = FontWeight.Bold,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                }
                                                Spacer(Modifier.height(16.dp))
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.End
                                            ) {
                                                AnimatedVisibility(
                                                    visible = isSearchExpanded,
                                                    enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
                                                    exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut(),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    com.alananasss.kittytune.ui.common.AppSearchField(
                                                        query = playlistSearchQuery,
                                                        onQueryChange = { playlistSearchQuery = it },
                                                        placeholder = stringResource(playlistSearchHintRes(playlistId)),
                                                        modifier = Modifier.fillMaxWidth(),
                                                        trailingExtraContent = {
                                                            if (playlistSearchQuery.isEmpty()) {
                                                                IconButton(onClick = hapticAction(HapticKind.UI) {
                                                                    isSearchExpanded = false
                                                                }) {
                                                                    Icon(Icons.Rounded.Close, null)
                                                                }
                                                            }
                                                        },
                                                    )
                                                }

                                                AnimatedVisibility(visible = !isSearchExpanded) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        IconButton(
                                                            onClick = hapticAction(HapticKind.UI) { isSearchExpanded = true },
                                                            shapes = IconButtonDefaults.shapes(),
                                                            colors = IconButtonDefaults.iconButtonColors(
                                                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        ) {
                                                            Icon(Icons.Default.Search, "Search")
                                                        }
                                                        if (playlistId == "downloads") {
                                                            Spacer(Modifier.width(12.dp))
                                                            DownloadsFilterButton(showDownloadsFilter, downloadsFilter, onToggle = { showDownloadsFilter = !showDownloadsFilter }, iconSize = 24.dp)
                                                        }
                                                        if (vibeChoices.isNotEmpty()) {
                                                            Spacer(Modifier.width(12.dp))
                                                            LikesVibeButton(showVibes, selectedChoice, onToggle = { showVibes = !showVibes }, iconSize = 24.dp)
                                                        }
                                                        Spacer(Modifier.width(12.dp))
                                                        IconButton(
                                                            onClick = hapticAction(HapticKind.UI) { showPlaylistSortSheet = true },
                                                            shapes = IconButtonDefaults.shapes(),
                                                            colors = IconButtonDefaults.iconButtonColors(
                                                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        ) {
                                                            Icon(Icons.Rounded.Sort, "Sort")
                                                        }
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.height(16.dp))
                                        }

                                        if (playlistId == "downloads") {
                                            item(key = "downloads_filter") {
                                                DownloadsFilterPanel(showDownloadsFilter, downloadsFilter, downloads.counts, chooseDownloadsFilter, Modifier.padding(horizontal = 16.dp))
                                            }
                                            if (downloads.state == DownloadsState.NOTHING_OF_KIND) {
                                                item(key = "downloads_nothing") {
                                                    DownloadsFilteredNote(downloadsFilter, nothing = true, onClear = { chooseDownloadsFilter(DownloadsFilter.ALL) })
                                                }
                                            }
                                        }
                                        if (vibeChoices.isNotEmpty()) {
                                            item(key = "likes_vibes") {
                                                LikesVibePanel(showVibes, vibeChoices, selectedVibeId, { selectedVibeId = it }, Modifier.padding(horizontal = 16.dp))
                                            }
                                        }

                                        if (if (playlistId == "downloads") downloads.state == DownloadsState.NO_RESULTS else tracksToDisplay.isEmpty() && (playlistSearchQuery.isNotEmpty() || selectedVibeId != null)) {
                                            item {
                                                EmptyPlaylistView(
                                                    playlistId = playlistId,
                                                    isUserCreated = isUserCreated,
                                                    isEmptySearch = true
                                                )
                                            }
                                        }
                                    }

                                    if (playlistId == "downloads" && downloads.showLikes) {
                                        item(key = "downloaded_likes") {
                                            DownloadedLikesRow(
                                                pluralStringResource(R.plurals.playlist_num_tracks, downloadedLikes, downloadedLikes),
                                                { onNavigate("likes") },
                                                Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp),
                                            )
                                        }
                                    }
                                    // Folded to four only on the plain page: a filter or a search shows all it finds.
                                    val foldsPlaylists = downloads.playlists.size > 4 && downloadsFilter == DownloadsFilter.ALL && playlistSearchQuery.isBlank()
                                    if (playlistId == "downloads" && downloads.playlists.isNotEmpty()) {
                                        item {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = com.alananasss.kittytune.core.str(if (downloadsFilter == DownloadsFilter.ALL) "lib_playlists" else downloadsFilter.label),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (foldsPlaylists) {
                                                    TextButton(onClick = hapticAction(HapticKind.UI) { onNavigate("downloaded_playlists") }) {
                                                        Text(
                                                            stringResource(R.string.btn_see_all),
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        val displayList =
                                            if (foldsPlaylists) downloads.playlists.take(4) else downloads.playlists
                                        val chunkedPlaylists = displayList.chunked(2)

                                        items(chunkedPlaylists.size) { index ->
                                            val rowPlaylists = chunkedPlaylists[index]

                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                                            ) {
                                                for (playlist in rowPlaylists) {
                                                    Box(modifier = Modifier.weight(1f)) {
                                                        PlaylistSquareCard(playlist = playlist, onOptions = { playerViewModel.showPlaylistOptions(playlist) }) {
                                                            val id =
                                                                if (playlist.id < 0) "local_playlist:${playlist.id}" else playlist.id.toString()
                                                            onNavigate("downloaded_section:$id")
                                                        }
                                                    }
                                                }
                                                if (rowPlaylists.size == 1) {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }

                                        if (tracksToDisplay.isNotEmpty()) {
                                            item {
                                                Text(
                                                    text = stringResource(R.string.profile_tracks),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
                                                )
                                            }
                                        }
                                    }

                                    itemsIndexed(items = tracksToDisplay, key = { _, t -> t.id }) { index, track ->
                                        if (index >= tracksToDisplay.size - 5 && playlistId.startsWith("yt_radio:")) {
                                            LaunchedEffect(Unit) {
                                                youtubeRadioViewModel.loadMore()
                                            }
                                        }

                                        // Mix mode badge: [124 BPM • 8A], coloured by the harmonic
                                        // fit of the row's key against the track playing now. The
                                        // per-row flow also warms the analysis cache the smart sort
                                        // reads, so by the time it runs the profiles are mostly there.
                                        val mixProfile = if (isMixMode) {
                                            remember(context, track) {
                                                com.alananasss.kittytune.data.mix.MixPlaylistAnalyzer.profileFlow(context, track)
                                            }.collectAsState(initial = null).value
                                        } else null
                                        val mixBadge = mixProfile?.let { profile ->
                                            MixBadgeUi(
                                                bpm = profile.bpm,
                                                camelot = profile.camelot,
                                                fit = com.alananasss.kittytune.data.mix.MixPlaylistAnalyzer.keyFit(
                                                    profile.camelot, mixReferenceKey,
                                                ),
                                                durationMs = track.actualDurationMs,
                                            )
                                        }

                                        val progress = downloadProgress[track.id]
                                        val isDownloading = progress != null
                                        val isDownloaded = remember(track.id, downloadedIds) {
                                            downloadedIds.contains(track.id)
                                        }

                                        val isCanReorder = isCanReorderGlobal
                                        val canRemoveTrack = isUserCreated || isDownloadedView || playlistId == "downloads" || playlistId == "likes"
                                        val isSwipeEnabled = isSwipeRemovalEnabled && canRemoveTrack

                                        val contextId = when {
                                            isUserCreated || isDownloadedView -> stableId
                                            playlistId == "downloads" -> -2L
                                            playlistId == "likes" -> -1L
                                            else -> null
                                        }

                                        val onRemoveAction: () -> Unit = {
                                            if (isTrackRemovalAllowed) {
                                                when {
                                                    playlistId == "likes" -> {
                                                        LikeRepository.removeLike(track.id)
                                                    }
                                                    playlistId == "downloads" -> {
                                                        tracks.removeAll { it.id == track.id }
                                                        DownloadManager.deleteTrack(track.id)
                                                    }
                                                    else -> {
                                                        removedFrom[track.id] = tracks.map { it.id }
                                                        tracks.removeAll { it.id == track.id }
                                                        playerViewModel.removeFromPlaylist(
                                                            playlistId = stableId,
                                                            track = track,
                                                            syncToCloud = isUserCreated && !isDownloadedView && currentIdLong > 0
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (isCanReorder) {
                                            ReorderableItem(
                                                state = reorderableState,
                                                key = track.id
                                            ) { isDragging ->
                                                val elevation by animateDpAsState(
                                                    if (isDragging) 8.dp else 0.dp,
                                                    label = "elevation"
                                                )
                                                val scale by animateFloatAsState(
                                                    if (isDragging) 1.02f else 1f,
                                                    label = "scale"
                                                )
                                                val backgroundColor =
                                                    if (isDragging) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent

                                                val gripHandleModifier = Modifier.draggableHandle(
                                                    onDragStarted = {
                                                        view.performAppHaptic(HapticFeedbackConstants.LONG_PRESS)
                                                    },
                                                    onDragStopped = {
                                                        view.performAppHaptic(HapticFeedbackConstants.GESTURE_END)
                                                    }
                                                )

                                                val itemContent = @Composable {
                                                    TrackListItem(
                                                        track = track,
                                                        currentlyPlayingTrack = playerViewModel.uiCurrentTrack,
                                                        index = index,
                                                        isDownloading = isDownloading,
                                                        isDownloaded = isDownloaded,
                                                        downloadProgress = progress ?: 0,
                                                        showVerifiedBadge = false,
                                                        showLikeIndicator = playlistId != "likes",
                                                        horizontalPadding = 0.dp,
                                                        mixBadge = mixBadge,
                                                        swipePlayNextEnabled = false,
                                                        // animateItem() is not needed here: ReorderableItem itself
                                                        // animates the placement of non-dragged rows —
                                                        // applying it twice conflicted with the drag offset.
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .then(
                                                                if (isDragging) {
                                                                    Modifier
                                                                        .clip(RoundedCornerShape(16.dp))
                                                                        .background(backgroundColor)
                                                                } else {
                                                                    Modifier
                                                                }
                                                            )
                                                            .graphicsLayer {
                                                                scaleX = scale
                                                                scaleY = scale
                                                                shadowElevation = elevation.toPx()
                                                            },
                                                        handleModifier = gripHandleModifier,
                                                        onClick = hapticAction(HapticKind.UI) {
                                                            if (!isDragging) {
                                                                if (playlistSearchQuery.isNotBlank()) {
                                                                    playerViewModel.playPlaylist(
                                                                        listOf(track) + rawTracks.filter { it.id != track.id },
                                                                        0,
                                                                        playbackContext
                                                                    )
                                                                } else {
                                                                    playerViewModel.playPlaylist(
                                                                        tracksToDisplay,
                                                                        index,
                                                                        playbackContext
                                                                    )
                                                                }
                                                            }
                                                        },
                                                        onOptionClick = hapticAction(HapticKind.UI) {
                                                            playerViewModel.showTrackOptions(track, contextId)
                                                        }
                                                    )
                                                }

                                                if (trackSwipeAction == TrackSwipeAction.PLAY_NEXT) {
                                                    SwipeToPlayNextItem(
                                                        key = track.id,
                                                        enabled = !isDragging,
                                                        endEdgeIgnoreWidth = 104.dp,
                                                        onPlayNext = { playerViewModel.insertNext(listOf(track)) },
                                                        shape = RoundedCornerShape(16.dp),
                                                        horizontalPadding = 8.dp
                                                    ) {
                                                        itemContent()
                                                    }
                                                } else {
                                                    SwipeToDeleteItem(
                                                        key = track.id,
                                                        enabled = isSwipeEnabled && !isDragging,
                                                        clipContent = !isDragging,
                                                        endZoneIgnoreWidth = 104.dp,
                                                        onDelete = onRemoveAction,
                                                        shape = RoundedCornerShape(16.dp),
                                                        horizontalPadding = 8.dp
                                                    ) {
                                                        itemContent()
                                                    }
                                                }
                                            }
                                        } else {
                                            val itemContent = @Composable {
                                                TrackListItem(
                                                    track = track,
                                                    currentlyPlayingTrack = playerViewModel.uiCurrentTrack,
                                                    index = index,
                                                    isDownloading = isDownloading,
                                                    isDownloaded = isDownloaded,
                                                    downloadProgress = progress ?: 0,
                                                    showVerifiedBadge = false,
                                                    showLikeIndicator = playlistId != "likes",
                                                    horizontalPadding = 0.dp,
                                                    mixBadge = mixBadge,
                                                    swipePlayNextEnabled = false,
                                                    modifier = Modifier.animateItem(),
                                                    onClick = hapticAction(HapticKind.UI) {
                                                        if (playlistSearchQuery.isNotBlank()) {
                                                            playerViewModel.playPlaylist(
                                                                listOf(track) + rawTracks.filter { it.id != track.id },
                                                                0,
                                                                playbackContext
                                                            )
                                                        } else {
                                                            playerViewModel.playPlaylist(
                                                                tracksToDisplay,
                                                                index,
                                                                playbackContext
                                                            )
                                                        }
                                                    },
                                                    onOptionClick = hapticAction(HapticKind.UI) {
                                                        playerViewModel.showTrackOptions(track, contextId)
                                                    }
                                                )
                                            }

                                            if (trackSwipeAction == TrackSwipeAction.PLAY_NEXT) {
                                                SwipeToPlayNextItem(
                                                    key = track.id,
                                                    enabled = true,
                                                    endEdgeIgnoreWidth = 56.dp,
                                                    onPlayNext = { playerViewModel.insertNext(listOf(track)) },
                                                    shape = RoundedCornerShape(16.dp),
                                                    horizontalPadding = 8.dp
                                                ) {
                                                    itemContent()
                                                }
                                            } else {
                                                SwipeToDeleteItem(
                                                    key = track.id,
                                                    enabled = isSwipeEnabled,
                                                    clipContent = true,
                                                    endZoneIgnoreWidth = 56.dp,
                                                    onDelete = onRemoveAction,
                                                    shape = RoundedCornerShape(16.dp),
                                                    horizontalPadding = 8.dp
                                                ) {
                                                    itemContent()
                                                }
                                            }
                                        }

                                        // The inline transition connector: the compact preset
                                        // plate on the guide line between rows N and N+1.
                                        // Tapping it opens the full-screen transition editor
                                        // for exactly this pair, preloaded with its saved plan.
                                        if (isMixMode && index < tracksToDisplay.lastIndex) {
                                            val nextTrack = tracksToDisplay[index + 1]
                                            MixTransitionConnector(
                                                plan = TransitionStore.loadAny(context, playlistId, track.id, nextTrack.id)
                                                    ?: TransitionPlan(),
                                                modifier = Modifier.animateItem(),
                                                onClick = hapticAction(HapticKind.LIGHT) {
                                                    transitionEditor = track to nextTrack
                                                },
                                            )
                                        }
                                    }
                                    if (playlistId == "downloads" && downloadsFilter != DownloadsFilter.ALL && downloads.state == DownloadsState.CONTENT) {
                                        item(key = "downloads_filtered") {
                                            DownloadsFilteredNote(downloadsFilter, nothing = false, onClear = { chooseDownloadsFilter(DownloadsFilter.ALL) })
                                        }
                                    }
                                    if (isUserCreated && !isLocalPlaylist && !isAlbum && !isDownloadedView && currentIdLong > 0 &&
                                        playlistSearchQuery.isBlank() && tracksToDisplay.isNotEmpty() && playerViewModel.currentUserId != 0L
                                    ) {
                                        item(key = "playlist_suggestions") {
                                            PlaylistSuggestionsSection(
                                                suggestions,
                                                inPlaylist = rawTracks,
                                                onPlay = { tracks, index -> playerViewModel.playPlaylist(tracks, index) },
                                                onAdd = { track -> playerViewModel.addToPlaylist(currentIdLong, track, playlistTitle) },
                                            )
                                        }
                                    }
                                    if (playlistId.startsWith("yt_radio:") && youtubeRadioViewModel.isLoadingMore) {
                                        item {
                                            Box(
                                                Modifier.fillMaxWidth().padding(16.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                LoadingIndicator(color = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        TopAppBar(
                            title = {},
                            navigationIcon = {
                                IconButton(
                                    onClick = hapticAction(HapticKind.LIGHT, onBackClick),
                                    shapes = IconButtonDefaults.shapes(),
                                    colors = IconButtonDefaults.iconButtonColors(
                                        containerColor = Color.Black.copy(alpha = 0.3f),
                                        contentColor = Color.White
                                    )
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        stringResource(R.string.btn_close),
                                        tint = Color.White
                                    )
                                }
                            },
                            actions = {
                                // The Mix Mode toggle — Spotify's mixer-sliders icon, living
                                // strictly left of the overflow button. On: Spotify green with
                                // a badge dot; off: the bar's neutral white. Toggling shows or
                                // hides the BPM/Camelot badges and the inline transition
                                // connectors across the list.
                                //
                                // Gated to the user's OWN created playlists: likes, stations,
                                // radios, charts and every other foreign list never see the
                                // mixer — the transitions only make sense on a playlist the
                                // user curates themselves.
                                if (isUserCreated) {
                                    IconButton(
                                        onClick = hapticAction(HapticKind.MEDIUM) {
                                            com.alananasss.kittytune.data.mix.MixModePref.set(!isMixMode)
                                        },
                                        shapes = IconButtonDefaults.shapes(),
                                        colors = IconButtonDefaults.iconButtonColors(
                                            containerColor = Color.Black.copy(alpha = 0.3f),
                                            contentColor = if (isMixMode) TransitionPlayheadColor else Color.White
                                        )
                                    ) {
                                        Box {
                                            Icon(
                                                Icons.Rounded.Tune,
                                                stringResource(if (isMixMode) R.string.mix_mode_disable else R.string.mix_mode_enable),
                                                tint = if (isMixMode) TransitionPlayheadColor else Color.White
                                            )
                                            if (isMixMode) {
                                                // The active badge dot pinned to the icon's
                                                // top-end, the Spotify-live-marker placement.
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .size(8.dp)
                                                        .background(TransitionPlayheadColor, CircleShape)
                                                        .border(1.5.dp, Color.Black.copy(alpha = 0.35f), CircleShape)
                                                )
                                            }
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = hapticAction(HapticKind.UI) { showPlaylistOptionsSheet = true },
                                    modifier = Modifier.testTag("playlist-options-button"),
                                    shapes = IconButtonDefaults.shapes(),
                                    colors = IconButtonDefaults.iconButtonColors(
                                        containerColor = Color.Black.copy(alpha = 0.3f),
                                        contentColor = Color.White
                                    )
                                ) {
                                    Icon(
                                        Icons.Default.MoreVert,
                                        stringResource(R.string.btn_options),
                                        tint = Color.White
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                            modifier = Modifier.statusBarsPadding().padding(horizontal = 8.dp)
                        )
                    }
                }
            }

        if (showPlaylistOptionsSheet) {
            com.alananasss.kittytune.ui.common.KittyModalBottomSheet(
                onDismissRequest = { showPlaylistOptionsSheet = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                PlaylistOptionsSheet(
                    playlistId = effectiveBatchId,
                    playlistTitle = playlistTitle,
                    playlistCover = playlistCover,
                    playlistAuthorName = playlistUser?.username,
                    repostableId = currentIdLong.takeIf {
                        !isLocalPlaylist && !isYoutubeRadio && !playlistId.startsWith("station") && !playlistId.startsWith("system_playlist:") &&
                            !playlistId.startsWith("liked_by:") && playlistId != "likes" && playlistId != "downloads" &&
                            playlistUser?.id != playerViewModel.currentUserId && shareUrl.contains("soundcloud.com/")
                    },
                    defaultIcon = defaultIcon,
                    tracks = tracksToDisplay,
                    isLocal = isLocalPlaylist || playlistId == "downloads",
                    shareUrl = shareUrl,
                    shareable = if (!isLocalPlaylist && !isYoutubeRadio && !playlistId.startsWith("station") &&
                        !playlistId.startsWith("system_playlist:") && !playlistId.startsWith("liked_by:") && playlistId != "likes"
                    ) {
                        com.alananasss.kittytune.ui.share.ShareLink.shareableOfPlaylist(
                            currentIdLong, shareUrl, playlistUser?.numericId,
                            com.alananasss.kittytune.data.network.PlaylistSecretTokenStore.getForId(currentIdLong),
                            title = playlistTitle,
                            artist = playlistUser?.username,
                        )
                    } else null,
                    playerViewModel = playerViewModel,
                    isFullyDownloaded = isFullyDownloaded,
                    isDownloading = isPlaylistDownloading,
                    onDismiss = { showPlaylistOptionsSheet = false },
                    isYoutubeRadio = isYoutubeRadio,
                    playlistSharing = playlistSharing,
                    isUserOwned = isUserCreated,
                    isAlbum = isAlbum,
                    onSharingToggle = { newSharing ->
                        scope.launch {
                            try {
                                val onlinePlaylist = api.getPlaylistMobile(currentIdLong, forceRefresh = true)
                                // A list read short would go back short and delete what it missed (issue #171).
                                check(com.alananasss.kittytune.data.PlaylistTrackEdits.isComplete(onlinePlaylist.trackCount, onlinePlaylist.tracks)) {
                                    "incomplete track list for playlist $currentIdLong"
                                }
                                val request = PlaylistUpdateRequest(
                                    trackUrns = (onlinePlaylist.tracks ?: emptyList()).filter { it.id > 0 }
                                        .map { "soundcloud:tracks:${it.id}" },
                                    title = onlinePlaylist.title ?: "",
                                    description = onlinePlaylist.description ?: "",
                                    genre = onlinePlaylist.genre ?: "",
                                    tagList = onlinePlaylist.tagList ?: "",
                                    isPublic = newSharing == "public"
                                )
                                val response = api.updatePlaylist(currentIdLong, request)
                                if (!response.isSuccessful) {
                                    val errorBody = runCatching { response.errorBody()?.string() }.getOrNull()
                                    throw Exception("SoundCloud playlist update failed (${response.code()}): ${errorBody ?: response.message()}")
                                }
                                playlistSharing = newSharing
                                // Its parts follow, or a private playlist would keep the rest of its tracks public (issue #128).
                                DownloadManager.syncPartsWithHead(currentIdLong)
                                SoundCloudPlaylistRepository.invalidate(currentIdLong)
                                PlaylistDetailCache.invalidate(playlistId)
                                android.widget.Toast.makeText(
                                    context,
                                    context.getString(R.string.success_generic),
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            } catch (e: Exception) {
                                e.printStackTrace()
                                android.widget.Toast.makeText(
                                    context,
                                    context.getString(R.string.error_generic),
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    onDetailsClick = {
                        showPlaylistOptionsSheet = false
                        showPlaylistDetailsSheet = true
                    },
                    canRemoveTracks = isUserCreated || isDownloadedView || playlistId == "downloads" || playlistId == "likes",
                    trackRemovalMethod = trackRemovalMethod,
                    onTrackRemovalClick = {
                        showPlaylistOptionsSheet = false
                        showTrackRemovalDialog = true
                    },
                    onDeleteClick = {
                        showPlaylistOptionsSheet = false
                        showDeleteDialog = true
                    },
                    onLinkedPlaylistsClick = {
                        showPlaylistOptionsSheet = false
                        showLinkedPlaylists = true
                    },
                )
            }
        }

        if (showLinkedPlaylists) {
            LinkedPlaylistsDialog(
                headId = stableId,
                headTitle = playlistTitle,
                onDismiss = { showLinkedPlaylists = false },
                onChanged = { linkRevision++ },
            )
        }

        if (showTrackRemovalDialog) {
            com.alananasss.kittytune.ui.common.TrackRemovalMethodDialog(
                selectedMethod = trackRemovalMethod,
                onMethodSelected = { method ->
                    prefs.setTrackRemovalMethod(method)
                    showTrackRemovalDialog = false
                },
                onDismissRequest = { showTrackRemovalDialog = false }
            )
        }

        if (showPlaylistDetailsSheet) {
            com.alananasss.kittytune.ui.common.KittyModalBottomSheet(
                onDismissRequest = { showPlaylistDetailsSheet = false },
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                PlaylistDetailsSheet(
                    playlistId = when {
                        playlistId.startsWith("system_playlist:") || playlistId.startsWith("soundcloud:system-playlists:") || playlistId.startsWith("spotify:") || playlistId.startsWith("spotify_") -> playlistId
                        currentIdLong > 0L -> currentIdLong.toString()
                        else -> playlistId
                    },
                    onDismiss = { showPlaylistDetailsSheet = false },
                    onViewAll = { tabIndex ->
                        showPlaylistDetailsSheet = false
                        onNavigate("playlist_fans/$currentIdLong?tab=$tabIndex")
                    },
                    onNavigate = onNavigate,
                    onMentionClick = { username ->
                        haptics.perform(HapticKind.LIGHT)
                        showPlaylistDetailsSheet = false
                        playerViewModel.resolveAndNavigateToArtist(username)
                    },
                    initialDurationMs = totalDurationMs
                )
            }
        }

        // The full-screen transition editor, one per tapped connector. Its Save stores the
        // plan per pair (via TransitionStore, under EVERY route key the pair can be played
        // from) and Cancel simply removes the overlay.
        transitionEditor?.let { (trackA, trackB) ->
            DisposableEffect(Unit) {
                playerViewModel.isTransitionEditorActive = true
                onDispose {
                    playerViewModel.isTransitionEditorActive = false
                }
            }
            EditTransitionScreen(
                trackA = trackA,
                trackB = trackB,
                initialPlan = TransitionStore.loadAny(context, playlistId, trackA.id, trackB.id)
                    ?: TransitionPlan(),
                playlistKey = playlistId,
                onSave = { savedPlan ->
                    TransitionStore.saveAll(
                        context = context,
                        playlistKey = playlistId,
                        numericPlaylistId = currentIdLong,
                        fromId = trackA.id,
                        toId = trackB.id,
                        plan = savedPlan,
                    )
                    Toast.makeText(context, R.string.transition_saved, Toast.LENGTH_SHORT).show()
                },
                onDismiss = { transitionEditor = null },
            )
        }
    }
}

@Composable
fun PlaylistSquareCard(playlist: Playlist, onOptions: (() -> Unit)? = null, onClick: () -> Unit) {
    val press = if (onOptions == null) Modifier.hapticClickable { onClick() }
    else Modifier.hapticCombinedClickable(onLongClick = onOptions, onClick = onClick)
    Column(modifier = Modifier.fillMaxWidth().then(press)) {
        AsyncImage(
            model = playlist.fullResArtwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = playlist.title ?: stringResource(R.string.generic_title),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.SemiBold
        )
        val typeLabel = stringResource(
            when (playlist.downloadsKind()) {
                DownloadsFilter.ALBUMS -> R.string.release_kind_album
                DownloadsFilter.STATIONS -> R.string.lib_stations
                else -> R.string.search_kind_playlist
            }
        )
        val trackCount = playlist.trackCount
        val subtitle = when {
            trackCount != null && trackCount > 0 -> "$typeLabel • ${pluralStringResource(R.plurals.playlist_num_tracks, trackCount, trackCount)}"
            !playlist.user?.username.isNullOrBlank() -> "$typeLabel • ${playlist.user?.username.orEmpty()}"
            else -> typeLabel
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

data class DockOptionItem(
    val icon: ImageVector,
    val text: String,
    val subtitle: String? = null,
    val tint: Color? = null,
    val onClick: () -> Unit
)

@Composable
fun PlaylistOptionsSheet(
    playlistId: Long,
    playlistTitle: String,
    playlistCover: String?,
    defaultIcon: ImageVector? = null,
    tracks: List<Track>,
    isLocal: Boolean,
    shareUrl: String,
    /** Set for SoundCloud playlists: Share then offers the short link and "show it's me". */
    shareable: com.alananasss.kittytune.data.sharing.ShareLinks.Shareable? = null,
    playerViewModel: PlayerViewModel,
    isFullyDownloaded: Boolean,
    isDownloading: Boolean,
    onDismiss: () -> Unit,
    isYoutubeRadio: Boolean = false,
    playlistSharing: String? = null,
    isUserOwned: Boolean = false,
    isAlbum: Boolean = false,
    onSharingToggle: (String) -> Unit = {},
    onDetailsClick: () -> Unit = {},
    canRemoveTracks: Boolean = false,
    trackRemovalMethod: com.alananasss.kittytune.data.local.TrackRemovalMethod = com.alananasss.kittytune.data.local.TrackRemovalMethod.SWIPE_AND_MENU,
    onTrackRemovalClick: () -> Unit = {},
    onDeleteClick: (() -> Unit)? = null,
    playlistAuthorName: String? = null,
    /** Set for the account's own SoundCloud playlists: opens the playlists linked as its parts (issue #128). */
    onLinkedPlaylistsClick: (() -> Unit)? = null,
    /** Set for someone else's playlist on SoundCloud, the only kind that can be reposted or reported. */
    repostableId: Long? = null,
) {
    val context = LocalContext.current
    val myId = playerViewModel.currentUserId
    val repostId = repostableId?.takeIf { it > 0L && myId != 0L && !isUserOwned }
    val reposted = repostId != null && isPlaylistReposted(repostId)
    val links = androidx.compose.ui.platform.LocalUriHandler.current
    var showRemoveDownloadDialog by remember { mutableStateOf(false) }
    // Read here too: the sheet opened from a playlist card is not told about the download.
    val downloadBatches by DownloadManager.batches.collectAsState()
    val downloadRunning = isDownloading || playlistId in downloadBatches
    val savedIds by DownloadManager.downloadedIds.collectAsState()
    val savedCount = remember(tracks, savedIds) { tracks.count { it.id in savedIds } }
    val savedPlaylist by remember(playlistId) { DownloadManager.isPlaylistInLibraryFlow(playlistId) }.collectAsState(initial = null)

    if (showRemoveDownloadDialog) {
        AlertDialog(
            onDismissRequest = {
                showRemoveDownloadDialog = false
                onDismiss()
            },
            title = { Text(stringResource(R.string.dialog_remove_download_title)) },
            text = { Text(stringResource(R.string.dialog_remove_download_msg)) },
            confirmButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) {
                    if (playlistId == DownloadManager.LIKES_BATCH_ID) {
                        DownloadManager.removeDownloads(tracks)
                    } else if (playlistId != 0L) {
                        DownloadManager.removePlaylistDownloads(playlistId, tracks)
                    }
                    showRemoveDownloadDialog = false
                    onDismiss()
                }) { Text(stringResource(R.string.btn_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) {
                    showRemoveDownloadDialog = false
                    onDismiss()
                }) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 24.dp).padding(horizontal = 8.dp)
        ) {
            if (!playlistCover.isNullOrEmpty()) {
                AsyncImage(
                    model = playlistCover,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = defaultIcon ?: Icons.Default.MusicNote,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = playlistTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        val primaryColor = MaterialTheme.colorScheme.primary
        val togetherCode by com.alananasss.kittytune.data.together.Together.active.collectAsState()
        val items = remember(isLocal, playlistId, isYoutubeRadio, isUserOwned, playlistSharing, onDeleteClick, isAlbum, tracks, canRemoveTracks, trackRemovalMethod, primaryColor, togetherCode, repostId, reposted) {
            mutableListOf(
                DockOptionItem(
                    Icons.Rounded.PlayArrow,
                    context.getString(R.string.btn_play)
                ) { playerViewModel.playPlaylist(tracks, 0); onDismiss() },
                DockOptionItem(
                    Icons.Default.Shuffle,
                    context.getString(R.string.btn_shuffle)
                ) { playerViewModel.playPlaylistShuffled(tracks); onDismiss() }
            ).apply {
                if (!isYoutubeRadio) {
                    // My Wave from this record or playlist: songs related to it first, then the usual wave.
                    if (tracks.isNotEmpty()) add(
                        DockOptionItem(
                            Icons.Rounded.Waves,
                            context.getString(R.string.wave_title)
                        ) { playerViewModel.startWaveFrom(tracks, playlistTitle); onDismiss() })
                    add(
                        DockOptionItem(
                            Icons.AutoMirrored.Rounded.PlaylistPlay,
                            context.getString(R.string.menu_play_next)
                        ) { playerViewModel.insertNext(tracks); onDismiss() })
                    add(
                        DockOptionItem(
                            Icons.AutoMirrored.Rounded.QueueMusic,
                            context.getString(R.string.menu_add_queue)
                        ) { playerViewModel.addToQueue(tracks); onDismiss() })
                    add(
                        DockOptionItem(
                            Icons.Default.Add,
                            context.getString(R.string.menu_add_playlist)
                        ) { playerViewModel.prepareBulkAdd(tracks); onDismiss() })
                }

                if (tracks.isNotEmpty()) {
                    togetherCode?.let { code ->
                        add(DockOptionItem(Icons.Rounded.Groups, context.getString(R.string.together_propose_playlist)) {
                            com.alananasss.kittytune.data.together.Together.proposePlaylist(code, tracks)
                            onDismiss()
                        })
                    }
                    // The snake game is not offered on an album.
                    if (!isAlbum) add(
                        DockOptionItem(
                            Icons.Rounded.SportsEsports,
                            context.getString(R.string.game_eat_playlist)
                        ) {
                            SnakeGameLauncher.launch(
                                SnakeGameRequest(
                                    title = playlistTitle,
                                    mode = SnakeGameMode.PLAYLIST,
                                    tracks = tracks,
                                )
                            )
                            onDismiss()
                        })
                }

                if (isAlbum && tracks.isNotEmpty() && !isYoutubeRadio) {
                    add(
                        DockOptionItem(
                            Icons.Rounded.Favorite,
                            context.getString(R.string.menu_like_all_songs)
                        ) {
                            // Asks first: a record often ends with a silence, a voice note or a drone
                            // that nobody means to like (desktop PR #77).
                            LikeAllPrompt.ask(tracks)
                            onDismiss()
                        })
                }

                if (playlistId != 0L && !isYoutubeRadio && playlistId != DownloadManager.LIKES_BATCH_ID) {
                    add(
                        DockOptionItem(
                        icon = Icons.Rounded.Info,
                        text = context.getString(R.string.menu_playlist_details),
                        onClick = { onDetailsClick() }
                    ))
                }
                if (!isLocal && isUserOwned) {
                    val isPrivate =
                        playlistSharing == "private" || playlistSharing == "secret" || (playlistSharing == null && playlistTitle.contains(
                            "Private",
                            ignoreCase = true
                        ))
                    val shareIcon = if (isPrivate) Icons.Rounded.Public else Icons.Rounded.Lock
                    val shareText =
                        if (isPrivate) context.getString(R.string.menu_make_public) else context.getString(R.string.menu_make_private)

                    add(
                        DockOptionItem(
                        icon = shareIcon,
                        text = shareText,
                        onClick = {
                            val newSharing = if (isPrivate) "public" else "private"
                            onSharingToggle(newSharing)
                            onDismiss()
                        }
                    ))
                }
                if (repostId != null) {
                    add(
                        DockOptionItem(
                            icon = Icons.Rounded.Repeat,
                            text = context.getString(if (reposted) R.string.menu_reposted else R.string.menu_repost),
                            tint = if (reposted) primaryColor else null,
                            onClick = { PlaylistRepost.ask(repostId, reposted); onDismiss() }
                        )
                    )
                    add(
                        DockOptionItem(
                            icon = Icons.Rounded.Flag,
                            text = context.getString(R.string.menu_report),
                            onClick = {
                                val token = com.alananasss.kittytune.data.network.PlaylistSecretTokenStore.getForId(repostId)
                                links.openUri(com.alananasss.kittytune.ui.player.reportUrl(myId, "soundcloud:playlists:$repostId", token))
                                onDismiss()
                            }
                        )
                    )
                }
                if (!isLocal && isUserOwned && playlistId > 0 && onLinkedPlaylistsClick != null) {
                    add(
                        DockOptionItem(
                            icon = Icons.Rounded.Link,
                            text = context.getString(R.string.linked_playlists_title),
                            onClick = { onLinkedPlaylistsClick() }
                        )
                    )
                }
                if (canRemoveTracks) {
                    add(
                        DockOptionItem(
                            icon = com.alananasss.kittytune.ui.common.trackRemovalMethodIcon(trackRemovalMethod),
                            text = context.getString(R.string.menu_track_removal),
                            subtitle = context.getString(trackRemovalMethod.titleRes),
                            tint = if (trackRemovalMethod != com.alananasss.kittytune.data.local.TrackRemovalMethod.SWIPE_AND_MENU) primaryColor else null,
                            onClick = { onTrackRemovalClick() }
                        )
                    )
                }
                if (onDeleteClick != null && playlistId != 0L && !isYoutubeRadio && playlistId != DownloadManager.LIKES_BATCH_ID) {
                    add(
                        DockOptionItem(
                            icon = Icons.Rounded.Delete,
                            text = context.getString(if (isUserOwned) R.string.menu_delete_playlist else R.string.dialog_delete_playlist_from_lib_title),
                            onClick = {
                                onDeleteClick()
                                onDismiss()
                            }
                        )
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 24.dp).testTag("playlist-options-grid"),
        ) {
            items(items) { item ->
                val itemTint = item.tint ?: MaterialTheme.colorScheme.onSurface
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.hapticClickable { item.onClick() }) {
                    Icon(item.icon, null, modifier = Modifier.size(32.dp), tint = itemTint)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        item.text,
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                        color = itemTint
                    )
                    if (!item.subtitle.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            item.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            color = item.tint?.copy(alpha = 0.85f) ?: MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if ((!isLocal || isFullyDownloaded) && tracks.isNotEmpty() && !isYoutubeRadio) {
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.hapticClickable {
                        if (isFullyDownloaded) {
                            showRemoveDownloadDialog = true
                        } else if (downloadRunning) {
                            DownloadManager.cancelBatch(playlistId)
                            onDismiss()
                        } else {
                            if (playlistId == DownloadManager.LIKES_BATCH_ID) {
                                DownloadPrompt.askLikes(playlistTitle, tracks)
                            } else {
                                val fakePlaylist =
                                    Playlist(playlistId, playlistTitle, playlistCover, null, tracks.size, null, null)
                                DownloadPrompt.ask(fakePlaylist, tracks)
                            }
                            onDismiss()
                        }
                    }) {
                        val icon =
                            if (isFullyDownloaded) Icons.Rounded.DownloadDone else if (downloadRunning) Icons.Rounded.Close else Icons.Rounded.Download
                        val tint =
                            if (isFullyDownloaded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        val text =
                            if (isFullyDownloaded) stringResource(R.string.btn_downloaded)
                            else if (downloadRunning) stringResource(R.string.playlist_menu_cancel_download)
                            else stringResource(R.string.btn_download)

                        Icon(icon, null, modifier = Modifier.size(32.dp), tint = tint)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text,
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                            color = tint
                        )
                    }
                }
            }

            // Picking some songs or stopping early leaves a list half saved, which can be removed as well.
            if (!isFullyDownloaded && !downloadRunning && savedCount > 0 && !isYoutubeRadio &&
                (playlistId == DownloadManager.LIKES_BATCH_ID || savedPlaylist?.isDownloaded == true)
            ) {
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.hapticClickable {
                        showRemoveDownloadDialog = true
                    }) {
                        Icon(Icons.Rounded.Delete, null, modifier = Modifier.size(32.dp), tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.playlist_menu_remove_download),
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (shareUrl.isNotEmpty()) {
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.hapticClickable {
                        com.alananasss.kittytune.ui.share.ShareLink.request(context, shareable, shareUrl)
                        onDismiss()
                    }) {
                        Icon(
                            Icons.Outlined.Share,
                            null,
                            modifier = Modifier.size(32.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.btn_share),
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                if (shareUrl.contains("soundcloud.com") && com.alananasss.kittytune.data.messages.messagingAvailable(playerViewModel.currentUserId)) {
                    item {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.hapticClickable {
                                onDismiss()
                                com.alananasss.kittytune.ui.messages.MessageShare.open(
                                    com.alananasss.kittytune.ui.messages.ShareInMessage(
                                        title = playlistTitle,
                                        subtitle = playlistAuthorName,
                                        artworkUrl = playlistCover,
                                        link = shareUrl,
                                        shareable = shareable,
                                    )
                                )
                            },
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Send,
                                null,
                                modifier = Modifier.size(32.dp),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.messages_send_in_message),
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackListItem(
    track: Track,
    currentlyPlayingTrack: Track? = null,
    index: Int,
    isDownloading: Boolean,
    isDownloaded: Boolean,
    downloadProgress: Int,
    modifier: Modifier = Modifier,
    showVerifiedBadge: Boolean = true,
    isVerifiedMatch: Boolean = false,
    showLikeIndicator: Boolean = true,
    showRank: Boolean = false,
    showPlays: Boolean = false,
    showDuration: Boolean = false,
    horizontalPadding: Dp = 8.dp,
    /** Drag gesture applied only to the reorder handle. */
    handleModifier: Modifier = Modifier,
    /** Mix-mode badge ("124 BPM • 8A"), or null to hide it. Coloured by harmonic fit. */
    mixBadge: MixBadgeUi? = null,
    swipePlayNextEnabled: Boolean = true,
    onClick: () -> Unit,
    onOptionClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val view = LocalView.current
    val blockedTrackIds by com.alananasss.kittytune.data.BlockManager.blockedTrackIdsFlow.collectAsState()
    val blockedArtistIds by com.alananasss.kittytune.data.BlockManager.blockedArtistIdsFlow.collectAsState()
    if (track.id in blockedTrackIds || (track.user?.id != null && track.user.id in blockedArtistIds)) {
        return
    }

    val isCurrent = currentlyPlayingTrack?.id == track.id
    val titleColor = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    val titleWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold

    val likedTrackIds by LikeRepository.likedTrackIds.collectAsState()
    val isTrackLiked = remember(track.id, likedTrackIds, showLikeIndicator) {
        if (showLikeIndicator) likedTrackIds.contains(track.id) else false
    }

    val socialLikers = key(track.id) {
        remember(track.id) {
            SocialProofRepository.socialLikersMap.map { it[track.id] }.distinctUntilChanged()
        }.collectAsState(initial = SocialProofRepository.getLikersForTrack(track.id)).value
    }

    LaunchedEffect(track.id) {
        if (track.id > 0 && track.source != "youtube") {
            SocialProofRepository.requestSocialProof(track.id)
        }
    }

    val useSwipePlayNext = swipePlayNextEnabled &&
        LocalTrackSwipeAction.current == TrackSwipeAction.PLAY_NEXT &&
        handleModifier == Modifier
    val onPlayNext = LocalPlayNextHandler.current

    SwipeToPlayNextItem(
        key = track.id,
        enabled = useSwipePlayNext,
        onPlayNext = { onPlayNext(track) },
        shape = RoundedCornerShape(16.dp),
        horizontalPadding = horizontalPadding,
        modifier = modifier,
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.Transparent,
            modifier = if (useSwipePlayNext) Modifier else Modifier.padding(horizontal = horizontalPadding)
        ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(88.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Keep the track body and drag handle as siblings so a touch on the handle
            // never reaches the body's long-press detector.
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .combinedClickable(
                        onClick = {
                            view.performAppHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                            onClick()
                        },
                        onLongClick = {
                            view.performAppHaptic(HapticFeedbackConstants.LONG_PRESS)
                            (onLongClick ?: onOptionClick)()
                        }
                    )
                    .padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showRank) {
                    Box(
                        modifier = Modifier.width(28.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Box(contentAlignment = Alignment.Center) {
                    val art = track.thumbnailUrl
                    val imageModel: Any = remember(art) {
                        if (art.startsWith("/")) File(art) else art
                    }
                    AsyncImage(
                        model = imageModel,
                        contentDescription = null,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .alpha(if (isDownloading) 0.3f else 1f),
                        contentScale = ContentScale.Crop
                    )
                    if (isDownloading) CircularWavyProgressIndicator(
                        progress = { downloadProgress / 100f },
                        modifier = Modifier.size(28.dp),
                        color = Color.White,
                        trackColor = Color.White.copy(alpha = 0.3f)
                    )

                    if (isCurrent && !isDownloading) {
                        Box(
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = stringResource(R.string.player_playing_now),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = track.title ?: stringResource(R.string.untitled_track),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = titleWeight,
                            color = titleColor,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (track.isGoPlus) {
                            Spacer(Modifier.width(6.dp))
                            com.alananasss.kittytune.ui.common.GoPlusBadge(compact = true)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isDownloaded && !isDownloading) {
                            Icon(
                                Icons.Rounded.DownloadDone,
                                stringResource(R.string.btn_downloaded),
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = track.displayArtist.ifBlank { stringResource(R.string.unknown_artist) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (showPlays && track.playbackCount > 0) {
                            val formattedPlays = remember(track.playbackCount) {
                                java.text.NumberFormat.getNumberInstance(java.util.Locale.getDefault())
                                    .format(track.playbackCount)
                            }
                            Text(
                                text = " • $formattedPlays",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        if (isVerifiedMatch) {
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Rounded.Verified,
                                stringResource(R.string.search_verified_track),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(12.dp)
                            )
                        } else if (showVerifiedBadge && track.user?.verified == true) {
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Rounded.Verified,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        if (showLikeIndicator && isTrackLiked) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        if (!socialLikers.isNullOrEmpty()) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(4.dp))
                            MiniSocialProofAvatars(likers = socialLikers)
                        }
                        com.alananasss.kittytune.ui.common.SaleMark(track)
                    }
                }
                // Mix-mode metadata, to the right of the title: tempo on top, the Camelot wheel
                // badge plus the track's duration underneath — the Spotify-Mix row layout.
                if (mixBadge != null) {
                    Spacer(Modifier.width(8.dp))
                    MixTrackMetaColumn(badge = mixBadge)
                } else if (showDuration && track.actualDurationMs > 0L) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = makeTimeString(track.actualDurationMs),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            if (handleModifier != Modifier) {
                Icon(
                    imageVector = Icons.Rounded.DragHandle,
                    contentDescription = stringResource(R.string.desc_move),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .size(48.dp)
                        .then(handleModifier)
                        .padding(12.dp)
                )
            }
            IconButton(
                onClick = hapticAction(HapticKind.LIGHT, onOptionClick),
                modifier = Modifier.size(48.dp),
                shapes = IconButtonDefaults.shapes()
            ) {
                Icon(
                    Icons.Default.MoreVert,
                    stringResource(R.string.btn_options),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
        }
    }
    }
}

// ---------------------------------------------------------------------------
// Playlist Mix UI pieces
// ---------------------------------------------------------------------------

/**
 * The Mix mode's play control: the Pioneer-CDJ-style round button — a green disc inside a
 * double rim with a soft glow, the look Spotify puts at the top of a mixed playlist in place
 * of the plain wide Play pill. Same action, deck-machine dress.
 */
@Composable
private fun MixCdjPlayButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(62.dp)
            .hapticClickable(kind = HapticKind.UI, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // The soft glow behind the rims.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                TransitionPlayheadColor.copy(alpha = 0.30f),
                                Color.Transparent,
                            ),
                            radius = size.maxDimension,
                        ),
                        radius = size.maxDimension,
                    )
                },
        )
        // Outer rim — thin, dimmer.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .border(1.dp, TransitionPlayheadColor.copy(alpha = 0.45f), CircleShape),
        )
        // Middle rim — the CDJ's second ring.
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .border(1.5.dp, TransitionPlayheadColor.copy(alpha = 0.85f), CircleShape),
        )
        // The platter: the green disc with the play arrow.
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(TransitionPlayheadColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.PlayArrow,
                contentDescription = stringResource(R.string.btn_play),
                tint = Color.White,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

/**
 * The inline transition connector between rows N and N+1 in Mix mode: a 2dp `surfaceVariant`
 * guide line with a compact rounded plate on it — the preset's icon beside its name and a
 * chevron (`Auto ›`, `Blend ›`, `Custom ›`). Tapping opens the transition editor for the pair.
 */
@Composable
private fun MixTransitionConnector(
    plan: TransitionPlan,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .padding(top = 2.dp, bottom = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        // The guide line the two rows hang from.
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        // The connector plate — an oval chip with a 12dp corner radius.
        val showIcon = plan.preset in CONNECTOR_ICON_PRESETS
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .height(32.dp)
                .hapticClickable(kind = HapticKind.LIGHT, onClick = onClick),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 12.dp),
            ) {
                if (showIcon) {
                    Icon(
                        imageVector = transitionPresetIcon(plan.preset),
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                    )
                }
                Text(
                    text = transitionPresetTitle(plan.preset) + " ›",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Presets that draw their icon on the connector plate: ✦ Auto, ⚡ Slam, sliders Custom, ↔ Blend. */
private val CONNECTOR_ICON_PRESETS = setOf(
    TransitionPreset.AUTO,
    TransitionPreset.SLAM,
    TransitionPreset.CUSTOM,
    TransitionPreset.BLEND,
)

/**
 * The Mix-mode metadata column for a track row: tempo on the first line in the muted colour,
 * then the Camelot badge in its wheel colour beside the track's duration.
 */
@Composable
private fun MixTrackMetaColumn(
    badge: MixBadgeUi,
    modifier: Modifier = Modifier,
) {
    Column(horizontalAlignment = Alignment.End, modifier = modifier) {
        Text(
            text = if (badge.bpm > 0) stringResource(R.string.mix_badge_bpm_only, badge.bpm) else "",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Spacer(Modifier.height(3.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            badge.camelot?.let { CamelotKeyBadge(code = it) }
            badge.durationMs?.takeIf { it > 0 }?.let {
                Text(
                    text = makeTimeString(it),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun EmptyPlaylistView(
    playlistId: String,
    isUserCreated: Boolean,
    isEmptySearch: Boolean = false,
    isNotFound: Boolean = false,
    onBackClick: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
) {
    val (kaomoji, title, subtitle) = when {
        isNotFound -> Triple(
            "( ╥ω╥ )",
            stringResource(R.string.yearly_playback_playlist_404_title),
            stringResource(R.string.yearly_playback_playlist_404_desc)
        )

        isEmptySearch -> Triple(
            stringResource(R.string.empty_playlist_search_kaomoji),
            stringResource(R.string.empty_playlist_search_title),
            stringResource(R.string.empty_playlist_search_subtitle)
        )

        playlistId == "downloads" -> Triple(
            stringResource(R.string.empty_downloads_kaomoji),
            stringResource(R.string.empty_downloads_title),
            stringResource(R.string.empty_downloads_subtitle)
        )

        isUserCreated -> Triple(
            stringResource(R.string.empty_user_playlist_kaomoji),
            stringResource(R.string.empty_user_playlist_title),
            stringResource(R.string.empty_user_playlist_subtitle)
        )

        else -> Triple(
            stringResource(R.string.empty_playlist_generic_kaomoji),
            stringResource(R.string.empty_playlist_generic),
            ""
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(48.dp))

        Text(
            text = kaomoji,
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
            modifier = Modifier.padding(bottom = 16.dp)
        )

        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        if (subtitle.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        if (isNotFound) {
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = hapticAction(HapticKind.LIGHT, onBackClick),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(text = stringResource(R.string.btn_close))
            }
        } else if (playlistId == "downloads" && !isEmptySearch) {
            Spacer(Modifier.height(24.dp))
            Button(onClick = hapticAction(HapticKind.LIGHT, onOpenLibrary), shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.downloads_go_library))
            }
        }

        Spacer(Modifier.height(48.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadedPlaylistsScreen(
    onBackClick: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.getDatabase(context).downloadDao() }
    val downloadedPlaylists = remember { mutableStateListOf<Playlist>() }
    val windowSizeInfo = com.alananasss.kittytune.ui.common.rememberWindowSizeInfo()

    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val mapped = db.downloadedPlaylistSummaries().map { it.asPlaylist() }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                downloadedPlaylists.clear()
                downloadedPlaylists.addAll(mapped)
            }
        }
    }

    Scaffold(
        topBar = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = if (windowSizeInfo.isTablet) Modifier.widthIn(max = 840.dp).fillMaxWidth() else Modifier.fillMaxWidth()
                ) {
                    TopAppBar(
                        title = { Text(stringResource(R.string.lib_playlists), fontWeight = FontWeight.Bold) },
                        navigationIcon = {
                            FilledTonalIconButton(
                                onClick = hapticAction(HapticKind.LIGHT, onBackClick),
                                shapes = IconButtonDefaults.shapes(),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.btn_back))
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { inner ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 160.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (windowSizeInfo.isTablet) Modifier.widthIn(max = 840.dp) else Modifier)
                    .padding(inner)
                    .padding(bottom = 180.dp)
            ) {
                items(downloadedPlaylists) { playlist ->
                    PlaylistSquareCard(playlist = playlist) {
                        val id = if (playlist.id < 0) "local_playlist:${playlist.id}" else playlist.id.toString()
                        onNavigate("downloaded_section:$id")
                    }
                }
            }
        }
    }
}

/** Contextual search hint resource for [PlaylistDetailScreen] (#47): Liked Tracks uses its own label. */
internal fun playlistSearchHintRes(playlistId: String): Int =
    when (playlistId) {
        "likes" -> R.string.search_liked_tracks_hint
        "downloads" -> R.string.downloads_search_hint
        else -> R.string.search_playlist_hint
    }

/** What the pages that are not the downloads see of them. */
private val NO_DOWNLOADS = DownloadsView(emptyList(), emptyList(), false, DownloadsState.EMPTY, emptyMap())

private fun com.alananasss.kittytune.data.local.DownloadedPlaylistSummary.asPlaylist() = Playlist(
    id = id,
    title = title,
    artworkUrl = localCoverPath ?: artworkUrl.ifEmpty { firstArt.orEmpty() },
    calculatedArtworkUrl = localCoverPath,
    trackCount = downloadedCount,
    user = User(0, artist, null),
    tracks = null,
    isAlbum = isAlbum,
    permalinkUrl = permalinkUrl,
)
