package com.alananasss.kittytune.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.text.font.FontWeight
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import com.alananasss.kittytune.data.local.MiniPlayerSwipeAction
import com.alananasss.kittytune.ui.player.pixel.miniPlayerDismissHorizontalGesture
import com.alananasss.kittytune.ui.player.pixel.rememberMiniPlayerDismissGestureHandler
import kotlin.math.abs
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import coil.compose.AsyncImage
import com.alananasss.kittytune.data.AchievementManager
import com.alananasss.kittytune.data.discord.DiscordBrowsingPresence
import com.alananasss.kittytune.data.discord.DiscordPresenceOption
import com.alananasss.kittytune.data.discord.discordBrowsingPage
import com.alananasss.kittytune.data.SessionManager
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.local.StartDestination
import com.alananasss.kittytune.ui.profile.WrappedHubScreen
import com.alananasss.kittytune.ui.profile.AllReleasesScreen
import com.alananasss.kittytune.ui.profile.openArtistRelease
import com.alananasss.kittytune.ui.profile.rememberVisibleArtistReleases
import com.alananasss.kittytune.ui.profile.showArtistReleaseOptions
import com.alananasss.kittytune.ui.common.AchievementNotification
import com.alananasss.kittytune.ui.common.AchievementNotificationManager
import com.alananasss.kittytune.ui.common.AchievementPopup
import com.alananasss.kittytune.ui.common.UltimateCompletionOverlay
import com.alananasss.kittytune.ui.home.*
import com.alananasss.kittytune.ui.library.LibraryScreen
import com.alananasss.kittytune.ui.library.PlaylistDetailScreen
import com.alananasss.kittytune.ui.library.PlaylistFansScreen
import com.alananasss.kittytune.ui.login.LoginScreen
import com.alananasss.kittytune.ui.login.WelcomeScreen
import com.alananasss.kittytune.data.UpdateManager
import com.alananasss.kittytune.data.UpdateStatus
import com.alananasss.kittytune.ui.common.UpdateScreen
import com.alananasss.kittytune.R

import com.alananasss.kittytune.ui.navigation.Screen
import com.alananasss.kittytune.ui.navigation.clippedComposable
import com.alananasss.kittytune.ui.navigation.AyuBackGestureBridge
import com.alananasss.kittytune.ui.navigation.AyuBackState
import com.alananasss.kittytune.ui.navigation.LocalAyuBackState
import com.alananasss.kittytune.ui.player.*
import com.alananasss.kittytune.ui.profile.integrations.*
import com.alananasss.kittytune.ui.player.lyrics.LyricsScreen
import com.alananasss.kittytune.ui.profile.*
import com.alananasss.kittytune.ui.profile.integrations.*
import com.alananasss.kittytune.ui.musicimport.*
import com.alananasss.kittytune.ui.recognition.RecognitionScreen
import com.alananasss.kittytune.ui.track.TrackDetailScreen
import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
import com.alananasss.kittytune.ui.navigation.KittyUnifiedBottomBar
import com.alananasss.kittytune.ui.navigation.KittyNavigationRail
import com.alananasss.kittytune.ui.navigation.KittyTab
import com.alananasss.kittytune.ui.modifiers.progressiveBlur
import com.alananasss.kittytune.ui.modifiers.BlurDirection
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import com.alananasss.kittytune.utils.Config
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.alananasss.kittytune.data.network.fetchTrackByIdMobile

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * How long `AnimatedContent` must keep the popped destination composed. AyuGram's commit animation
 * runs for 375ms ([com.alananasss.kittytune.ui.navigation.AyuBack.POST_COMMIT_DURATION_MS]).
 * 450ms = 375ms + ~1 frame startup delay + rendering jitter headroom on slow devices.
 * The closing screen must stay composed for the *entire* animation; if `AnimatedContent` disposes
 * it early, the dismissed screen flashes back on top of the revealed one for the remaining frames.
 */
private const val AYU_BACK_KEEP_ALIVE_MS = 450

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun MainScreen(
    shouldOpenSearch: Boolean = false,
    initialSearchQuery: String? = null,
    onSearchHandled: () -> Unit = {},
    pendingTogetherCode: String? = null,
    onTogetherHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val playerViewModel = remember { com.alananasss.kittytune.KittyTuneApp.instance.playerViewModel }
    val homeViewModel: HomeViewModel = viewModel()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val settingsBackDestination = remember(navBackStackEntry) {
        com.alananasss.kittytune.ui.profile.settingsBackDestination(
            navController.currentBackStack.value.mapNotNull { it.destination.route },
        )
    }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val isFullscreenOverlayVisible = playerViewModel.isPlayerExpanded ||
        playerViewModel.showLyricsSheet ||
        playerViewModel.showEqualizerScreen

    LaunchedEffect(isFullscreenOverlayVisible) {
        if (isFullscreenOverlayVisible) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val prefs = remember { PlayerPreferences(context) }
    val trackSwipeAction by prefs.getTrackSwipeActionFlow().collectAsState(initial = prefs.getTrackSwipeAction())

    LaunchedEffect(lifecycleOwner, navController) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                snapshotFlow {
                    val title = discordBrowsingPage(
                        navBackStackEntry?.destination?.route,
                        homeViewModel.isSearching,
                        playerViewModel.showLyricsSheet,
                        playerViewModel.showEqualizerScreen,
                    )
                    val query = if (title == R.string.nav_search && prefs.getDiscordPresenceOption(DiscordPresenceOption.SEARCH_QUERY)) {
                        homeViewModel.searchQuery
                    } else null
                    title to query
                }.collect { (title, query) -> DiscordBrowsingPresence.update(title, query) }
            } finally {
                DiscordBrowsingPresence.update(null)
            }
        }
    }

    val tokenManager = remember { TokenManager(context) }

    val bottomMenuStyle by prefs.bottomMenuStyleFlow().collectAsState(initial = prefs.getBottomMenuStyle())
    val rawBottomMenuBlurEnabled by prefs.bottomMenuBlurFlow().collectAsState(initial = prefs.getBottomMenuBlurEnabled())

    var startDestination by remember {
        mutableStateOf(
            when {
                prefs.isSetupCompleted() && (!tokenManager.getAccessToken().isNullOrEmpty() || tokenManager.isGuestMode()) -> {
                    val destPref = prefs.getStartDestination()
                    if (destPref == StartDestination.LIBRARY) Screen.Library.route else Screen.Home.route
                }
                else -> Screen.Welcome.route
            }
        )
    }
    var showProfileMenu by remember { mutableStateOf(false) }
    val allAchievementsUnlocked by AchievementManager.isAllUnlocked.collectAsState()
    var showCompletionScreen by remember { mutableStateOf(false) }
    var showPopups by remember { mutableStateOf(prefs.getAchievementPopupsEnabled()) }

    var wasInQueue by remember { mutableStateOf(false) }

    LaunchedEffect(currentDestination?.route) {
        val route = currentDestination?.route
        if (route == "expanded_queue") {
            wasInQueue = true
        } else if (wasInQueue) {
            wasInQueue = false
            playerViewModel.isPlayerExpanded = true
        }
    }

    DisposableEffect(Unit) {
        val sharedPrefs = context.getSharedPreferences("player_state", Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "achievement_popups_enabled") {
                showPopups = prefs.getAchievementPopupsEnabled()
            }
        }
        sharedPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            sharedPrefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    var currentNotification by remember { mutableStateOf<AchievementNotification?>(null) }
    var animatingNotification by remember { mutableStateOf<AchievementNotification?>(null) }

    fun navigateToAuthenticatedStart() {
        val targetRoute = if (prefs.getStartDestination() == StartDestination.LIBRARY) {
            Screen.Library.route
        } else {
            Screen.Home.route
        }

        startDestination = targetRoute
        playerViewModel.fetchUserProfile()
        homeViewModel.loadData()
        navController.navigate(targetRoute) {
            popUpTo(Screen.Welcome.route) { inclusive = true }
            launchSingleTop = true
        }
    }

    if (currentNotification != null) {
        animatingNotification = currentNotification
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (isFullscreenOverlayVisible) {
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                }
                com.alananasss.kittytune.data.sync.ConnectManager.setForeground(true)
                SessionManager.requestSessionRefresh(
                    context = context,
                    force = tokenManager.shouldRefreshAccessToken()
                )
                showPopups = prefs.getAchievementPopupsEnabled()
                AchievementManager.checkDailyStreak()
                playerViewModel.syncWithCurrentPlayback()
            } else if (event == Lifecycle.Event.ON_STOP) {
                com.alananasss.kittytune.data.sync.ConnectManager.setForeground(false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        AchievementNotificationManager.notifications.collect { notification ->
            if (showPopups || notification.iconEmoji == "🌙") {
                currentNotification = notification
                delay(5000)
                currentNotification = null
            }
        }
    }

    LaunchedEffect(Unit) {
        com.alananasss.kittytune.data.notifications.AppNotifiers.run(context) {
            playerViewModel.currentUserId
        }
    }

    LaunchedEffect(Unit) {
        SessionManager.sessionReadyEvent.collect {
            val tm = TokenManager(context)
            val route = navController.currentBackStackEntry?.destination?.route
            val recoveredLogin = !tm.isGuestMode() && !tm.getAccessToken().isNullOrEmpty()

            if (recoveredLogin && route == Screen.Welcome.route && prefs.isSetupCompleted()) {
                navigateToAuthenticatedStart()
            }
        }
    }

    LaunchedEffect(shouldOpenSearch, currentDestination) {
        if (shouldOpenSearch && currentDestination != null) {
            navController.navigate(Screen.Home.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    inclusive = true
                }
                launchSingleTop = true
            }
            homeViewModel.activateSearch()
            if (!initialSearchQuery.isNullOrBlank()) {
                homeViewModel.onSearchQueryChanged(initialSearchQuery)
            }
            onSearchHandled()
        }
    }

    var invitePromptCode by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(pendingTogetherCode, currentDestination) {
        val code = pendingTogetherCode
        if (!code.isNullOrBlank() && currentDestination != null && currentDestination.route != Screen.Welcome.route) {
            invitePromptCode = code
            onTogetherHandled()
        }
    }

    LaunchedEffect(allAchievementsUnlocked) {
        if (allAchievementsUnlocked) {
            showCompletionScreen = true
        }
    }

    LaunchedEffect(Unit) {
        delay(200)
        val hasToken = !tokenManager.getAccessToken().isNullOrEmpty()

        if (hasToken) {
            SessionManager.requestSessionRefresh(
                context = context,
                force = tokenManager.shouldRefreshAccessToken()
            )
            playerViewModel.fetchUserProfile()
            if (startDestination == Screen.Welcome.route && prefs.isSetupCompleted()) {
                navigateToAuthenticatedStart()
            }
        }
    }

    if (playerViewModel.showLyricsSheet) {
        DisposableEffect(Unit) {
            val window = context.findActivity()?.window
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
    }

    LaunchedEffect(playerViewModel.navigateToPlaylistId) {
        playerViewModel.navigateToPlaylistId?.let { requested ->
            // Asked for by the notification that started the app, this can come before there is anywhere to go from.
            navController.currentBackStackEntryFlow.first()
            // A part of a longer playlist opens as that playlist, the one the library shows (issue #128).
            val destinationId = requested.toLongOrNull()
                ?.let { com.alananasss.kittytune.data.PlaylistPartsStore.headOf(it)?.toString() } ?: requested
            playerViewModel.isPlayerExpanded = false
            when {
                destinationId == "login" -> navController.navigate(Screen.Login.route)
                destinationId == "app_icon_settings" -> navController.navigate("app_icon_settings")
                destinationId == "library_settings" -> navController.navigate("library_settings")
                destinationId == "expanded_queue" -> navController.navigate("expanded_queue")
                destinationId == "together" -> navController.navigate("together")
                destinationId.startsWith("together:") -> navController.navigate("together_room/${destinationId.removePrefix("together:")}")
                destinationId == "your_mix" || destinationId == "my_wave" || destinationId == "home" -> navController.navigate(Screen.Home.route)
                destinationId == "likes" -> navController.navigate("playlist_detail/likes")
                destinationId == "charts" -> navController.navigate("charts")
                destinationId == "alarms" -> navController.navigate("alarms") { launchSingleTop = true }
                destinationId == "history" -> navController.navigate("history")
                destinationId == "genres" -> navController.navigate("genres")
                destinationId.startsWith("spotify_artist:") -> navController.navigate("spotify_artist/${destinationId.removePrefix("spotify_artist:")}")
                destinationId.startsWith("spotify:artist:") -> navController.navigate("spotify_artist/${com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(destinationId)}")
                destinationId.startsWith("deezer:artist:") || destinationId.startsWith("deezer_artist:") ||
                    destinationId.startsWith("tidal:artist:") || destinationId.startsWith("tidal_artist:") ||
                    destinationId.startsWith("qobuz:artist:") || destinationId.startsWith("qobuz_artist:") ||
                    destinationId.startsWith("vk:artist:") || destinationId.startsWith("vk_artist:") ->
                    navController.navigate("profile/${android.net.Uri.encode(destinationId)}")
                destinationId.startsWith("spotify_radio:") || destinationId.startsWith("station_spotify:") -> navController.navigate("playlist_detail/$destinationId")
                destinationId.startsWith("profile:") -> {
                    val target = destinationId.removePrefix("profile:")
                    if (target.startsWith("spotify:artist:") || target.startsWith("spotify_artist:")) {
                        val clean = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(target)
                        navController.navigate("spotify_artist/$clean")
                    } else if (target.startsWith("deezer:artist:") || target.startsWith("tidal:artist:") || target.startsWith("qobuz:artist:") ||
                        target.startsWith("deezer_artist:") || target.startsWith("tidal_artist:") || target.startsWith("qobuz_artist:")
                    ) {
                        navController.navigate("profile/${android.net.Uri.encode(target)}")
                    } else if (target.startsWith("deezer:") || target.startsWith("tidal:") || target.startsWith("qobuz:")) {
                        navController.navigate("playlist_detail/$target")
                    } else {
                        navController.navigate("profile/${android.net.Uri.encode(target)}")
                    }
                }
                destinationId.startsWith("profile/") -> navController.navigate(destinationId)
                destinationId.startsWith("tag:") -> navController.navigate("tag/${android.net.Uri.encode(destinationId.removePrefix("tag:"))}")
                destinationId.startsWith("track_detail:") -> navController.navigate("track_detail/${destinationId.removePrefix("track_detail:")}")
                destinationId.startsWith("studio_insights/") -> navController.navigate(destinationId)
                destinationId.startsWith("edit_track:") -> navController.navigate("edit_track/${destinationId.removePrefix("edit_track:")}")
                destinationId.startsWith("playlist_detail/") -> navController.navigate(destinationId)
                else -> navController.navigate("playlist_detail/$destinationId")
            }
            playerViewModel.onNavigationHandled()
        }
    }

    BackHandler(enabled = playerViewModel.showLyricsSheet) {
        playerViewModel.showLyricsSheet = false
        playerViewModel.isSearchingLyrics = false
    }

    BackHandler(enabled = playerViewModel.showEqualizerScreen) {
        playerViewModel.showEqualizerScreen = false
    }

    val updateStatus by UpdateManager.status.collectAsState()
    val downloadProgress by UpdateManager.downloadProgress.collectAsState()
    val totalDownloadSize by UpdateManager.downloadSize.collectAsState()
    val isUpdateDownloaded by UpdateManager.isDownloaded.collectAsState()
    val releaseInfo = UpdateManager.releaseInfo

    LaunchedEffect(updateStatus) {
        if (updateStatus == UpdateStatus.READY_TO_INSTALL) {
            UpdateManager.installUpdate(context.applicationContext)
            UpdateManager.dismiss()
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val backDensity = LocalDensity.current
    val ayuBackState = remember(backDensity.density) { AyuBackState(backDensity.density) }
    LaunchedEffect(Unit) {
        playerViewModel.uiEvent.collect { message ->
            if (playerViewModel.showCommentsSheet || playerViewModel.showConfirmEmailDialog) {
                android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
            } else {
                snackbarHostState.showSnackbar(message)
            }
        }
    }
    val enablePartsLabel = stringResource(R.string.playlist_full_enable_parts_action)
    LaunchedEffect(Unit) {
        playerViewModel.playlistFullNotice.collect { message ->
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = enablePartsLabel,
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                // The same landing as a settings search result: the page scrolls to the row and it glows.
                com.alananasss.kittytune.ui.common.SettingsHighlightManager.setHighlightKey(
                    com.alananasss.kittytune.ui.profile.PLAYLIST_OVERFLOW_HIGHLIGHT_KEY
                )
                navController.navigate(com.alananasss.kittytune.ui.profile.PLAYLIST_OVERFLOW_SETTINGS_ROUTE)
            }
        }
    }

    CompositionLocalProvider(
        com.alananasss.kittytune.ui.common.LocalTrackSwipeAction provides trackSwipeAction,
        com.alananasss.kittytune.ui.common.LocalPlayNextHandler provides { track ->
            playerViewModel.insertNext(listOf(track))
        },
    ) {
        BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            // Hardware keyboard shortcuts (tablets with keyboards, Chromebooks, TV remotes).
            // Bubble phase: a focused text field consumes character keys first, so typing
            // in search is never hijacked.
            .onKeyEvent { event ->
                if (playerViewModel.uiCurrentTrack == null) return@onKeyEvent false
                val nativeEvent = event.nativeKeyEvent
                when (nativeEvent.keyCode) {
                    AndroidKeyEvent.KEYCODE_SPACE -> {
                        if (nativeEvent.action == AndroidKeyEvent.ACTION_UP && nativeEvent.repeatCount == 0) {
                            playerViewModel.togglePlayPause()
                        }
                        true
                    }
                    AndroidKeyEvent.KEYCODE_K -> {
                        if (nativeEvent.action == AndroidKeyEvent.ACTION_UP && nativeEvent.repeatCount == 0) {
                            playerViewModel.togglePlayPause()
                        }
                        true
                    }
                    AndroidKeyEvent.KEYCODE_N -> {
                        if (nativeEvent.action == AndroidKeyEvent.ACTION_UP && nativeEvent.repeatCount == 0) {
                            playerViewModel.requestSkipNext()
                        }
                        true
                    }
                    AndroidKeyEvent.KEYCODE_P -> {
                        if (nativeEvent.action == AndroidKeyEvent.ACTION_UP && nativeEvent.repeatCount == 0) {
                            playerViewModel.smartPrevious()
                        }
                        true
                    }
                    AndroidKeyEvent.KEYCODE_J -> {
                        if (nativeEvent.action == AndroidKeyEvent.ACTION_DOWN) {
                            playerViewModel.seekTo(
                                (playerViewModel.uiCurrentPosition - 10_000L).coerceAtLeast(0L)
                            )
                        }
                        true
                    }
                    AndroidKeyEvent.KEYCODE_L -> {
                        if (nativeEvent.action == AndroidKeyEvent.ACTION_DOWN) {
                            val duration = playerViewModel.uiDuration
                            val target = playerViewModel.uiCurrentPosition + 10_000L
                            playerViewModel.seekTo(
                                if (duration > 0) target.coerceAtMost(duration) else target
                            )
                        }
                        true
                    }
                    else -> false
                }
            }
    ) {
        val windowSizeInfo = rememberWindowSizeInfo(maxWidth, maxHeight)
        val isTablet by rememberUpdatedState(windowSizeInfo.isTablet)
        val showBottomUi = !playerViewModel.isPlayerExpanded && !playerViewModel.isTransitionEditorActive

        val tabletNavPlacement by prefs.tabletNavPlacementFlow().collectAsState(initial = prefs.getTabletNavPlacement())
        val showTabletLeftRail = windowSizeInfo.isTablet &&
                tabletNavPlacement == com.alananasss.kittytune.data.local.TabletNavPlacement.LEFT
        val showClassicTabletDock = windowSizeInfo.isTablet &&
                tabletNavPlacement == com.alananasss.kittytune.data.local.TabletNavPlacement.CLASSIC_DOCK
        val actualBottomMenuBlurEnabled = (bottomMenuStyle == "modern" || showClassicTabletDock) && rawBottomMenuBlurEnabled
        val tabletSidePlayerEnabled by remember(prefs) { prefs.tabletSidePlayerFlow() }
            .collectAsState(initial = prefs.getTabletSidePlayerEnabled())
        val useTabletSidePlayer = windowSizeInfo.isTablet && tabletSidePlayerEnabled
        val openMiniPlayer: () -> Unit = {
            if (useTabletSidePlayer) {
                playerViewModel.isSidePlayerOpen = true
            } else {
                playerViewModel.isPlayerExpanded = true
            }
        }
        LaunchedEffect(useTabletSidePlayer) {
            if (!useTabletSidePlayer) playerViewModel.isSidePlayerOpen = false
        }
        // One switch for both styles: ON = icons only (no text under the classic icons and
        // no expanding label next to the selected modern pill / rail item).
        val hideNavLabels by prefs.navHideLabelsFlow().collectAsState(initial = prefs.getNavHideLabels())
        val showNavLabels = !hideNavLabels

        val currentRoute = currentDestination?.route ?: startDestination
        val isFullScreenRoute = currentRoute == Screen.Login.route ||
                currentRoute.startsWith("login") ||
                currentRoute.endsWith("_login") ||
                currentRoute == Screen.Welcome.route ||
                currentRoute == "update" ||
                (windowSizeInfo.isExpandedWidth && currentRoute == "conversations") ||
                currentRoute.startsWith("chat/") ||
                currentRoute.startsWith("music_import/") ||
                currentRoute == "music_import_transfer" ||
                currentRoute == "portable_import" ||
                currentRoute == Screen.Recognition.route ||
                currentRoute == "proxy_settings" ||
                currentRoute == "zapret_settings" ||
                currentRoute == "pet_settings" ||
                currentRoute == "alarms" ||
                currentRoute == "discord_login" ||
                currentRoute == "vk_login" ||
                currentRoute == "deezer_login" ||
                currentRoute == "tidal_login" ||
                currentRoute == "qobuz_login" ||
                currentRoute == "wrapped_hub" ||
                (currentRoute.startsWith("yearly_playback") || currentRoute == "lyric_run") ||
                currentRoute.startsWith("listening_stats") ||
                currentRoute == "recaps" ||
                currentRoute.startsWith("recap/") ||
                currentRoute == "music_passport" ||
                currentRoute.startsWith("edit_profile") ||
                currentRoute == "storage" ||
                currentRoute.startsWith("storage_downloads") ||
                currentRoute == "equalizer"


        val isMiniPlayerVisible = playerViewModel.uiCurrentTrack != null && !playerViewModel.isPlayerExpanded && !isFullScreenRoute && !playerViewModel.isTransitionEditorActive
        val showTabletSidePlayer = useTabletSidePlayer && playerViewModel.isSidePlayerOpen && isMiniPlayerVisible
        val sidePanelWidth = minOf(420.dp, maxWidth * 0.45f)
        val animatedSidePanelWidth by animateDpAsState(
            targetValue = if (showTabletSidePlayer) sidePanelWidth else 0.dp,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f),
            label = "tabletSidePlayerWidth",
        )
        BackHandler(enabled = showTabletSidePlayer && !isFullscreenOverlayVisible) {
            playerViewModel.isSidePlayerOpen = false
        }

        val snackbarPadding by animateDpAsState(
            targetValue = if (isMiniPlayerVisible) 90.dp else if (playerViewModel.isPlayerExpanded) 20.dp else 16.dp,
            label = "snackbarPadding"
        )

        Scaffold(
            bottomBar = {
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { _ ->
            val allTabKeys = listOf("home", "feed", "search", "genres", "library", "queue")
            val bottomNavItemsKeys by prefs.bottomMenuItemsFlow().collectAsState(initial = prefs.getBottomMenuItems())
            val bottomNavOrder by prefs.bottomMenuOrderFlow().collectAsState(initial = prefs.getBottomMenuOrder())

            val orderedTabKeys = remember(bottomNavOrder) {
                (bottomNavOrder.filter { it in allTabKeys } +
                    allTabKeys.filter { it !in bottomNavOrder }).distinct()
            }

            val tabs = orderedTabKeys.mapNotNull { key ->
                val screen = when (key) {
                    "home" -> Screen.Home
                    "feed" -> Screen.Feed
                    "search" -> Screen.Search
                    "genres" -> Screen.Explore
                    "library" -> Screen.Library
                    "queue" -> Screen.Queue
                    else -> null
                } ?: return@mapNotNull null

                KittyTab(
                    title = stringResource(screen.titleResId),
                    icon = screen.icon ?: Icons.Rounded.Home,
                    route = screen.route,
                    visible = bottomNavItemsKeys.contains(key)
                )
            }

            val mainTabRoutes = remember(orderedTabKeys) {
                orderedTabKeys.mapNotNull { key ->
                    when (key) {
                        "home" -> Screen.Home.route
                        "feed" -> Screen.Feed.route
                        "genres" -> Screen.Explore.route
                        "library" -> Screen.Library.route
                        "queue" -> Screen.Queue.route
                        else -> null
                    }
                }.distinct()
            }
            LaunchedEffect(mainTabRoutes) {
                ayuBackState.tabRoutes = mainTabRoutes
            }

            val selectedRoute = tabs.find { tab ->
                when (tab.route) {
                    Screen.Home.route -> {
                        currentDestination?.hierarchy?.any { it.route == tab.route } == true && !homeViewModel.isSearching
                    }
                    Screen.Search.route -> {
                        currentDestination?.hierarchy?.any { it.route == Screen.Home.route } == true && homeViewModel.isSearching
                    }
                    else -> {
                        currentDestination?.hierarchy?.any { it.route == tab.route } == true
                    }
                }
            }?.route

            val fabSetting by prefs.bottomMenuFabFlow().collectAsState(initial = prefs.getBottomMenuFab())
            val onFabClick: () -> Unit = {
                val currentRoute = currentDestination?.route
                when {
                    fabSetting == "settings" -> {
                        if (currentRoute != "settings") navController.navigate("settings")
                    }
                    fabSetting == "recognition" -> {
                        if (currentRoute != "recognition") navController.navigate("recognition")
                    }
                    fabSetting == "achievements" -> {
                        if (currentRoute != "achievements") navController.navigate("achievements")
                    }
                    fabSetting == "stats" -> {
                        if (currentRoute != "listening_stats") navController.navigate("listening_stats")
                    }
                    fabSetting == "liked" -> {
                        val currentPlaylistId = navBackStackEntry?.arguments?.getString("playlistId")
                        if (currentRoute != "playlist_detail/{playlistId}" || currentPlaylistId != "likes") {
                            navController.navigate("playlist_detail/likes")
                        }
                    }
                    fabSetting == "downloads" -> {
                        val currentPlaylistId = navBackStackEntry?.arguments?.getString("playlistId")
                        if (currentRoute != "playlist_detail/{playlistId}" || currentPlaylistId != "downloads") {
                            navController.navigate("playlist_detail/downloads")
                        }
                    }
                    fabSetting == "local" -> {
                        val currentPlaylistId = navBackStackEntry?.arguments?.getString("playlistId")
                        if (currentRoute != "playlist_detail/{playlistId}" || currentPlaylistId != "local_files") {
                            navController.navigate("playlist_detail/local_files")
                        }
                    }
                    fabSetting.startsWith("playlist:") -> {
                        val id = fabSetting.removePrefix("playlist:")
                        val currentPlaylistId = navBackStackEntry?.arguments?.getString("playlistId")
                        if (currentRoute != "playlist_detail/{playlistId}" || currentPlaylistId != id) {
                            navController.navigate("playlist_detail/$id")
                        }
                    }
                    else -> showProfileMenu = true
                }
            }
            val fabIcon = when {
                fabSetting == "settings" -> Icons.Rounded.Settings
                fabSetting == "recognition" -> Icons.Rounded.GraphicEq
                fabSetting == "achievements" -> Icons.Rounded.EmojiEvents
                fabSetting == "stats" -> Icons.Rounded.BarChart
                fabSetting == "liked" -> Icons.Rounded.Favorite
                fabSetting == "downloads" -> Icons.Rounded.Download
                fabSetting == "local" -> Icons.Rounded.SdStorage
                fabSetting.startsWith("playlist:") -> Icons.AutoMirrored.Rounded.QueueMusic
                else -> Icons.Rounded.Person
            }

            val fabLabel = when {
                fabSetting == "settings" -> stringResource(R.string.pref_bottom_menu_fab_settings)
                fabSetting == "recognition" -> stringResource(R.string.pref_bottom_menu_fab_recognition)
                fabSetting == "achievements" -> stringResource(R.string.achievements_title)
                fabSetting == "stats" -> stringResource(R.string.pref_bottom_menu_fab_stats)
                fabSetting == "liked" -> stringResource(R.string.lib_liked_tracks)
                fabSetting == "downloads" -> stringResource(R.string.lib_downloads)
                fabSetting == "local" -> stringResource(R.string.lib_local_media)
                fabSetting.startsWith("playlist:") -> stringResource(R.string.pref_bottom_menu_fab_playlist)
                else -> stringResource(R.string.pref_bottom_menu_fab_profile)
            }

            val onTabSelected: (KittyTab) -> Unit = { tab ->
                if (tab.route == Screen.Search.route) {
                    val isAlreadyOnHome = currentDestination?.hierarchy?.any { it.route == Screen.Home.route } == true
                    if (!isAlreadyOnHome) {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(navController.graph.findStartDestination().id)
                            launchSingleTop = true
                        }
                    }
                    homeViewModel.activateSearch()
                } else {
                    if (tab.route == Screen.Home.route && homeViewModel.isSearching) {
                        homeViewModel.clearSearch()
                    }
                    val isSelected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                    if (!isSelected) {
                        navController.navigate(tab.route) {
                            popUpTo(navController.graph.findStartDestination().id)
                            launchSingleTop = true
                        }
                    }
                }
            }
            Row(modifier = Modifier.fillMaxSize()) {
                // The left rail renders directly (no AnimatedVisibility): on some tablets the
                // animated expand used to settle into a clipped, empty-looking strip. Direct
                // composition keeps the rail width and its icons rock solid in both orientations.
                if ((windowSizeInfo.showNavRail || showTabletLeftRail) && showBottomUi && !isFullScreenRoute) {
                    KittyNavigationRail(
                        tabs = tabs,
                        selectedRoute = selectedRoute,
                        onTabSelected = onTabSelected,
                        onFabClick = onFabClick,
                        fabIcon = fabIcon,
                        fabLabel = fabLabel,
                        playerViewModel = playerViewModel,
                        onPlayerClick = { playerViewModel.isPlayerExpanded = true },
                        style = bottomMenuStyle,
                        // The labels switch is a TABLET setting: on a phone the rail and
                        // the bottom bar always show their labels, exactly as they did
                        // before the switch existed.
                        showLabels = showNavLabels,
                        // The rail shares the EXACT window metrics MainScreen used to decide
                        // to show it: recomputing them from LocalConfiguration inside the rail
                        // could disagree with the caller on some tablets and pick the wrong
                        // branch / width. One source of truth, no mismatch.
                        windowSizeInfo = windowSizeInfo,
                        // The navigation panel is the FIRST (top) layer of the main layout:
                        // nothing may ever draw over it, which is what the tablet z-order
                        // complaint was about.
                        modifier = Modifier.zIndex(1f)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(
                            if ((windowSizeInfo.showNavRail || showTabletLeftRail) && showBottomUi && !isFullScreenRoute) {
                                Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                            } else {
                                Modifier
                            }
                        )
                ) {
                    val density = LocalDensity.current
                    val statusBarHeightPx = with(density) {
                        WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx()
                    }
                    val bottomBarHeightPx = with(density) {
                        if (windowSizeInfo.showTabletDock && !showTabletLeftRail) 130.dp.toPx() else 150.dp.toPx()
                    }

                    val closeSettings = settingsBackDestination != null && !isFullscreenOverlayVisible && !showTabletSidePlayer
                    AyuBackGestureBridge(
                        navController,
                        ayuBackState,
                        gesturesEnabled = !isFullscreenOverlayVisible && !closeSettings
                    )

                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalAyuBackState provides ayuBackState
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = startDestination,
                            modifier = Modifier
                                .fillMaxSize()
                                .focusProperties {
                                    canFocus = !isFullscreenOverlayVisible
                                }
                                .then(
                                    if (!isFullScreenRoute) {
                                        Modifier.progressiveBlur(
                                            blurRadius = 40f,
                                            height = statusBarHeightPx * 1.15f,
                                            direction = BlurDirection.TOP
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .then(
                                    if (actualBottomMenuBlurEnabled && !isFullScreenRoute && (windowSizeInfo.showPhoneBottomBar || windowSizeInfo.showTabletDock)) {
                                        Modifier.progressiveBlur(
                                            blurRadius = 40f,
                                            height = bottomBarHeightPx,
                                            direction = BlurDirection.BOTTOM
                                        )
                                    } else {
                                        Modifier
                                    }
                                ),
                        enterTransition = {
                            fadeIn(
                                animationSpec = tween(AYU_BACK_KEEP_ALIVE_MS),
                                initialAlpha = 1f
                            )
                        },
                        exitTransition = {
                            fadeOut(
                                animationSpec = tween(AYU_BACK_KEEP_ALIVE_MS),
                                targetAlpha = 1f
                            )
                        },
                        popEnterTransition = {
                            fadeIn(
                                animationSpec = tween(AYU_BACK_KEEP_ALIVE_MS),
                                initialAlpha = 1f
                            )
                        },
                        popExitTransition = {
                            fadeOut(
                                animationSpec = tween(AYU_BACK_KEEP_ALIVE_MS),
                                targetAlpha = 1f
                            )
                        },
                        predictivePopEnterTransition = {
                            fadeIn(
                                animationSpec = tween(AYU_BACK_KEEP_ALIVE_MS),
                                initialAlpha = 1f
                            )
                        },
                        predictivePopExitTransition = {
                            fadeOut(
                                animationSpec = tween(AYU_BACK_KEEP_ALIVE_MS),
                                targetAlpha = 1f
                            )
                        }
                    ) {
                        clippedComposable(Screen.Welcome.route) { backStackEntry ->
                            val justLoggedIn by backStackEntry.savedStateHandle
                                .getStateFlow("login_success", false)
                                .collectAsState()

                            WelcomeScreen(
                                onLoginClick = { navController.navigate("login?fromSetup=true") },
                                justLoggedIn = justLoggedIn,
                                onClearJustLoggedIn = {
                                    backStackEntry.savedStateHandle["login_success"] = false
                                },
                                onGuestClick = {
                                    val tm = TokenManager(context)
                                    tm.setGuestMode(true)
                                    prefs.setSetupCompleted(true)
                                    homeViewModel.loadData()
                                    navController.navigate(Screen.Home.route) {
                                        popUpTo(Screen.Welcome.route) { inclusive = true }
                                    }
                                },
                                onSetupComplete = {
                                    prefs.setSetupCompleted(true)
                                    val tm = TokenManager(context)
                                    if (tm.getAccessToken().isNullOrEmpty()) {
                                        tm.setGuestMode(true)
                                    } else {
                                        tm.setGuestMode(false)
                                    }
                                    homeViewModel.loadData()
                                    playerViewModel.fetchUserProfile()
                                    val targetRoute = if (prefs.getStartDestination() == StartDestination.LIBRARY) {
                                        Screen.Library.route
                                    } else {
                                        Screen.Home.route
                                    }
                                    navController.navigate(targetRoute) {
                                        popUpTo(Screen.Welcome.route) { inclusive = true }
                                    }
                                }
                            )
                        }

                        clippedComposable(Screen.Home.route) {
                            HomeScreen(playerViewModel, homeViewModel, onNavigate = { id ->
                                when {
                                    id == "login_required" || id == "my_profile_menu" -> {
                                        showProfileMenu = true
                                    }
                                    id == "upload" || id.startsWith("studio") || id.startsWith("edit_track/") -> navController.navigate(id)
                                    id == "yearly_playback" -> navController.navigate("wrapped_hub")
                                    id == "arcade" -> com.alananasss.kittytune.ui.game.ArcadeLauncher.open()
                                    id == "listening_stats" -> navController.navigate("listening_stats")
                                    id == "notifications" -> navController.navigate("notifications")
                                    id == "conversations" || id == "messages" -> navController.navigate("conversations")
                                    id.startsWith("chat/") -> navController.navigate(id)
                                    id == "charts" -> navController.navigate("charts")
                                    id == "together" -> navController.navigate("together")
                                    id.startsWith("together_invite/") -> invitePromptCode = id.substringAfter('/')
                                    id == "genres" -> navController.navigate("genres")
                                    id == "new_releases" -> navController.navigate("new_releases")
                                    id == "artist_releases" -> navController.navigate("artist_releases")
                                    id == "home_clips" -> navController.navigate("home_clips")
                                    id == "home_design_settings" -> navController.navigate("home_design_settings")
                                    id == "history" || id == Screen.History.route -> navController.navigate(Screen.History.route)
                                    id == "recognition" -> navController.navigate("recognition")
                                    id == "recognition_history" -> navController.navigate("recognition_history")
                                    id == "likes" -> navController.navigate("playlist_detail/likes")
                                    id == "downloads" -> navController.navigate("playlist_detail/downloads")
                                    id.startsWith("spotify_artist:") -> {
                                        navController.navigate("spotify_artist/${id.removePrefix("spotify_artist:")}")
                                    }
                                    id.startsWith("spotify:artist:") -> {
                                        navController.navigate("spotify_artist/${com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(id)}")
                                    }
                                    id.startsWith("deezer:artist:") || id.startsWith("tidal:artist:") || id.startsWith("qobuz:artist:") ||
                                        id.startsWith("deezer_artist:") || id.startsWith("tidal_artist:") || id.startsWith("qobuz_artist:") ||
                                        id.startsWith("vk:artist:") || id.startsWith("vk_artist:") -> {
                                        navController.navigate("profile/${android.net.Uri.encode(id)}")
                                    }
                                    id.startsWith("spotify_radio:") || id.startsWith("station_spotify:") -> {
                                        navController.navigate("playlist_detail/$id")
                                    }
                                    id.startsWith("tidal_radio:") -> {
                                        navController.navigate("playlist_detail/$id")
                                    }
                                    id.startsWith("deezer_radio:") || id.startsWith("qobuz_radio:") -> {
                                        navController.navigate("playlist_detail/$id")
                                    }
                                    id.startsWith("deezer:") || id.startsWith("tidal:") || id.startsWith("qobuz:") -> {
                                        navController.navigate("playlist_detail/$id")
                                    }
                                    id.startsWith("profile:") -> {
                                        val target = id.removePrefix("profile:")
                                        if (target.startsWith("spotify:artist:") || target.startsWith("spotify_artist:")) {
                                            val clean = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(target)
                                            navController.navigate("spotify_artist/$clean")
                                        } else if (target.startsWith("deezer:artist:") || target.startsWith("tidal:artist:") || target.startsWith("qobuz:artist:")) {
                                            navController.navigate("profile/${android.net.Uri.encode(target)}")
                                        } else if (target.startsWith("deezer:") || target.startsWith("tidal:") || target.startsWith("qobuz:")) {
                                            navController.navigate("playlist_detail/$target")
                                        } else {
                                            navController.navigate("profile/${android.net.Uri.encode(target)}")
                                        }
                                    }
                                    id.startsWith("profile/") || id.startsWith("playlist_detail/") || id.startsWith("genre_playlists/") || id.startsWith("genre_detail/") || id.startsWith("tag/") || id == "genres" -> {
                                        navController.navigate(id)
                                    }
                                    id.startsWith("yt_radio:") -> {
                                        val rawUrl = id.removePrefix("yt_radio:")
                                        val encodedUrl = android.net.Uri.encode(rawUrl)
                                        navController.navigate("playlist_detail/yt_radio:$encodedUrl")
                                    }
                                    id.startsWith("station:") || id.startsWith("station_artist:") -> {
                                        navController.navigate("playlist_detail/$id")
                                    }
                                    else -> {
                                        navController.navigate("playlist_detail/$id")
                                    }
                                }
                            })
                        }

                        clippedComposable(Screen.Library.route) {
                            LibraryScreen(
                                onLoginClick = { navController.navigate(Screen.Login.route) },
                                onProfileClick = { showProfileMenu = true },
                                onHistoryClick = { navController.navigate(Screen.History.route) },
                                onImportClick = { navController.navigate("music_import") },
                                onUploadClick = { navController.navigate("upload") },
                                onPlaylistClick = { id ->
                                    when {
                                        id == "together" -> navController.navigate("together")
                                        id.startsWith("spotify_artist:") -> {
                                            navController.navigate("spotify_artist/${id.removePrefix("spotify_artist:")}")
                                        }
                                        id.startsWith("spotify:artist:") -> {
                                            navController.navigate("spotify_artist/${com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(id)}")
                                        }
                                        id.startsWith("deezer:artist:") || id.startsWith("tidal:artist:") || id.startsWith("qobuz:artist:") ||
                                            id.startsWith("deezer_artist:") || id.startsWith("tidal_artist:") || id.startsWith("qobuz_artist:") -> {
                                            navController.navigate("profile/${android.net.Uri.encode(id)}")
                                        }
                                        id.startsWith("spotify_radio:") || id.startsWith("station_spotify:") -> {
                                            navController.navigate("playlist_detail/$id")
                                        }
                                        id.startsWith("deezer:") || id.startsWith("tidal:") || id.startsWith("qobuz:") -> {
                                            navController.navigate("playlist_detail/$id")
                                        }
                                        id.startsWith("profile:") -> {
                                            val target = id.removePrefix("profile:")
                                            if (target.startsWith("spotify:artist:") || target.startsWith("spotify_artist:")) {
                                                val clean = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(target)
                                                navController.navigate("spotify_artist/$clean")
                                            } else if (target.startsWith("deezer:artist:") || target.startsWith("tidal:artist:") || target.startsWith("qobuz:artist:")) {
                                                navController.navigate("profile/${android.net.Uri.encode(target)}")
                                            } else if (target.startsWith("deezer:") || target.startsWith("tidal:") || target.startsWith("qobuz:")) {
                                                navController.navigate("playlist_detail/$target")
                                            } else {
                                                navController.navigate("profile/${android.net.Uri.encode(target)}")
                                            }
                                        }
                                        else -> navController.navigate("playlist_detail/$id")
                                    }
                                },
                                onLikedTracksClick = { navController.navigate("playlist_detail/likes") },
                                playerViewModel = playerViewModel
                            )
                        }

                        clippedComposable(
                            route = "login?fromSetup={fromSetup}",
                            arguments = listOf(
                                navArgument("fromSetup") {
                                    type = NavType.BoolType
                                    defaultValue = false
                                }
                            )
                        ) { backStackEntry ->
                            val fromSetup = backStackEntry.arguments?.getBoolean("fromSetup") ?: false
                            LoginScreen(
                                onLoginSuccess = {
                                    SessionManager.requestSessionRefresh(context, force = true)
                                    playerViewModel.fetchUserProfile()
                                    homeViewModel.loadData()
                                    if (fromSetup) {
                                        runCatching {
                                            navController.getBackStackEntry(Screen.Welcome.route).savedStateHandle["login_success"] = true
                                        }.onFailure {
                                            navController.previousBackStackEntry?.savedStateHandle?.set("login_success", true)
                                        }
                                        navController.popBackStack()
                                    } else {
                                        navController.navigate(Screen.Home.route) { popUpTo(0) }
                                    }
                                },
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("expanded_queue") {
                            ExpandedQueueScreen(
                                viewModel = playerViewModel,
                                onClose = { navController.popBackStack() }
                            )
                        }

                        // The queue as a first-class tab: same screen, reached from the
                        // configurable bottom bar / navigation rail instead of the player.
                        clippedComposable(Screen.Queue.route) {
                            ExpandedQueueScreen(
                                viewModel = playerViewModel,
                                onClose = {
                                    navController.navigate(Screen.Home.route) {
                                        popUpTo(navController.graph.findStartDestination().id)
                                        launchSingleTop = true
                                    }
                                },
                                bottomContentPadding = 220.dp
                            )
                        }

                        // The feed as a first-class tab: SoundCloud-style vertical previews.
                        clippedComposable(Screen.Feed.route) {
                            com.alananasss.kittytune.ui.feed.FeedScreen(playerViewModel = playerViewModel)
                        }

                        clippedComposable("genres") {
                            GenresScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigate = { route -> navController.navigate(route) }
                            )
                        }

                        clippedComposable(
                            route = "genre_detail/{genreName}/{genreQuery}",
                            arguments = listOf(
                                navArgument("genreName") { type = NavType.StringType },
                                navArgument("genreQuery") { type = NavType.StringType }
                            )
                        ) { backStackEntry ->
                            GenreDetailScreen(
                                genreName = backStackEntry.arguments?.getString("genreName") ?: "",
                                genreQuery = backStackEntry.arguments?.getString("genreQuery") ?: "",
                                onBackClick = { navController.popBackStack() },
                                onNavigate = { route -> navController.navigate(route) },
                                playerViewModel = playerViewModel
                            )
                        }

                        clippedComposable("charts") {
                            ChartsScreen(
                                onBackClick = { navController.popBackStack() },
                                onPlaylistClick = { playlistId ->
                                    navController.navigate("playlist_detail/$playlistId")
                                },
                                onNavigate = { route ->
                                    when {
                                        route.startsWith("spotify_artist:") -> {
                                            navController.navigate("spotify_artist/${route.removePrefix("spotify_artist:")}")
                                        }
                                        route.startsWith("spotify_radio:") || route.startsWith("station_spotify:") -> {
                                            navController.navigate("playlist_detail/$route")
                                        }
                                        route.startsWith("profile:") -> {
                                            val target = route.removePrefix("profile:")
                                            if (target.startsWith("spotify:artist:") || target.startsWith("spotify_artist:")) {
                                                val clean = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(target)
                                                navController.navigate("spotify_artist/$clean")
                                            } else {
                                                navController.navigate("profile/$target")
                                            }
                                        }
                                        route.startsWith("station_artist:") -> {
                                            navController.navigate("playlist_detail/$route")
                                        }
                                        else -> {
                                            navController.navigate(route)
                                        }
                                    }
                                },
                                playerViewModel = playerViewModel
                            )
                        }

                        clippedComposable("together") {
                            com.alananasss.kittytune.ui.together.TogetherHomeScreen(
                                onBack = { navController.popBackStack() },
                                onOpen = { code -> navController.navigate("together_room/$code") },
                                playerViewModel = playerViewModel,
                            )
                        }

                        clippedComposable(
                            route = "together_room/{code}",
                            arguments = listOf(navArgument("code") { type = NavType.StringType })
                        ) { backStackEntry ->
                            com.alananasss.kittytune.ui.together.TogetherScreen(
                                code = backStackEntry.arguments?.getString("code") ?: "",
                                playerViewModel = playerViewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("new_releases") {
                            NewReleasesScreen(
                                onBackClick = { navController.popBackStack() },
                                onPlaylistClick = { playlistId ->
                                    navController.navigate("playlist_detail/$playlistId")
                                },
                                playerViewModel = playerViewModel
                            )
                        }

                        clippedComposable("home_clips") {
                            val likes by com.alananasss.kittytune.data.LikeRepository.likedTracks.collectAsState()
                            val artists = remember(likes) {
                                com.alananasss.kittytune.data.artist.ArtistClips.homeClipArtists(
                                    likes, com.alananasss.kittytune.data.artist.ArtistClips.HOME_ALL_CLIP_ARTISTS,
                                )
                            }
                            val expandedClips by com.alananasss.kittytune.data.artist.ArtistClips.allHomeClips.collectAsState()
                            var loading by remember { mutableStateOf(expandedClips.isEmpty()) }
                            LaunchedEffect(artists) {
                                loading = true
                                com.alananasss.kittytune.data.artist.ArtistClips.loadAllHomeClips(likes)
                                loading = false
                            }
                            com.alananasss.kittytune.ui.profile.AllClipsScreen(
                                title = stringResource(R.string.home_clips_title),
                                clips = expandedClips,
                                playerViewModel = playerViewModel,
                                onBack = { navController.popBackStack() },
                                isLoading = loading,
                            )
                        }

                        clippedComposable(
                            route = "artist_clips/{artistName}",
                            arguments = listOf(navArgument("artistName") { type = NavType.StringType })
                        ) { backStackEntry ->
                            val rawArtist = backStackEntry.arguments?.getString("artistName") ?: ""
                            val artistName = runCatching {
                                java.net.URLDecoder.decode(rawArtist, "UTF-8")
                            }.getOrDefault(rawArtist)
                            var clips by remember(artistName) {
                                mutableStateOf(com.alananasss.kittytune.data.artist.ArtistClips.cachedClipsFor(artistName))
                            }
                            var loading by remember(artistName) {
                                mutableStateOf(!com.alananasss.kittytune.data.artist.ArtistClips.hasAllClipsCached(artistName))
                            }
                            LaunchedEffect(artistName) {
                                if (artistName.isBlank()) {
                                    loading = false
                                    return@LaunchedEffect
                                }
                                loading = !com.alananasss.kittytune.data.artist.ArtistClips.hasAllClipsCached(artistName)
                                com.alananasss.kittytune.data.artist.ArtistClips.allClipsFlow(artistName).collect { batch ->
                                    clips = batch
                                }
                                loading = false
                            }
                            com.alananasss.kittytune.ui.profile.AllClipsScreen(
                                title = stringResource(R.string.artist_clips_title),
                                clips = clips,
                                playerViewModel = playerViewModel,
                                onBack = { navController.popBackStack() },
                                isLoading = loading,
                            )
                        }

                        clippedComposable("artist_releases") {
                            val title = stringResource(R.string.home_from_your_artists)
                            AllReleasesScreen(
                                title = title,
                                releases = rememberVisibleArtistReleases(homeViewModel.artistReleases),
                                onOptions = playerViewModel::showArtistReleaseOptions,
                                onBack = { navController.popBackStack() },
                                onOpen = { release ->
                                    playerViewModel.openArtistRelease(
                                        release,
                                        com.alananasss.kittytune.ui.player.PlaybackContext(
                                            displayText = title,
                                            navigationId = "artist_releases",
                                        ),
                                    )
                                },
                            )
                        }

                        clippedComposable(
                            route = "playlist_detail/{playlistId}",
                            arguments = listOf(navArgument("playlistId") { type = NavType.StringType })
                        ) {
                            PlaylistDetailScreen(
                                playlistId = it.arguments?.getString("playlistId") ?: "",
                                onBackClick = { navController.popBackStack() },
                                onNavigate = { id ->
                                    when {
                                        id == "storage" -> navController.navigate("storage")
                                        id == "library" -> if (!navController.popBackStack(Screen.Library.route, inclusive = false)) navController.navigate(Screen.Library.route)
                                        id.startsWith("tag:") -> {
                                            navController.navigate("tag/${id.removePrefix("tag:")}")
                                        }
                                        id.startsWith("spotify_artist:") -> {
                                            navController.navigate("spotify_artist/${id.removePrefix("spotify_artist:")}")
                                        }
                                        id.startsWith("spotify:artist:") -> {
                                            navController.navigate("spotify_artist/${com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(id)}")
                                        }
                                        id.startsWith("deezer:artist:") || id.startsWith("tidal:artist:") || id.startsWith("qobuz:artist:") ||
                                            id.startsWith("deezer_artist:") || id.startsWith("tidal_artist:") || id.startsWith("qobuz_artist:") -> {
                                            navController.navigate("profile/${android.net.Uri.encode(id)}")
                                        }
                                        id.startsWith("spotify_radio:") || id.startsWith("station_spotify:") -> {
                                            navController.navigate("playlist_detail/$id")
                                        }
                                        id.startsWith("deezer:") || id.startsWith("tidal:") || id.startsWith("qobuz:") -> {
                                            navController.navigate("playlist_detail/$id")
                                        }
                                        id.startsWith("profile:") -> {
                                            val target = id.removePrefix("profile:")
                                            if (target.startsWith("spotify:artist:") || target.startsWith("spotify_artist:")) {
                                                val clean = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(target)
                                                navController.navigate("spotify_artist/$clean")
                                            } else if (target.startsWith("deezer:artist:") || target.startsWith("tidal:artist:") || target.startsWith("qobuz:artist:")) {
                                                navController.navigate("profile/${android.net.Uri.encode(target)}")
                                            } else if (target.startsWith("deezer:") || target.startsWith("tidal:") || target.startsWith("qobuz:")) {
                                                navController.navigate("playlist_detail/$target")
                                            } else {
                                                navController.navigate("profile/${android.net.Uri.encode(target)}")
                                            }
                                        }
                                        id.startsWith("playlist_fans/") || id.startsWith("playlist_detail/") || id.startsWith("profile/") || id == "downloaded_playlists" -> {
                                            navController.navigate(id)
                                        }
                                        else -> {
                                            navController.navigate("playlist_detail/$id")
                                        }
                                    }
                                },
                                playerViewModel = playerViewModel
                            )
                        }

                        clippedComposable(route = "downloaded_playlists") {
                            com.alananasss.kittytune.ui.library.DownloadedPlaylistsScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigate = { id ->
                                    navController.navigate("playlist_detail/$id")
                                }
                            )
                        }

                        clippedComposable(
                            route = "genre_playlists/{genreTitle}/{query}",
                            arguments = listOf(
                                navArgument("genreTitle") { type = NavType.StringType },
                                navArgument("query") { type = NavType.StringType }
                            )
                        ) { backStackEntry ->
                            GenrePlaylistsScreen(
                                genreTitle = backStackEntry.arguments?.getString("genreTitle") ?: "",
                                query = backStackEntry.arguments?.getString("query") ?: "",
                                onBackClick = { navController.popBackStack() },
                                onPlaylistClick = { playlistId ->
                                    navController.navigate("playlist_detail/$playlistId")
                                }
                            )
                        }

                        clippedComposable(
                            route = "spotify_artist/{artistId}",
                            arguments = listOf(navArgument("artistId") { type = NavType.StringType })
                        ) {
                            ProfileScreen(
                                userId = "spotify_artist:${it.arguments?.getString("artistId") ?: ""}",
                                onBackClick = { navController.popBackStack() },
                                playerViewModel = playerViewModel,
                                onNavigate = { id ->
                                    when {
                                        id.startsWith("profile_section/") || id.startsWith("artist_clips/") || id.startsWith("chat/") -> navController.navigate(id)
                                        id == "notifications" -> navController.navigate("notifications")
                                        id == "conversations" || id == "messages" -> navController.navigate("conversations")
                                        id.startsWith("spotify_artist:") -> navController.navigate("spotify_artist/${id.removePrefix("spotify_artist:")}")
                                        id.startsWith("spotify:artist:") -> navController.navigate("spotify_artist/${com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(id)}")
                                        id.startsWith("deezer:artist:") || id.startsWith("tidal:artist:") || id.startsWith("qobuz:artist:") ||
                                            id.startsWith("deezer_artist:") || id.startsWith("tidal_artist:") || id.startsWith("qobuz_artist:") ||
                                            id.startsWith("vk:artist:") || id.startsWith("vk_artist:") ->
                                            navController.navigate("profile/${android.net.Uri.encode(id)}")
                                        id.startsWith("spotify_radio:") || id.startsWith("station_spotify:") -> navController.navigate("playlist_detail/$id")
                                        id.startsWith("profile:") -> {
                                            val target = id.removePrefix("profile:")
                                            if (target.startsWith("spotify:artist:") || target.startsWith("spotify_artist:")) {
                                                val clean = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(target)
                                                navController.navigate("spotify_artist/$clean")
                                            } else {
                                                navController.navigate("profile/${android.net.Uri.encode(target)}")
                                            }
                                        }
                                        id.startsWith("playlist_detail/") || id.startsWith("profile/") -> navController.navigate(id)
                                        else -> navController.navigate("playlist_detail/$id")
                                    }
                                }
                            )
                        }

                        clippedComposable(
                            route = "profile/{userId}",
                            arguments = listOf(navArgument("userId") { type = NavType.StringType })
                        ) {
                            ProfileScreen(
                                it.arguments?.getString("userId") ?: "",
                                { navController.popBackStack() },
                                playerViewModel,
                                onNavigate = { id ->
                                    when {
                                        id.startsWith("profile_section/") || id.startsWith("artist_clips/") || id.startsWith("chat/") -> navController.navigate(id)
                                        id == Screen.Upload.route || id == "upload" -> navController.navigate(Screen.Upload.route)
                                        id == "studio" -> navController.navigate("studio")
                                        id == "history" || id == Screen.History.route -> navController.navigate(Screen.History.route)
                                        id == "wrapped_hub" || id == "listening_stats" -> navController.navigate(id)
                                        id == "notifications" -> navController.navigate("notifications")
                                        id == "conversations" || id == "messages" -> navController.navigate("conversations")
                                        id == "recognition_history" -> navController.navigate("recognition_history")
                                        id == "music_passport" -> navController.navigate("music_passport")
                                        id == "edit_profile" -> navController.navigate("edit_profile")
                                        id == "likes" -> navController.navigate("playlist_detail/likes")
                                        id == "downloads" -> navController.navigate("playlist_detail/downloads")
                                        id.startsWith("spotify_artist:") -> navController.navigate("spotify_artist/${id.removePrefix("spotify_artist:")}")
                                        id.startsWith("spotify:artist:") -> navController.navigate("spotify_artist/${com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(id)}")
                                        id.startsWith("deezer:artist:") || id.startsWith("tidal:artist:") || id.startsWith("qobuz:artist:") ||
                                            id.startsWith("deezer_artist:") || id.startsWith("tidal_artist:") || id.startsWith("qobuz_artist:") ||
                                            id.startsWith("vk:artist:") || id.startsWith("vk_artist:") ->
                                            navController.navigate("profile/${android.net.Uri.encode(id)}")
                                        id.startsWith("spotify_radio:") || id.startsWith("station_spotify:") -> navController.navigate("playlist_detail/$id")
                                        id.startsWith("profile:") -> {
                                            val target = id.removePrefix("profile:")
                                            if (target.startsWith("spotify:artist:") || target.startsWith("spotify_artist:")) {
                                                val clean = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(target)
                                                navController.navigate("spotify_artist/$clean")
                                            } else {
                                                navController.navigate("profile/${android.net.Uri.encode(target)}")
                                            }
                                        }
                                        id.startsWith("followers:") -> navController.navigate("followers/${id.removePrefix("followers:")}")
                                        id.startsWith("followings:") -> navController.navigate("followings/${id.removePrefix("followings:")}")
                                        id.startsWith("friends:") -> navController.navigate("friends/${id.removePrefix("friends:")}")
                                        id.startsWith("station:") || id.startsWith("station_artist:") -> navController.navigate("playlist_detail/$id")
                                        id.startsWith("tag:") -> navController.navigate("tag/${id.removePrefix("tag:")}")
                                        id.startsWith("playlist_detail/") || id.startsWith("profile/") -> navController.navigate(id)
                                        else -> navController.navigate("playlist_detail/$id")
                                    }
                                }
                            )
                        }

                        clippedComposable(
                            route = "edit_profile"
                        ) { backStackEntry ->
                            val parentEntry = remember(backStackEntry) {
                                runCatching { navController.previousBackStackEntry }.getOrNull()
                            }
                            val isProfileParent = parentEntry?.destination?.route?.let { route ->
                                route.startsWith("profile/") || route.startsWith("spotify_artist/")
                            } == true

                            val profileViewModel: ProfileViewModel = if (isProfileParent) {
                                viewModel(parentEntry!!)
                            } else {
                                viewModel()
                            }
                            val draftViewModel: com.alananasss.kittytune.ui.profile.EditProfileDraftViewModel =
                                viewModel(backStackEntry)

                            val currentUser = profileViewModel.user
                            if (currentUser != null) {
                                com.alananasss.kittytune.ui.profile.EditProfileScreen(
                                    user = currentUser,
                                    profileViewModel = profileViewModel,
                                    draftViewModel = draftViewModel,
                                    onBackClick = { navController.popBackStack() },
                                    onOpenCountry = { navController.navigate("edit_profile_country") },
                                    onOpenBio = { navController.navigate("edit_profile_bio") },
                                )
                            } else {
                                LaunchedEffect(Unit) { navController.popBackStack() }
                            }
                        }

                        clippedComposable(
                            route = "edit_profile_country"
                        ) { backStackEntry ->
                            val editEntry = remember(backStackEntry) {
                                runCatching { navController.getBackStackEntry("edit_profile") }.getOrNull()
                            }
                            if (editEntry != null) {
                                val draftViewModel: com.alananasss.kittytune.ui.profile.EditProfileDraftViewModel =
                                    viewModel(editEntry)
                                com.alananasss.kittytune.ui.profile.EditCountryFullScreen(
                                    isTablet = windowSizeInfo.isTablet,
                                    selectedCode = draftViewModel.selectedCountryCode,
                                    onSelect = { code ->
                                        draftViewModel.selectedCountryCode = code
                                        navController.popBackStack()
                                    },
                                    onBack = { navController.popBackStack() },
                                )
                            } else {
                                LaunchedEffect(Unit) { navController.popBackStack() }
                            }
                        }

                        clippedComposable(
                            route = "edit_profile_bio"
                        ) { backStackEntry ->
                            val editEntry = remember(backStackEntry) {
                                runCatching { navController.getBackStackEntry("edit_profile") }.getOrNull()
                            }
                            if (editEntry != null) {
                                val draftViewModel: com.alananasss.kittytune.ui.profile.EditProfileDraftViewModel =
                                    viewModel(editEntry)
                                com.alananasss.kittytune.ui.profile.EditBioFullScreen(
                                    isTablet = windowSizeInfo.isTablet,
                                    initialBio = draftViewModel.bio,
                                    onConfirm = { updated ->
                                        draftViewModel.bio = updated
                                        navController.popBackStack()
                                    },
                                    onBack = { navController.popBackStack() },
                                )
                            } else {
                                LaunchedEffect(Unit) { navController.popBackStack() }
                            }
                        }

                        clippedComposable(
                            route = "profile_section/{userId}/{section}?filter={filter}",
                            arguments = listOf(
                                navArgument("userId") { type = NavType.StringType },
                                navArgument("section") { type = NavType.StringType },
                                navArgument("filter") {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                }
                            )
                        ) { backStackEntry ->
                            val userId = backStackEntry.arguments?.getString("userId") ?: ""
                            val section = backStackEntry.arguments?.getString("section") ?: ""
                            val filter = backStackEntry.arguments?.getString("filter")

                            val parentEntry = remember(backStackEntry) {
                                runCatching { navController.previousBackStackEntry }.getOrNull()
                            }
                            val isProfileParent = parentEntry?.destination?.route?.let { route ->
                                route.startsWith("profile/") || route.startsWith("spotify_artist/")
                            } == true

                            val profileViewModel: ProfileViewModel = if (isProfileParent) {
                                viewModel(parentEntry!!)
                            } else {
                                viewModel()
                            }

                            ProfileSectionScreen(
                                userId = userId,
                                section = section,
                                initialFilter = filter,
                                onBackClick = { navController.popBackStack() },
                                playerViewModel = playerViewModel,
                                onNavigate = { id ->
                                    when {
                                        id.startsWith("profile_section/") || id.startsWith("artist_clips/") || id.startsWith("chat/") -> navController.navigate(id)
                                        id == "notifications" -> navController.navigate("notifications")
                                        id == "conversations" || id == "messages" -> navController.navigate("conversations")
                                        id.startsWith("spotify_artist:") -> navController.navigate("spotify_artist/${id.removePrefix("spotify_artist:")}")
                                        id.startsWith("spotify:artist:") -> navController.navigate("spotify_artist/${com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(id)}")
                                        id.startsWith("deezer:artist:") || id.startsWith("tidal:artist:") || id.startsWith("qobuz:artist:") ||
                                            id.startsWith("deezer_artist:") || id.startsWith("tidal_artist:") || id.startsWith("qobuz_artist:") ||
                                            id.startsWith("vk:artist:") || id.startsWith("vk_artist:") ->
                                            navController.navigate("profile/${android.net.Uri.encode(id)}")
                                        id.startsWith("spotify_radio:") || id.startsWith("station_spotify:") -> navController.navigate("playlist_detail/$id")
                                        id.startsWith("profile:") -> {
                                            val target = id.removePrefix("profile:")
                                            if (target.startsWith("spotify:artist:") || target.startsWith("spotify_artist:")) {
                                                val clean = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(target)
                                                navController.navigate("spotify_artist/$clean")
                                            } else {
                                                navController.navigate("profile/${android.net.Uri.encode(target)}")
                                            }
                                        }
                                        id.startsWith("playlist_detail/") || id.startsWith("profile/") -> navController.navigate(id)
                                        else -> navController.navigate("playlist_detail/$id")
                                    }
                                },
                                profileViewModel = profileViewModel
                            )
                        }

                        clippedComposable(
                            route = "followers/{userId}",
                            arguments = listOf(navArgument("userId") { type = NavType.StringType })
                        ) {
                            val uidStr = it.arguments?.getString("userId") ?: ""
                            com.alananasss.kittytune.ui.profile.UserListScreen(
                                userId = uidStr.toLongOrNull() ?: 0L,
                                type = "followers",
                                onBack = { navController.popBackStack() },
                                onUserClick = { uid -> navController.navigate("profile/$uid") }
                            )
                        }

                        clippedComposable(
                            route = "followings/{userId}",
                            arguments = listOf(navArgument("userId") { type = NavType.StringType })
                        ) {
                            val uidStr = it.arguments?.getString("userId") ?: ""
                            com.alananasss.kittytune.ui.profile.UserListScreen(
                                userId = uidStr.toLongOrNull() ?: 0L,
                                type = "followings",
                                onBack = { navController.popBackStack() },
                                onUserClick = { uid -> navController.navigate("profile/$uid") },
                                onFriends = { navController.navigate("friends/$uidStr") }
                            )
                        }

                        clippedComposable(
                            route = "friends/{userId}",
                            arguments = listOf(navArgument("userId") { type = NavType.StringType })
                        ) {
                            com.alananasss.kittytune.ui.profile.UserListScreen(
                                userId = it.arguments?.getString("userId")?.toLongOrNull() ?: 0L,
                                type = com.alananasss.kittytune.ui.profile.FRIENDS,
                                onBack = { navController.popBackStack() },
                                onUserClick = { uid -> navController.navigate("profile/$uid") }
                            )
                        }

                        clippedComposable(
                            route = "tag/{tagName}",
                            arguments = listOf(navArgument("tagName") { type = NavType.StringType })
                        ) {
                            TagScreen(
                                it.arguments?.getString("tagName") ?: "",
                                { navController.popBackStack() },
                                playerViewModel
                            )
                        }

                        clippedComposable(
                            route = "track_detail/{trackId}?tab={tabIndex}",
                            arguments = listOf(
                                navArgument("trackId") { type = NavType.LongType },
                                navArgument("tabIndex") { type = NavType.IntType; defaultValue = 0 }
                            )
                        ) {
                            TrackDetailScreen(
                                it.arguments?.getLong("trackId") ?: 0L,
                                it.arguments?.getInt("tabIndex") ?: 0,
                                { navController.popBackStack() },
                                onNavigate = { id ->
                                    when {
                                        id.startsWith("profile:") -> navController.navigate("profile/${id.removePrefix("profile:")}")
                                        id.startsWith("tag:") -> navController.navigate("tag/${android.net.Uri.encode(id.removePrefix("tag:"))}")
                                        else -> navController.navigate("playlist_detail/$id")
                                    }
                                },
                                playerViewModel
                            )
                        }

                        clippedComposable(
                            route = "playlist_fans/{playlistId}?tab={tabIndex}",
                            arguments = listOf(
                                navArgument("playlistId") { type = NavType.StringType },
                                navArgument("tabIndex") { type = NavType.IntType; defaultValue = 0 }
                            )
                        ) { entry ->
                            PlaylistFansScreen(
                                playlistId = entry.arguments?.getString("playlistId") ?: "",
                                initialTab = entry.arguments?.getInt("tabIndex") ?: 0,
                                onBackClick = { navController.popBackStack() },
                                onNavigate = { id ->
                                    if (id.startsWith("profile:")) navController.navigate("profile/${id.removePrefix("profile:")}")
                                }
                            )
                        }

                        val openSocialTarget: (String) -> Unit = { id ->
                            when {
                                id.startsWith("profile:") -> {
                                    val target = id.removePrefix("profile:")
                                    if (target.startsWith("spotify:artist:") || target.startsWith("spotify_artist:")) {
                                        val clean = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(target)
                                        navController.navigate("spotify_artist/$clean")
                                    } else {
                                        navController.navigate("profile/$target")
                                    }
                                }
                                id.startsWith("profile/") || id.startsWith("playlist_detail/") || id.startsWith("chat/") -> navController.navigate(id)
                                else -> navController.navigate("playlist_detail/$id")
                            }
                        }

                        clippedComposable("notifications") {
                            com.alananasss.kittytune.ui.notifications.NotificationsScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigate = openSocialTarget,
                                playerViewModel = playerViewModel,
                            )
                        }

                        clippedComposable("conversations") {
                            com.alananasss.kittytune.ui.messages.MessagesScreen(
                                playerViewModel = playerViewModel,
                                onOpenConversation = { target ->
                                    navController.navigate("chat/${android.net.Uri.encode(target)}")
                                },
                                onBack = { navController.popBackStack() },
                                onNavigate = openSocialTarget,
                            )
                        }

                        clippedComposable(
                            route = "chat/{target}",
                            arguments = listOf(navArgument("target") { type = NavType.StringType }),
                        ) { entry ->
                            val raw = entry.arguments?.getString("target") ?: ""
                            val decoded = runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
                            com.alananasss.kittytune.ui.messages.ConversationScreen(
                                target = decoded,
                                playerViewModel = playerViewModel,
                                onBack = { navController.popBackStack() },
                                onNavigate = openSocialTarget,
                            )
                        }

                        clippedComposable(
                            route = "chat/{userId}/{username}",
                            arguments = listOf(
                                navArgument("userId") { type = NavType.StringType },
                                navArgument("username") { type = NavType.StringType },
                            ),
                        ) { entry ->
                            val uid = entry.arguments?.getString("userId") ?: ""
                            com.alananasss.kittytune.ui.messages.ConversationScreen(
                                target = uid,
                                playerViewModel = playerViewModel,
                                onBack = { navController.popBackStack() },
                                onNavigate = openSocialTarget,
                            )
                        }

                        clippedComposable(
                            route = "chat/{conversationId}/{otherUserId}/{username}",
                            arguments = listOf(
                                navArgument("conversationId") { type = NavType.StringType },
                                navArgument("otherUserId") { type = NavType.StringType },
                                navArgument("username") { type = NavType.StringType },
                            ),
                        ) { entry ->
                            val convId = entry.arguments?.getString("conversationId") ?: ""
                            val otherId = entry.arguments?.getString("otherUserId") ?: ""
                            val target = convId.takeIf { it.isNotBlank() && it != "new" } ?: otherId
                            com.alananasss.kittytune.ui.messages.ConversationScreen(
                                target = target,
                                playerViewModel = playerViewModel,
                                onBack = { navController.popBackStack() },
                                onNavigate = openSocialTarget,
                            )
                        }

                        clippedComposable("achievements") {
                            AchievementsScreen { navController.popBackStack() }
                        }

                        // A statistics track plays on its own; a statistics artist opens their page. Shared by
                        // the statistics screen and the recaps.
                        val playStatsTrack: (com.alananasss.kittytune.data.stats.ReportTrack) -> Unit = { track ->
                            if (track.source == "soundcloud") {
                                val stubTrack = com.alananasss.kittytune.domain.Track(
                                    id = track.trackId,
                                    title = track.title,
                                    user = com.alananasss.kittytune.domain.User(0, track.artistName, null),
                                    artworkUrl = track.artworkUrl,
                                    durationMs = 0L
                                )
                                playerViewModel.playPlaylist(listOf(stubTrack), 0)
                            }
                        }
                        val openStatsArtist: (com.alananasss.kittytune.data.stats.ReportArtist) -> Unit = { artist ->
                            if (artist.source == "spotify" && !artist.permalink.isNullOrBlank()) {
                                playerViewModel.navigateToSpotifyArtist(
                                    artist.permalink.removePrefix("spotify:artist:")
                                )
                            } else {
                                playerViewModel.resolveAndNavigateToArtist(artist.name, artist.artistId)
                            }
                        }

                        clippedComposable("listening_stats") {
                            val tokenManager = remember { TokenManager(context) }
                            val isGuest = tokenManager.isGuestMode()
                            ListeningStatsScreen(
                                onBackClick = { navController.popBackStack() },
                                onTrackClick = playStatsTrack,
                                onArtistClick = openStatsArtist,
                                onNavigateToYearlyPlayback = { navController.navigate("wrapped_hub") },
                                onOpenRecap = { id -> navController.navigate("recap/$id") },
                                onOpenRecaps = { navController.navigate("recaps") },
                                isGuest = isGuest
                            )
                        }

                        clippedComposable("music_passport") {
                            com.alananasss.kittytune.ui.profile.passport.MusicPassportScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("recaps") {
                            com.alananasss.kittytune.ui.profile.recap.RecapsScreen(
                                onBackClick = { navController.popBackStack() },
                                onOpenRecap = { id -> navController.navigate("recap/$id") }
                            )
                        }

                        clippedComposable(
                            route = "recap/{id}",
                            arguments = listOf(navArgument("id") { type = NavType.StringType })
                        ) { backStackEntry ->
                            com.alananasss.kittytune.ui.profile.recap.RecapStoryScreen(
                                recapId = backStackEntry.arguments?.getString("id").orEmpty(),
                                onClose = { navController.popBackStack() },
                                onTrackClick = playStatsTrack,
                                onArtistClick = { artist ->
                                    navController.popBackStack()
                                    openStatsArtist(artist)
                                }
                            )
                        }

                        clippedComposable(
                            route = "yearly_playback_story?year={year}&target={target}",
                            arguments = listOf(
                                navArgument("year") {
                                    type = NavType.IntType
                                    defaultValue = 2026
                                },
                                navArgument("target") {
                                    type = NavType.StringType
                                    defaultValue = "FAN"
                                }
                            )
                        ) { backStackEntry ->
                            val requestedYear = backStackEntry.arguments?.getInt("year") ?: 2026
                            val edition = if (backStackEntry.arguments?.getString("target") == "CREATOR") {
                                com.alananasss.kittytune.data.yearlyplayback.YearlyPlaybackTarget.CREATOR
                            } else {
                                com.alananasss.kittytune.data.yearlyplayback.YearlyPlaybackTarget.FAN
                            }
                            androidx.compose.runtime.LaunchedEffect(Unit) {
                                if (playerViewModel.uiIsPlaying) {
                                    playerViewModel.pause()
                                }
                            }
                            val storyScope = rememberCoroutineScope()
                            com.alananasss.kittytune.ui.yearlyplayback.YearlyPlaybackScreen(
                                year = requestedYear,
                                target = edition,
                                onClose = { navController.popBackStack() },
                                onOpenStats = {
                                    navController.popBackStack()
                                    navController.navigate("listening_stats")
                                },
                                onNavigateToPlaylist = { playlistUrn ->
                                    val target = if (playlistUrn.startsWith("soundcloud:system-playlists:")) {
                                        "system_playlist:$playlistUrn"
                                    } else {
                                        playlistUrn.removePrefix("soundcloud:playlists:").removePrefix("spotify:playlist:")
                                    }
                                    navController.navigate("playlist_detail/$target")
                                },
                                onPlayTrack = { title, artist, stub ->
                                    storyScope.launch {
                                        val domainTrack = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            val api = com.alananasss.kittytune.data.network.RetrofitClient.create(context)
                                            val directId = stub?.urn?.substringAfterLast(":")?.toLongOrNull()
                                            when {
                                                directId != null && directId > 0L -> {
                                                    runCatching { api.fetchTrackByIdMobile(directId) }.getOrNull()
                                                        ?: stub.title?.takeIf { it.isNotBlank() }?.let { t ->
                                                            com.alananasss.kittytune.domain.Track(
                                                                id = directId,
                                                                title = t,
                                                                artworkUrl = stub.artworkUrlTemplate?.replace("{size}", "t500x500"),
                                                                durationMs = stub.fullDuration ?: 0L,
                                                                user = com.alananasss.kittytune.domain.User(
                                                                    id = stub.user?.urn?.substringAfterLast(":")?.toLongOrNull() ?: 0L,
                                                                    username = stub.user?.name ?: stub.user?.username ?: artist,
                                                                    avatarUrl = stub.user?.avatarUrl
                                                                )
                                                            )
                                                        }
                                                }
                                                title.isNotBlank() -> {
                                                    val q = if (artist.isNotBlank()) "$title $artist" else title
                                                    runCatching { api.searchTracks(q, limit = 6).collection }.getOrNull()?.let { candidates ->
                                                        candidates.firstOrNull {
                                                            it.title.equals(title, ignoreCase = true)
                                                        } ?: candidates.firstOrNull()
                                                    }
                                                }
                                                else -> null
                                            }
                                        }
                                        if (domainTrack != null) {
                                            playerViewModel.playPlaylist(listOf(domainTrack), 0)
                                            playerViewModel.isPlayerExpanded = true
                                        } else {
                                            android.widget.Toast.makeText(
                                                context,
                                                context.getString(R.string.error_generic),
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                onOpenArtist = { artistName, stub ->
                                    val directId = stub?.user?.let { u ->
                                        val matches = u.name.equals(artistName, ignoreCase = true) ||
                                            u.username.equals(artistName, ignoreCase = true)
                                        if (matches) u.urn?.substringAfterLast(":")?.toLongOrNull()?.takeIf { it > 0L } else null
                                    }
                                    if (directId != null) {
                                        navController.navigate("profile/$directId")
                                    } else if (artistName.isNotBlank()) {
                                        storyScope.launch {
                                            val resolvedUserId = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                val api = com.alananasss.kittytune.data.network.RetrofitClient.create(context)
                                                val users = runCatching { api.searchUsers(artistName, limit = 8).collection }.getOrNull().orEmpty()
                                                users.firstOrNull {
                                                    it.username.equals(artistName, ignoreCase = true) ||
                                                        it.permalink?.equals(artistName, ignoreCase = true) == true
                                                }?.id ?: users.firstOrNull()?.id
                                            }
                                            if (resolvedUserId != null && resolvedUserId > 0L) {
                                                navController.navigate("profile/$resolvedUserId")
                                            } else {
                                                playerViewModel.resolveAndNavigateToArtist(artistName, null)
                                            }
                                        }
                                    }
                                },
                                onOpenTag = { tagName ->
                                    if (tagName.isNotBlank()) {
                                        navController.navigate("tag/${android.net.Uri.encode(tagName)}")
                                    }
                                }
                            )
                        }

                        clippedComposable("arcade") {
                            var currentGame by remember { mutableStateOf<com.alananasss.kittytune.ui.game.GameId?>(null) }
                            val waveTitle = stringResource(R.string.wave_title)
                            val snakeTitle = stringResource(R.string.arcade_snake)
                            com.alananasss.kittytune.ui.game.ArcadeScreen(
                                current = currentGame,
                                player = playerViewModel,
                                onSelect = { game ->
                                    if (game == com.alananasss.kittytune.ui.game.GameId.SNAKE) {
                                        navController.popBackStack()
                                        com.alananasss.kittytune.ui.game.SnakeGameLauncher.launch(
                                            if (com.alananasss.kittytune.ui.game.SnakeGameLauncher.playMusic) {
                                                com.alananasss.kittytune.ui.game.SnakeGameRequest(waveTitle, com.alananasss.kittytune.ui.game.SnakeGameMode.WAVE)
                                            } else {
                                                com.alananasss.kittytune.ui.game.SnakeGameRequest(snakeTitle, com.alananasss.kittytune.ui.game.SnakeGameMode.CLASSIC)
                                            }
                                        )
                                    } else {
                                        currentGame = game
                                    }
                                },
                                onBack = { currentGame = null },
                                onClose = { navController.popBackStack() },
                            )
                        }

                        clippedComposable("lyric_run") {
                            com.alananasss.kittytune.ui.game.ArcadeScreen(
                                current = com.alananasss.kittytune.ui.game.GameId.RUNNER,
                                player = playerViewModel,
                                onSelect = {},
                                onBack = { navController.popBackStack() },
                                onClose = { navController.popBackStack() },
                            )
                        }

                        clippedComposable("wrapped_hub") {
                            val tokenManager = remember { TokenManager(context) }
                            val isGuest = tokenManager.isGuestMode()
                            WrappedHubScreen(
                                user = homeViewModel.userProfile,
                                isGuest = isGuest,
                                onBackClick = { navController.popBackStack() },
                                onLaunchStory = { year, target ->
                                    navController.navigate("yearly_playback_story?year=$year&target=${target.name}")
                                },
                                onOpenPlaylist = { playlistUrn ->
                                    val target = if (playlistUrn.startsWith("soundcloud:system-playlists:")) {
                                        "system_playlist:$playlistUrn"
                                    } else {
                                        playlistUrn.removePrefix("soundcloud:playlists:").removePrefix("spotify:playlist:")
                                    }
                                    navController.navigate("playlist_detail/$target")
                                }
                            )
                        }

                        clippedComposable("yearly_playback") {
                            val tokenManager = remember { TokenManager(context) }
                            val isGuest = tokenManager.isGuestMode()
                            WrappedHubScreen(
                                user = homeViewModel.userProfile,
                                isGuest = isGuest,
                                onBackClick = { navController.popBackStack() },
                                onLaunchStory = { year, target ->
                                    navController.navigate("yearly_playback_story?year=$year&target=${target.name}")
                                },
                                onOpenPlaylist = { playlistUrn ->
                                    val target = if (playlistUrn.startsWith("soundcloud:system-playlists:")) {
                                        "system_playlist:$playlistUrn"
                                    } else {
                                        playlistUrn.removePrefix("soundcloud:playlists:").removePrefix("spotify:playlist:")
                                    }
                                    navController.navigate("playlist_detail/$target")
                                }
                            )
                        }

                        clippedComposable(Screen.Recognition.route) {
                            RecognitionScreen(
                                onBackClick = { navController.popBackStack() },
                                playerViewModel = playerViewModel,
                                onNavigate = { dest -> navController.navigate(dest) }
                            )
                        }
                        clippedComposable(Screen.RecognitionHistory.route) {
                            com.alananasss.kittytune.ui.recognition.RecognitionHistoryScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigate = { dest -> navController.navigate(dest) },
                                playerViewModel = playerViewModel
                            )
                        }
                        clippedComposable("alarms") {
                            com.alananasss.kittytune.ui.alarm.AndroidAlarmsScreen(onBackClick = { navController.popBackStack() })
                        }
                        clippedComposable(Screen.History.route) {
                            com.alananasss.kittytune.ui.history.HistoryScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigate = { dest ->
                                    when {
                                        dest == Screen.Home.route || dest == "home" -> navController.navigate(Screen.Home.route)
                                        dest.startsWith("spotify_artist:") -> {
                                            navController.navigate("spotify_artist/${dest.removePrefix("spotify_artist:")}")
                                        }
                                        dest.startsWith("spotify_radio:") || dest.startsWith("station_spotify:") -> {
                                            navController.navigate("playlist_detail/$dest")
                                        }
                                        dest.startsWith("profile:") -> {
                                            val target = dest.removePrefix("profile:")
                                            if (target.startsWith("spotify:artist:") || target.startsWith("spotify_artist:")) {
                                                val clean = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(target)
                                                navController.navigate("spotify_artist/$clean")
                                            } else {
                                                navController.navigate("profile/$target")
                                            }
                                        }
                                        dest.startsWith("playlist_detail/") || dest.startsWith("profile/") || dest.startsWith("tag/") || dest.startsWith("genre_playlists/") || dest.startsWith("genre_detail/") || dest.startsWith("track_detail/") || dest == "genres" -> {
                                            navController.navigate(dest)
                                        }
                                        dest.startsWith("tag:") -> {
                                            val tagName = dest.removePrefix("tag:")
                                            navController.navigate("tag/$tagName")
                                        }
                                        else -> {
                                            navController.navigate("playlist_detail/$dest")
                                        }
                                    }
                                },
                                playerViewModel = playerViewModel
                            )
                        }

                        clippedComposable("settings") {
                            SettingsScreen(navController, { navController.popBackStack() }, playerViewModel)
                        }

                        clippedComposable("settings_search") {
                            SettingsSearchScreen(
                                navController = navController,
                                onBackClick = { navController.popBackStack() },
                                isTablet = isTablet,
                                playerViewModel = playerViewModel
                            )
                        }

                        clippedComposable(Screen.Upload.route) {
                            com.alananasss.kittytune.ui.studio.UploadRoute(playerViewModel, navController::navigate, { navController.popBackStack() })
                        }

                        clippedComposable("edit_track/{trackId}", listOf(navArgument("trackId") { type = NavType.StringType })) {
                            com.alananasss.kittytune.ui.studio.UploadRoute(playerViewModel, navController::navigate, { navController.popBackStack() }, it.arguments?.getString("trackId"))
                        }

                        clippedComposable("studio") {
                            com.alananasss.kittytune.ui.studio.StudioRoute(playerViewModel, navController::navigate, { navController.popBackStack() }) { studio, links ->
                                com.alananasss.kittytune.ui.studio.ArtistStudioScreen(studio, links)
                            }
                        }

                        clippedComposable("studio_tracks/{access}", listOf(navArgument("access") { type = NavType.StringType })) {
                            val access = com.alananasss.kittytune.data.studio.StudioAccess.entries.firstOrNull { entry -> entry.name == it.arguments?.getString("access") }
                            com.alananasss.kittytune.ui.studio.StudioRoute(playerViewModel, navController::navigate, { navController.popBackStack() }) { studio, links ->
                                com.alananasss.kittytune.ui.studio.StudioTracksScreen(studio, links, access)
                            }
                        }

                        clippedComposable(
                            "studio_insights/{metric}/{window}/{trackId}/{title}",
                            listOf(navArgument("metric") { type = NavType.StringType }, navArgument("window") { type = NavType.StringType }, navArgument("trackId") { type = NavType.LongType }, navArgument("title") { type = NavType.StringType }),
                        ) {
                            val metric = com.alananasss.kittytune.data.studio.StudioMetric.entries.firstOrNull { entry -> entry.name == it.arguments?.getString("metric") } ?: com.alananasss.kittytune.data.studio.StudioMetric.PLAYS
                            val window = com.alananasss.kittytune.data.studio.StudioWindow.entries.firstOrNull { entry -> entry.name == it.arguments?.getString("window") } ?: com.alananasss.kittytune.data.studio.StudioWindow.DAYS_7
                            com.alananasss.kittytune.ui.studio.StudioRoute(playerViewModel, navController::navigate, { navController.popBackStack() }) { studio, links ->
                                // Navigation has decoded the title already; only its mark is left to take off.
                                com.alananasss.kittytune.ui.studio.InsightsScreen(studio, links, metric, window, it.arguments?.getLong("trackId") ?: 0L, it.arguments?.getString("title").orEmpty().removePrefix("-"))
                            }
                        }

                        clippedComposable("music_import") {
                            MusicImportScreen(
                                onBackClick = { navController.popBackStack() },
                                onPlatformSelected = { platform ->
                                    navController.navigate("music_import/$platform")
                                },
                                onLoginClick = { navController.navigate(Screen.Login.route) },
                                onPortableImportClick = { navController.navigate("portable_import") }
                            )
                        }

                        clippedComposable("portable_import") {
                            PortableImportScreen(
                                onBackClick = { navController.popBackStack() },
                                onOpenPlaylist = { playlistId ->
                                    navController.navigate("playlist_detail/local_playlist:$playlistId") {
                                        popUpTo("portable_import") { inclusive = true }
                                    }
                                }
                            )
                        }

                        clippedComposable(
                            route = "music_import/{platform}",
                            arguments = listOf(navArgument("platform") { type = NavType.StringType })
                        ) { entry ->
                            val platform = entry.arguments?.getString("platform") ?: ""
                            MusicImportSelectionScreen(
                                platformProviderName = platform,
                                onBackClick = { navController.popBackStack() },
                                onStartTransfer = { navController.navigate("music_import_transfer") }
                            )
                        }

                        clippedComposable("music_import_transfer") {
                            MusicImportTransferScreen(
                                onBackClick = { navController.popBackStack() },
                                onDone = {
                                    navController.popBackStack(
                                        navController.graph.findStartDestination().id,
                                        inclusive = false
                                    )
                                }
                            )
                        }

                        clippedComposable("backup_restore") {
                            BackupRestoreScreen(onBackClick = { navController.popBackStack() })
                        }

                        clippedComposable("audio_settings") {
                            AudioSettingsScreen(
                                navController = navController,
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("audio_playback_settings") {
                            AudioPlaybackSettingsScreen(
                                onBackClick = { navController.popBackStack() },
                                playerViewModel = playerViewModel
                            )
                        }

                        clippedComposable("audio_quality_settings") {
                            AudioQualitySettingsScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigateToDrmExplanation = { navController.navigate("drm_explanation") },
                                onNavigateToEqualizer = { navController.navigate("equalizer") },
                                playerViewModel = playerViewModel
                            )
                        }

                        clippedComposable("equalizer") {
                            com.alananasss.kittytune.ui.player.audio.EqualizerScreen(
                                viewModel = playerViewModel,
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("audio_transitions_settings") {
                            AudioTransitionsSettingsScreen(
                                onBackClick = { navController.popBackStack() },
                                playerViewModel = playerViewModel
                            )
                        }

                        clippedComposable("audio_sleep_settings") {
                            AudioSleepTimerSettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("pet_settings") {
                            com.alananasss.kittytune.ui.profile.PetSettingsScreen(onBackClick = { navController.popBackStack() })
                        }

                        clippedComposable("haptic_settings") {
                            com.alananasss.kittytune.ui.profile.HapticSettingsScreen(
                                onBackClick = { navController.popBackStack() },
                                playerViewModel = playerViewModel
                            )
                        }

                        clippedComposable("content_filter_settings") {
                            com.alananasss.kittytune.ui.profile.BlockedContentSettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("drm_explanation") {
                            DrmExplanationScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("lyrics_settings") {
                            LyricsSettingsScreen({ navController.popBackStack() }, playerViewModel, onOpenTranslation = { navController.navigate("translation_settings") })
                        }

                        clippedComposable("translation_settings") {
                            com.alananasss.kittytune.ui.profile.TranslationSettingsScreen({ navController.popBackStack() }, playerViewModel)
                        }

                        clippedComposable("local_media_settings") {
                            LocalMediaSettingsScreen { navController.popBackStack() }
                        }

                        clippedComposable("appearance_settings") {
                            AppearanceSettingsScreen(
                                onNavigateToAppIconSettings = { navController.navigate("app_icon_settings") },
                                onBackClick = { navController.popBackStack() },
                            )
                        }

                        clippedComposable("widget_settings") {
                            com.alananasss.kittytune.ui.profile.WidgetSettingsScreen(
                                onNavigateToWidgetConfig = {
                                    val intent = android.content.Intent(context, com.alananasss.kittytune.ui.widget.WidgetConfigActivity::class.java)
                                    context.startActivity(intent)
                                },
                                onNavigateToPetSettings = { navController.navigate("pet_settings") },
                                onBackClick = { navController.popBackStack() },
                            )
                        }

                        clippedComposable("covers_settings") {
                            com.alananasss.kittytune.ui.profile.CoversSettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("home_screen_settings") {
                            com.alananasss.kittytune.ui.profile.HomeScreenSettingsScreen(
                                onOpenCustomizer = { navController.navigate("home_design_settings") },
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("library_settings") {
                            com.alananasss.kittytune.ui.profile.LibrarySettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("mini_player_settings") {
                            com.alananasss.kittytune.ui.profile.MiniPlayerSettingsScreen(
                                isTablet = isTablet,
                                playerViewModel = playerViewModel,
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("search_results_settings") {
                            com.alananasss.kittytune.ui.profile.SearchResultsSettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("history_settings") {
                            com.alananasss.kittytune.ui.profile.HistorySettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("home_design_settings") {
                            com.alananasss.kittytune.ui.home.HomeCustomizerScreen(
                                homeViewModel = homeViewModel,
                                playerViewModel = playerViewModel,
                                onBackClick = { navController.popBackStack() },
                            )
                        }

                        clippedComposable("app_icon_settings") {
                            AppIconSettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("bottom_bar_settings") {
                            BottomBarSettingsScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigateToFabSettings = { navController.navigate("fab_settings") },
                                onNavigateToTabletSettings = { navController.navigate("tablet_interface_settings") },
                                isTablet = isTablet,
                                playerViewModel = playerViewModel
                            )
                        }

                        clippedComposable("tablet_interface_settings") {
                            TabletInterfaceSettingsScreen(
                                isTablet = isTablet,
                                onBackClick = { navController.popBackStack() },
                            )
                        }

                        clippedComposable("fab_settings") {
                            FabSettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("color_palette") {
                            com.alananasss.kittytune.ui.customize.ThemeColorsScreen(onBackClick = { navController.popBackStack() })
                        }

                        clippedComposable("wallpaper_settings") {
                            com.alananasss.kittytune.ui.customize.WallpaperScreen(onBackClick = { navController.popBackStack() })
                        }

                        clippedComposable("my_themes") {
                            com.alananasss.kittytune.ui.customize.MyThemesScreen(onBackClick = { navController.popBackStack() })
                        }

                        clippedComposable("about") {
                            AboutScreen(
                                onBackClick = { navController.popBackStack() },
                                onLicensesClick = { navController.navigate("licenses") },
                                onCreditsClick = { navController.navigate("credits") }
                            )
                        }

                        clippedComposable("credits") {
                            CreditsScreen(onBackClick = { navController.popBackStack() })
                        }

                        clippedComposable("licenses") {
                            LicensesScreen(onBackClick = { navController.popBackStack() })
                        }

                        clippedComposable("storage") {
                            StorageScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigateToPlaylist = { route -> navController.navigate(route) },
                                onNavigateToDownloads = { tab -> navController.navigate("storage_downloads?tab=$tab") }
                            )
                        }

                        clippedComposable(
                            route = "storage_downloads?tab={tab}",
                            arguments = listOf(
                                navArgument("tab") {
                                    type = NavType.IntType
                                    defaultValue = 0
                                }
                            )
                        ) { backStackEntry ->
                            val tab = backStackEntry.arguments?.getInt("tab") ?: 0
                            StorageDownloadsScreen(
                                initialTab = tab,
                                onBackClick = { navController.popBackStack() },
                                onNavigateToPlaylist = { route -> navController.navigate(route) }
                            )
                        }

                        clippedComposable("discord_settings") {
                            DiscordSettingsScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigateToLogin = { navController.navigate("discord_login") }
                            )
                        }

                        clippedComposable("discord_login") {
                            DiscordLoginScreen(
                                onBackClick = { navController.popBackStack() },
                                onLoginSuccess = {
                                    navController.popBackStack()
                                }
                            )
                        }

                        clippedComposable("sync_settings") {
                            SyncSettingsScreen(
                                navController = navController,
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("sync_devices_settings") {
                            SyncDevicesScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("sync_options_settings") {
                            SyncOptionsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("sync_advanced_settings") {
                            SyncAdvancedScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("proxy_settings") {
                            ProxySettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("zapret_settings") {
                            ZapretSettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("telemetry_settings") {
                            com.alananasss.kittytune.ui.profile.TelemetrySettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("player_design_settings") {
                            PlayerCustomizationScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("sharing_settings") {
                            com.alananasss.kittytune.ui.profile.SharingSettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("misc_general_settings") {
                            MiscGeneralSettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("developer_options") {
                            com.alananasss.kittytune.ui.profile.DeveloperOptionsScreen(
                                viewModel = playerViewModel,
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("accounts_settings") {
                            AccountsSettingsScreen(
                                currentUser = homeViewModel.userProfile,
                                onBackClick = { navController.popBackStack() },
                                onNavigateToSoundCloud = { navController.navigate("soundcloud_account_settings") },
                                onNavigateToVk = { navController.navigate("vk_account_settings") },
                                onNavigateToDiscord = { navController.navigate("discord_settings") },
                                onNavigateToProviderOrder = { navController.navigate("provider_order_settings") },
                                onNavigateToQobuz = { navController.navigate("qobuz_settings") },
                                onNavigateToTidal = { navController.navigate("tidal_settings") },
                                onNavigateToDeezer = { navController.navigate("deezer_settings") },
                                onNavigateToYoutubeMusic = { navController.navigate("ytmusic_account") }
                            )
                        }

                        clippedComposable("ytmusic_account") {
                            com.alananasss.kittytune.ui.profile.integrations.YoutubeMusicScreen(onBackClick = { navController.popBackStack() })
                        }

                        clippedComposable("provider_order_settings") {
                            ProviderOrderScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("qobuz_settings") {
                            QobuzSettingsScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigateToLogin = { navController.navigate("qobuz_login") }
                            )
                        }

                        clippedComposable("qobuz_login") {
                            QobuzLoginScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("tidal_settings") {
                            TidalSettingsScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigateToLogin = { navController.navigate("tidal_login") }
                            )
                        }

                        clippedComposable("deezer_settings") {
                            DeezerSettingsScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigateToLogin = { navController.navigate("deezer_login") }
                            )
                        }

                        clippedComposable("deezer_login") {
                            DeezerLoginScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("tidal_login") {
                            TidalLoginScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        clippedComposable("soundcloud_account_settings") {
                            SoundCloudAccountSettingsScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigateToLogin = { navController.navigate(Screen.Login.route) },
                                onNavigateToProfile = { userId ->
                                    navController.navigate("profile/$userId")
                                },
                                onNavigateToNotifications = { navController.navigate("notifications") },
                                onAccountDeleted = {
                                    navController.navigate(Screen.Welcome.route) { popUpTo(0) { inclusive = true } }
                                    homeViewModel.loadData()
                                }
                            )
                        }

                        clippedComposable("vk_account_settings") {
                            VkAccountSettingsScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigateToWebViewLogin = { navController.navigate("vk_login") }
                            )
                        }

                        clippedComposable("vk_login") {
                            VkLoginScreen(
                                onBackClick = { navController.popBackStack() },
                                onLoginSuccess = { navController.popBackStack() }
                            )
                        }

                        }
                    }
                    // A multi-page settings exit reveals the original app screen on commit.
                    BackHandler(enabled = closeSettings) {
                        settingsBackDestination?.let { navController.popBackStack(it, inclusive = false) }
                    }

                var bottomBarsHeight by remember { mutableIntStateOf(0) }
                com.alananasss.kittytune.ui.player.PlaylistAddBar(playerViewModel, bottomBarsHeight)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .onSizeChanged { bottomBarsHeight = it.height }
                        .semantics { }
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = {})
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = (playerViewModel.showDismissUndoBar || playerViewModel.showAiSkipUndoBar || playerViewModel.showQueueArchivedUndoBar) && showBottomUi && !isFullScreenRoute,
                        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        if (playerViewModel.showQueueArchivedUndoBar) {
                            com.alananasss.kittytune.ui.player.pixel.DismissUndoBar(
                                text = stringResource(R.string.queue_archived_message),
                                onUndo = { playerViewModel.undoQueueArchived() },
                                onClose = { playerViewModel.hideQueueArchivedUndoBar() }
                            )
                        } else if (playerViewModel.showAiSkipUndoBar) {
                            val trackTitle = playerViewModel.aiSkippedTrack?.title
                            val baseMsg = stringResource(R.string.ai_skip_undo_message)
                            val displayText = if (!trackTitle.isNullOrBlank()) "$baseMsg • $trackTitle" else baseMsg
                            com.alananasss.kittytune.ui.player.pixel.DismissUndoBar(
                                text = displayText,
                                onUndo = { playerViewModel.undoAiSkip() },
                                onClose = { playerViewModel.hideAiSkipUndoBar() }
                            )
                        } else {
                            com.alananasss.kittytune.ui.player.pixel.DismissUndoBar(
                                onUndo = { playerViewModel.undoDismissMiniPlayer() },
                                onClose = { playerViewModel.hideDismissUndoBar() }
                            )
                        }
                    }

                    // Regular bottom bar for phones (or tablets with a bottom dock)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = (windowSizeInfo.showPhoneBottomBar || (windowSizeInfo.showTabletDock && !showTabletLeftRail)) && showBottomUi && !isFullScreenRoute,
                        enter = slideInVertically(initialOffsetY = { it }),
                        exit = slideOutVertically(targetOffsetY = { it }),
                    ) {
                        if (showClassicTabletDock) {
                            com.alananasss.kittytune.ui.navigation.TabletBottomDock(
                                tabs = tabs,
                                selectedRoute = selectedRoute,
                                onTabSelected = onTabSelected,
                                onFabClick = onFabClick,
                                fabIcon = fabIcon,
                                fabLabel = fabLabel,
                                playerViewModel = playerViewModel,
                                onPlayerClick = openMiniPlayer,
                                showLabels = showNavLabels,
                            )
                        } else KittyUnifiedBottomBar(
                            tabs = tabs,
                            selectedRoute = selectedRoute,
                            onTabSelected = onTabSelected,
                            onFabClick = onFabClick,
                            fabIcon = fabIcon,
                            playerViewModel = playerViewModel,
                            onPlayerClick = openMiniPlayer,
                            style = bottomMenuStyle,
                            blurEnabled = actualBottomMenuBlurEnabled,
                            showSkipInMiniPlayer = true,
                            showLabels = showNavLabels,
                        )
                    }

                    // ONLY FOR TABLETS WITH A SIDE PANEL: floating mini player at the bottom, centered.
                    // The classic mini player is now the full width of the content area, with the same
                    // gestures as on the phone: a horizontal swipe dismisses it (with an "Undo"
                    // button) or switches the track — per the "Mini player swipe" setting.
                    // The mini player is always hidden on the feed tab.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showTabletLeftRail && isMiniPlayerVisible && !showTabletSidePlayer && showBottomUi &&
                                selectedRoute != Screen.Feed.route,
                        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    ) {
                        val miniPlayerStyle by prefs.miniPlayerStyleFlow().collectAsState(initial = prefs.getMiniPlayerStyle())
                        val miniPlayerShowCover by prefs.miniPlayerClassicShowCoverFlow().collectAsState(initial = prefs.getMiniPlayerClassicShowCover())
                        val miniPlayerCoverAsBackground by prefs.miniPlayerClassicCoverAsBackgroundFlow().collectAsState(initial = prefs.getMiniPlayerClassicCoverAsBackground())
                        val miniPlayerProgressFill by prefs.miniPlayerClassicProgressFillFlow().collectAsState(initial = prefs.getMiniPlayerClassicProgressFill())
                        val miniSwipeAction by prefs.miniPlayerSwipeActionFlow().collectAsState(initial = prefs.getMiniPlayerSwipeAction())
                        val miniConfiguration = LocalConfiguration.current
                        val miniHaptics = LocalHapticFeedback.current
                        val miniDensity = LocalDensity.current
                        val miniScreenWidthPx = remember(miniConfiguration, miniDensity) {
                            with(miniDensity) { miniConfiguration.screenWidthDp.dp.toPx() }
                        }
                        val miniOffset = remember { Animatable(0f) }
                        val miniDismissGestureHandler = rememberMiniPlayerDismissGestureHandler(
                            scope = scope,
                            density = miniDensity,
                            hapticFeedback = miniHaptics,
                            offsetAnimatable = miniOffset,
                            screenWidthPx = miniScreenWidthPx,
                            swipeAction = miniSwipeAction,
                            onDismiss = { playerViewModel.dismissMiniPlayerAndShowUndo() },
                            onDismissStarted = { playerViewModel.isMiniPlayerDismissing = true },
                            onSwipeNext = { playerViewModel.requestSkipNext() },
                            onSwipePrevious = { playerViewModel.smartPrevious() }
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 12.dp)
                        ) {
                            if (miniPlayerStyle == com.alananasss.kittytune.data.local.MiniPlayerStyle.MODERN) {
                                com.alananasss.kittytune.ui.player.KittyModernMiniPlayer(
                                    viewModel = playerViewModel,
                                    onPlayerClick = openMiniPlayer,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                val miniProgress = com.alananasss.kittytune.ui.navigation.rememberDockProgress(playerViewModel)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .shadow(6.dp, RoundedCornerShape(16.dp))
                                        .graphicsLayer {
                                            translationX = miniOffset.value
                                            alpha = if (miniSwipeAction == MiniPlayerSwipeAction.DISMISS) {
                                                (1f - (abs(miniOffset.value) / (miniScreenWidthPx * 0.85f))).coerceIn(0f, 1f)
                                            } else {
                                                (1f - (abs(miniOffset.value) / miniScreenWidthPx) * 0.35f).coerceIn(0.65f, 1f)
                                            }
                                        }
                                        .miniPlayerDismissHorizontalGesture(
                                            enabled = true,
                                            handler = miniDismissGestureHandler
                                        )
                                ) {
                                    com.alananasss.kittytune.ui.player.ClassicMiniPlayerContent(
                                        viewModel = playerViewModel,
                                        showCover = miniPlayerShowCover,
                                        coverAsBackground = miniPlayerCoverAsBackground,
                                        progressFill = miniPlayerProgressFill,
                                        onClick = openMiniPlayer,
                                        progress = miniProgress,
                                        showSkip = true,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                }

                if (animatedSidePanelWidth > 0.dp) {
                    Box(
                        modifier = Modifier
                            .width(animatedSidePanelWidth)
                            .fillMaxHeight()
                            .clipToBounds()
                            .alpha((animatedSidePanelWidth / sidePanelWidth).coerceIn(0f, 1f))
                            .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)),
                    ) {
                        com.alananasss.kittytune.ui.player.TabletSidePlayerPanel(
                            viewModel = playerViewModel,
                            onExpandFullScreen = {
                                playerViewModel.isSidePlayerOpen = false
                                playerViewModel.isPlayerExpanded = true
                            },
                            onClose = { playerViewModel.isSidePlayerOpen = false },
                            onNavigateToArtist = { artistId -> navController.navigate("profile/$artistId") },
                            modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(sidePanelWidth),
                        )
                    }
                }
            }
        }

        val navStackIds = navController.currentBackStack.collectAsState().value.map { it.id }
        BackHandler(enabled = ayuBackState.shouldVetoBack(navStackIds)) {
        }

        AnimatedVisibility(
            visible = playerViewModel.isPlayerExpanded,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(400, easing = FastOutSlowInEasing)
            ) + fadeIn(animationSpec = tween(400)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(350, easing = FastOutLinearInEasing)
            ) + fadeOut(animationSpec = tween(350)),
            modifier = Modifier.fillMaxSize()
        ) {
            PlayerScreen(
                viewModel = playerViewModel,
                onClose = { playerViewModel.isPlayerExpanded = false }
            )
        }

        AnimatedVisibility(
            visible = playerViewModel.showLyricsSheet,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(300)
            ) + fadeIn(animationSpec = tween(300)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(300)
            ) + fadeOut(animationSpec = tween(300)),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(10f)
        ) {
            LyricsScreen(
                viewModel = playerViewModel,
                onClose = {
                    playerViewModel.showLyricsSheet = false
                    playerViewModel.isSearchingLyrics = false
                }
            )
        }

        // The lyrics editor, over everything while it is open (desktop tester's list, 28, 29 and 87).
        Box(modifier = Modifier.fillMaxSize().zIndex(16f)) {
            com.alananasss.kittytune.ui.player.lyrics.editor.LyricsEditorHost(playerViewModel)
        }

        if (playerViewModel.isSearchingLyrics) {
            Box(modifier = Modifier.fillMaxSize().zIndex(15f)) {
                com.alananasss.kittytune.ui.player.lyrics.SearchLyricsDialog(
                    viewModel = playerViewModel,
                    onDismiss = { playerViewModel.isSearchingLyrics = false },
                )
            }
        }

        AnimatedVisibility(
            visible = playerViewModel.showEqualizerScreen,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(350, easing = FastOutSlowInEasing)
            ) + fadeIn(animationSpec = tween(350)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(300, easing = FastOutLinearInEasing)
            ) + fadeOut(animationSpec = tween(300)),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(20f)
        ) {
            com.alananasss.kittytune.ui.player.audio.EqualizerScreen(
                viewModel = playerViewModel,
                onBackClick = { playerViewModel.showEqualizerScreen = false }
            )
        }

        if (playerViewModel.showQueueHistorySheet) {
            com.alananasss.kittytune.ui.player.QueueHistorySheet(
                viewModel = playerViewModel,
                onDismiss = { playerViewModel.showQueueHistorySheet = false }
            )
        }

        if (playerViewModel.showMenuSheet) {
            com.alananasss.kittytune.ui.common.KittyModalBottomSheet(
                onDismissRequest = { playerViewModel.showMenuSheet = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                MenuSheetContent(playerViewModel)
                Spacer(Modifier.height(32.dp))
            }
        }

        if (playerViewModel.showPlaylistOptionsSheet) {
            playerViewModel.playlistForMenu?.let { menuPlaylist ->
                com.alananasss.kittytune.ui.common.KittyModalBottomSheet(
                    onDismissRequest = { playerViewModel.dismissPlaylistOptions() },
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                ) {
                    com.alananasss.kittytune.ui.library.PlaylistOptionsSheet(
                        playlistId = menuPlaylist.id,
                        playlistTitle = menuPlaylist.title.orEmpty(),
                        playlistCover = menuPlaylist.usableArtwork ?: menuPlaylist.artworkUrl,
                        tracks = menuPlaylist.tracks.orEmpty(),
                        isLocal = menuPlaylist.id < 0L,
                        shareUrl = menuPlaylist.permalinkUrl.orEmpty(),
                        playerViewModel = playerViewModel,
                        isFullyDownloaded = false,
                        isDownloading = false,
                        onDismiss = { playerViewModel.dismissPlaylistOptions() },
                        playlistSharing = menuPlaylist.sharing,
                        isAlbum = menuPlaylist.isRealAlbum,
                        playlistAuthorName = menuPlaylist.user?.username,
                        repostableId = menuPlaylist.id.takeIf {
                            val owner = menuPlaylist.user?.id ?: 0L
                            val link = menuPlaylist.permalinkUrl.orEmpty()
                            owner > 0L && owner != playerViewModel.currentUserId && link.contains("soundcloud.com/") &&
                                !link.contains("artist-stations") && !link.contains("track-stations")
                        },
                    )
                    Spacer(Modifier.height(32.dp))
                }
            }
        }

        if (playerViewModel.showAiDetectionSheet) {
            com.alananasss.kittytune.ui.player.ai.AiDetectionBottomSheet(
                viewModel = playerViewModel,
                onDismissRequest = { playerViewModel.showAiDetectionSheet = false },
                onOpenSettings = {
                    playerViewModel.showAiDetectionSheet = false
                    navController.navigate("content_filter_settings")
                }
            )
        }

        if (playerViewModel.showConnectSheet || playerViewModel.showConnectDialog) {
            com.alananasss.kittytune.ui.profile.PlaybackDevicesSheet(
                onDismissRequest = {
                    playerViewModel.showConnectSheet = false
                    playerViewModel.showConnectDialog = false
                }
            )
        }

        if (playerViewModel.showLiveListenSheet) {
            com.alananasss.kittytune.ui.together.LiveListenSheet(
                playerViewModel = playerViewModel,
                onOpenRoom = { roomCode ->
                    playerViewModel.isPlayerExpanded = false
                    navController.navigate("together_room/$roomCode")
                },
                onDismissRequest = { playerViewModel.showLiveListenSheet = false }
            )
        }

        playerViewModel.shareCardTrack?.let { cardTrack ->
            com.alananasss.kittytune.ui.share.ShareCardSheet(
                artwork = playerViewModel.shareCardArtwork,
                title = cardTrack.title ?: stringResource(R.string.untitled_track),
                artist = cardTrack.displayArtist.ifBlank { stringResource(R.string.unknown_artist) },
                trackId = cardTrack.id,
                trackUrl = cardTrack.permalinkUrl,
                lyrics = playerViewModel.shareCardLyrics,
                allLyrics = playerViewModel.shareCardAllLyrics,
                onDismiss = { playerViewModel.dismissShareCard() },
            )
        }

        if (playerViewModel.showAddToPlaylistSheet) {
            com.alananasss.kittytune.ui.common.KittyModalBottomSheet(
                onDismissRequest = { playerViewModel.showAddToPlaylistSheet = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                AddToPlaylistContent(playerViewModel)
                Spacer(Modifier.height(32.dp))
            }
        }

        if (playerViewModel.showDetailsSheet) {
            com.alananasss.kittytune.ui.common.KittyModalBottomSheet(
                onDismissRequest = { playerViewModel.showDetailsSheet = false },
                containerColor = MaterialTheme.colorScheme.surface,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
            ) {
                playerViewModel.selectedTrackForSheet?.let {
                    DetailsSheetContent(
                        it,
                        { playerViewModel.showDetailsSheet = false },
                        { playerViewModel.openComments() },
                        playerViewModel
                    )
                }
            }
        }

        if (playerViewModel.showCommentsSheet) {
            com.alananasss.kittytune.ui.common.KittyModalBottomSheet(
                onDismissRequest = { playerViewModel.showCommentsSheet = false },
                containerColor = MaterialTheme.colorScheme.surface,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                CommentsSheetContent(playerViewModel) {
                    playerViewModel.showCommentsSheet = false
                }
            }
        }

        if (showProfileMenu) {
            val tokenManager = remember { TokenManager(context) }
            val isGuest = tokenManager.isGuestMode()
            com.alananasss.kittytune.ui.common.KittyModalBottomSheet(
                onDismissRequest = { showProfileMenu = false },
                containerColor = MaterialTheme.colorScheme.surface,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                ProfileMenuSheet(
                    user = homeViewModel.userProfile,
                    isGuest = isGuest,
                    onDismiss = { showProfileMenu = false },
                    onViewProfile = {
                        homeViewModel.userProfile?.id?.let {
                            navController.navigate("profile/$it")
                        }
                    },
                    onAchievementsClick = { navController.navigate("achievements") },
                    onListeningStatsClick = { navController.navigate("listening_stats") },
                    onAlarmsClick = { navController.navigate("alarms") },
                    onKittyPetClick = { navController.navigate("pet_settings") },
                    onYearlyPlaybackClick = { navController.navigate("wrapped_hub") },
                    onMessagesClick = { navController.navigate("conversations") },
                    onNotificationsClick = { navController.navigate("notifications") },
                    onSettingsClick = { navController.navigate("settings") },
                    onLogoutClick = {
                        if (isGuest) {
                            navController.navigate(Screen.Login.route)
                        } else {
                            tokenManager.logout()
                            navController.navigate(Screen.Welcome.route) {
                                popUpTo(0) { inclusive = true }
                            }
                            homeViewModel.loadData()
                        }
                    }
                )
                Spacer(Modifier.height(32.dp))
            }
        }



        if (com.alananasss.kittytune.ui.account.AccountFarewell.shown) {
            com.alananasss.kittytune.ui.account.AccountDeletedDialog { com.alananasss.kittytune.ui.account.AccountFarewell.shown = false }
        }

        if (showCompletionScreen) {
            UltimateCompletionOverlay(onDismiss = { showCompletionScreen = false })
        }

        // One-time "what's new" carousel for people who updated (not fresh installs). It goes first;
        // the pet announcement, when someone is due both, waits until it is closed.
        var showWhatsNew by remember {
            mutableStateOf(com.alananasss.kittytune.ui.common.WhatsNew.shouldShow(context, prefs.isSetupCompleted()))
        }
        // Someone who opened the app from a Together invite (the website's "Open in KittyTune", a shared
        // link) came to listen: the announcements wait for a later launch instead of covering the room.
        var openedFromTogetherLink by remember { mutableStateOf(pendingTogetherCode != null) }
        LaunchedEffect(pendingTogetherCode) { if (pendingTogetherCode != null) openedFromTogetherLink = true }
        val petRoute = navController.currentDestination?.route
        val announcementBlocked = petRoute == Screen.Welcome.route || petRoute == Screen.Login.route ||
            updateStatus == UpdateStatus.AVAILABLE || updateStatus == UpdateStatus.DOWNLOADING ||
            openedFromTogetherLink || invitePromptCode != null || petRoute?.startsWith("together_room") == true
        if (showWhatsNew && !announcementBlocked) {
            com.alananasss.kittytune.ui.common.WhatsNewSheet(
                onDone = {
                    com.alananasss.kittytune.ui.common.WhatsNew.markSeen(context)
                    showWhatsNew = false
                },
                onAction = { action ->
                    com.alananasss.kittytune.ui.common.WhatsNew.markSeen(context)
                    showWhatsNew = false
                    when (action) {
                        com.alananasss.kittytune.ui.common.WhatsNewAction.TOGETHER -> navController.navigate("together")
                        com.alananasss.kittytune.ui.common.WhatsNewAction.DISCORD -> navController.navigate("discord_settings")
                    }
                }
            )
        }

        // One-time "new: kitty pet" announcement for people who updated (not fresh installs).
        var showPetAnnouncement by remember {
            mutableStateOf(com.alananasss.kittytune.ui.widget.pet.PetConfig.shouldAnnounce(context, prefs.isSetupCompleted()))
        }
        val petAnnouncementBlocked = announcementBlocked || showWhatsNew || petRoute == "pet_settings"
        if (showPetAnnouncement && !petAnnouncementBlocked) {
            com.alananasss.kittytune.ui.profile.pet.PetAnnouncementSheet(
                onAdopt = {
                    com.alananasss.kittytune.ui.widget.pet.PetConfig.markAnnounced(context)
                    showPetAnnouncement = false
                    navController.navigate("pet_settings")
                },
                onLater = {
                    com.alananasss.kittytune.ui.widget.pet.PetConfig.markAnnounced(context)
                    showPetAnnouncement = false
                }
            )
        }

        if (updateStatus == UpdateStatus.AVAILABLE || updateStatus == UpdateStatus.DOWNLOADING) {
            Dialog(
                onDismissRequest = {
                    if (updateStatus != UpdateStatus.DOWNLOADING) {
                        UpdateManager.dismiss()
                    }
                },
                properties = DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false
                )
            ) {
                UpdateScreen(
                    release = releaseInfo,
                    status = updateStatus,
                    progress = downloadProgress,
                    totalSize = totalDownloadSize,
                    isDownloaded = isUpdateDownloaded,
                    onDownload = {
                        scope.launch { UpdateManager.downloadUpdate(context.applicationContext) }
                    },
                    onForceRedownload = {
                        scope.launch { UpdateManager.downloadUpdate(context.applicationContext, forceRedownload = true) }
                    },
                    onDismiss = {
                        UpdateManager.dismiss()
                    },
                    onBack = {
                        UpdateManager.dismiss()
                    }
                )
            }
        }

        // "Like everything" asks for confirmation no matter where the request comes from (album or playlist):
        // a single host here, above the window.
        com.alananasss.kittytune.ui.library.LikeAllPromptHost()
        com.alananasss.kittytune.ui.library.PlaylistRepostHost()
        com.alananasss.kittytune.ui.library.DownloadPromptHost()

        // "Eat this playlist": the snake game, asked from any playlist menu or the wave card,
        // one host above the window.
        com.alananasss.kittytune.ui.game.SnakeGameHost(playerViewModel)
        com.alananasss.kittytune.ui.game.ArcadeHost(playerViewModel)

        if (playerViewModel.showSelectArtistDialog) {
            SelectArtistDialog(viewModel = playerViewModel)
        }

        if (playerViewModel.showConfirmEmailDialog) {
            AlertDialog(
                onDismissRequest = { playerViewModel.dismissConfirmEmailDialog() },
                title = { Text(stringResource(R.string.confirm_primary_email_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.confirm_primary_email_body))
                        playerViewModel.confirmEmailErrorMessage?.let { errorMsg ->
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { playerViewModel.resendConfirmationEmail() },
                        enabled = !playerViewModel.isResendingConfirmationEmail
                    ) {
                        if (playerViewModel.isResendingConfirmationEmail) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(stringResource(R.string.btn_resend_email_confirmation))
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { playerViewModel.dismissConfirmEmailDialog() },
                        enabled = !playerViewModel.isResendingConfirmationEmail
                    ) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        }

        AnimatedVisibility(
            visible = currentNotification != null,
            enter = slideInVertically(
                initialOffsetY = { -it },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            ) + fadeIn(
                animationSpec = tween(300)
            ) + scaleIn(
                initialScale = 0.8f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            ),
            exit = slideOutVertically(
                targetOffsetY = { -it },
                animationSpec = tween(durationMillis = 300, easing = FastOutLinearInEasing)
            ) + fadeOut(
                animationSpec = tween(durationMillis = 200)
            ) + scaleOut(
                targetScale = 0.8f,
                animationSpec = tween(durationMillis = 300)
            ),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 12.dp)
                .zIndex(11f)
                .shadow(elevation = 8.dp, shape = CircleShape, spotColor = Color.Black)
        ) {
            animatingNotification?.let {
                AchievementPopup(notification = it)
            }
        }

        // Above the full-screen player, which would otherwise hide every message.
        Box(
            modifier = Modifier
                .zIndex(14f)
                .fillMaxSize()
                .padding(bottom = snackbarPadding),
            contentAlignment = Alignment.BottomCenter
        ) {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    // A message with a button runs on two lines: a pill would clip it.
                    shape = if (data.visuals.actionLabel != null) RoundedCornerShape(24.dp) else CircleShape,
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .widthIn(max = 400.dp)
                )
            }
        }
        com.alananasss.kittytune.ui.together.TogetherReactionOverlay(Modifier.zIndex(1f))

        // "Share" with its short-link and "show it's me" choices, and who shared an opened link.
        com.alananasss.kittytune.ui.share.ShareLinkDialogHost()
        com.alananasss.kittytune.ui.share.SharedByNoticeHost(
            onOpenProfile = { id -> playerViewModel.navigateToArtist(id) },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .zIndex(12f),
        )

        invitePromptCode?.let { promptCode ->
            com.alananasss.kittytune.ui.together.TogetherInviteSheet(
                code = promptCode,
                onJoinAndListen = { code, nickname ->
                    com.alananasss.kittytune.data.together.Together.joinAndListen(code, nickname)?.let { joined ->
                        invitePromptCode = null
                        playerViewModel.isPlayerExpanded = false
                        navController.navigate("together_room/${joined.code}") {
                            launchSingleTop = true
                        }
                    }
                },
                onOpenRoomOnly = { viewCode ->
                    invitePromptCode = null
                    playerViewModel.isPlayerExpanded = false
                    com.alananasss.kittytune.data.together.Together.join(viewCode)
                    navController.navigate("together_room/$viewCode") {
                        launchSingleTop = true
                    }
                },
                onDismissRequest = { invitePromptCode = null },
            )
        }

        com.alananasss.kittytune.ui.messages.SendToOverlay(playerViewModel.currentUserId)
        }
    }
}


