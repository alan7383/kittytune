package com.alananasss.kittytune

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.edit
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.alananasss.kittytune.data.AchievementManager
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.HistoryRepository
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.ListeningStatsRepository
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.RepostRepository
import com.alananasss.kittytune.data.SessionManager
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.UpdateManager
import com.alananasss.kittytune.data.local.AppThemeMode
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.ui.MainScreen
import com.alananasss.kittytune.ui.theme.SoundTuneTheme
import com.alananasss.kittytune.utils.Config
import com.alananasss.kittytune.utils.LocaleUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.YouTubeLocale

    class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        com.alananasss.kittytune.data.PlaybackVisibility.started()
    }

    override fun onStop() {
        com.alananasss.kittytune.data.PlaybackVisibility.stopped()
        super.onStop()
    }


        private val legacyMusicPermission = registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) com.alananasss.kittytune.data.PublicDownloadMigration.schedule(applicationContext)
        }

        private var rawBaseContext: Context? = null
        private var startupComplete = false
        private var startupDrawGate: android.view.ViewTreeObserver.OnPreDrawListener? = null
        private var startupIntent: Intent? = null
        private var startupReadTogether = true
        private val pendingStartupIntents = java.util.ArrayDeque<Intent>()

        fun getPrintManager(): android.print.PrintManager? =
            rawBaseContext?.getSystemService(android.print.PrintManager::class.java)

        override fun attachBaseContext(newBase: Context) {
            rawBaseContext = newBase
            super.attachBaseContext(LocaleUtils.updateBaseContextLocale(newBase))
        }

        private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "dynamic_theme_enabled" || key == "track_dynamic_theme_enabled" || key == "app_theme_mode" || key == "pure_black_enabled" ||
                key == "custom_font_enabled" || key?.startsWith("font_") == true ||
                key == "key_color" || key == "color_style" || key == "color_spec" || key?.startsWith("theme_") == true) {
                refreshThemeState()
            }
        }

        private lateinit var preferences: PlayerPreferences
        private lateinit var sharedPrefs: SharedPreferences

        private var themeModeState by mutableStateOf(AppThemeMode.SYSTEM)
        private var dynamicColorState by mutableStateOf(true)
        private var trackDynamicColorState by mutableStateOf(false)
        private var pureBlackState by mutableStateOf(false)
        private var keyColorState by mutableIntStateOf(0)
        private var colorStyleState by mutableStateOf("Expressive")
        private var colorSpecState by mutableStateOf("SPEC_2025")
        private var paletteState by mutableStateOf<String?>(null)
        private var darkSlotsState by mutableStateOf<com.alananasss.kittytune.data.theme.SlotColors>(emptyMap())
        private var lightSlotsState by mutableStateOf<com.alananasss.kittytune.data.theme.SlotColors>(emptyMap())

        private val _shouldOpenSearch = MutableStateFlow(false)
        private val shouldOpenSearch = _shouldOpenSearch.asStateFlow()
        private val _initialSearchQuery = MutableStateFlow<String?>(null)
        private val initialSearchQuery = _initialSearchQuery.asStateFlow()
        private val _pendingTogetherCode = MutableStateFlow<String?>(null)
        private val pendingTogetherCode = _pendingTogetherCode.asStateFlow()
        private var showPopups by mutableStateOf(false)
        private var customFontEnabledState by mutableStateOf(false)
        private var fontWghtState by mutableIntStateOf(400)
        private var fontWdthState by mutableFloatStateOf(100f)
        private var fontSlntState by mutableFloatStateOf(0f)
        private var fontRondState by mutableFloatStateOf(0f)
        private var fontGradState by mutableFloatStateOf(0f)
        private var fontOpszState by mutableFloatStateOf(14f)

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            // Only prewarm for an Activity launch, not widget/background-only processes.
            LikeRepository.preload(applicationContext)

            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            )

            // Enforce edge-to-edge contrast policies for Q+
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                window.isStatusBarContrastEnforced = false
                @Suppress("DEPRECATION")
                window.isNavigationBarContrastEnforced = false
            }

            Config.init(applicationContext)
            com.alananasss.kittytune.audio.haptics.HapticUtil.initialize(applicationContext)
            _pendingTogetherCode.value = savedInstanceState?.getString("pending_together_code")
            @Suppress("DEPRECATION")
            val restoredInitialIntent = savedInstanceState?.getParcelable<Intent>("startup_initial_intent")
            startupIntent = restoredInitialIntent ?: intent
            startupReadTogether = savedInstanceState?.getBoolean("startup_read_together", false) ?: true
            @Suppress("DEPRECATION")
            val restoredIntents = savedInstanceState?.getParcelableArrayList<Intent>("startup_pending_intents")
            restoredIntents?.let { pendingStartupIntents.addAll(it) }
            // Keep the existing launch window until the original screen is ready; IO
            // remains asynchronous without introducing an empty-library/blank first frame.
            val content = findViewById<android.view.View>(android.R.id.content)
            startupDrawGate = object : android.view.ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (!startupComplete) return false
                    content.viewTreeObserver.removeOnPreDrawListener(this)
                    startupDrawGate = null
                    return true
                }
            }.also { content.viewTreeObserver.addOnPreDrawListener(it) }
            lifecycleScope.launch {
                // Keep parsing and DB store setup off Main so early Connect commands and the first
                // UI frame share one initialized persistence graph without double-loading stores.
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    KittyTuneApp.instance.ensurePlayerDependencies()
                }
                completeStartup(savedInstanceState)
            }
        }

        private fun completeStartup(savedInstanceState: Bundle?) {
            AchievementManager.resetSessionAchievements()

            preferences = PlayerPreferences(applicationContext)
            sharedPrefs = applicationContext.getSharedPreferences("player_state", MODE_PRIVATE)
            sharedPrefs.registerOnSharedPreferenceChangeListener(prefsListener)

            val migrationKey = "lyrics_button_default_forced_v1"
            if (!sharedPrefs.getBoolean(migrationKey, false)) {
                preferences.setShowLyricsButtonEnabled(true)
                sharedPrefs.edit { putBoolean(migrationKey, true) }
            }

            refreshThemeState()

            _pendingTogetherCode.value = savedInstanceState?.getString("pending_together_code")
            startupComplete = true
            if (Build.VERSION.SDK_INT < 29 &&
                !com.alananasss.kittytune.data.PublicMusicDownloads.available(this) &&
                !sharedPrefs.getBoolean("legacy_public_music_permission_requested", false)) {
                sharedPrefs.edit().putBoolean("legacy_public_music_permission_requested", true).apply()
                legacyMusicPermission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
            handleIntent(startupIntent, readTogetherInvite = startupReadTogether)
            while (pendingStartupIntents.isNotEmpty()) handleIntent(pendingStartupIntents.removeFirst())
            startupIntent = null
            com.alananasss.kittytune.ui.common.LauncherShortcuts.publish(applicationContext)

            val activeLocale = LocaleUtils.getLocale(this)
            YouTube.locale = YouTubeLocale(
                gl = activeLocale.country.ifBlank { "US" },
                hl = activeLocale.language.ifBlank { "en" }
            )
            lifecycleScope.launch {
                YouTube.visitorData().onSuccess {
                    YouTube.visitorData = it
                }
            }

            setContent {
                val openSearchState by shouldOpenSearch.collectAsState()
                val initialQueryState by initialSearchQuery.collectAsState()
                val pendingTogetherState by pendingTogetherCode.collectAsState()
                val scope = rememberCoroutineScope()
                val lifecycleOwner = LocalLifecycleOwner.current

                // Global lifecycle observer to sync data when app comes to foreground
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            val tokenManager = TokenManager(applicationContext)
                            val hasToken = !tokenManager.getAccessToken().isNullOrEmpty()
                            if (hasToken && !tokenManager.isGuestMode()) {
                                scope.launch {
                                    SessionManager.requestSessionRefresh(
                                        context = applicationContext,
                                        force = tokenManager.shouldRefreshAccessToken()
                                    )
                                    // Refresh reposts and followings on resume (both deduplicated / cooldown-gated)
                                    RepostRepository.refreshReposts()
                                    DownloadManager.refreshFollowings()
                                    com.alananasss.kittytune.ui.widget.LikesWidget.refresh(applicationContext)
                                    com.alananasss.kittytune.ui.widget.CommunityWidget.refresh(applicationContext)
                                    com.alananasss.kittytune.ui.widget.MusicWidget.update(applicationContext, force = true)
                                }
                            }
                            // Refresh settings state in case changed outside compose
                            showPopups = preferences.getAchievementPopupsEnabled()
                            AchievementManager.checkDailyStreak()
                            com.alananasss.kittytune.ui.common.LauncherShortcuts.publish(applicationContext)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                val dynamicTypography = com.alananasss.kittytune.ui.theme.getDynamicTypography(
                    customFontEnabledState, fontWghtState, fontWdthState, fontSlntState, fontRondState, fontGradState, fontOpszState
                )

                val activeKeyColor = com.alananasss.kittytune.ui.theme.ThemeState.previewKeyColor ?: keyColorState

                SoundTuneTheme(
                    themeMode = themeModeState,
                    dynamicColor = dynamicColorState,
                    trackDynamicColor = trackDynamicColorState,
                    pureBlack = pureBlackState,
                    keyColor = activeKeyColor,
                    colorStyle = colorStyleState,
                    colorSpec = colorSpecState,
                    palette = paletteState,
                    darkSlots = darkSlotsState,
                    lightSlots = lightSlotsState,
                    typography = dynamicTypography
                ) {
                    val currentHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
                    val currentContext = androidx.compose.ui.platform.LocalContext.current
                    val gatedHaptics = remember(currentHaptics, currentContext) {
                        com.alananasss.kittytune.audio.haptics.HapticUtil.gate(
                            currentContext,
                            currentHaptics
                        )
                    }
                    CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalHapticFeedback provides gatedHaptics
                    ) {
                        LaunchedEffect(Unit) {
                            if (preferences.getAutoUpdateEnabled()) {
                                UpdateManager.checkForUpdate(applicationContext, isManual = false)
                            }
                        }

                        // Main App Content
                        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            com.alananasss.kittytune.ui.theme.ProvideWallpaper { MainScreen(
                                shouldOpenSearch = openSearchState,
                                initialSearchQuery = initialQueryState,
                                onSearchHandled = {
                                    _shouldOpenSearch.value = false
                                    _initialSearchQuery.value = null
                                },
                                pendingTogetherCode = pendingTogetherState,
                                onTogetherHandled = {
                                    _pendingTogetherCode.value = null
                                }
                            ) }
                            com.alananasss.kittytune.ui.common.CoverViewerOverlay()
                        }
                    }
                }
            }
        }

        public override fun onNewIntent(intent: Intent) {
            super.onNewIntent(intent)
            setIntent(intent)
            if (startupComplete) handleIntent(intent) else pendingStartupIntents.addLast(intent)
        }

        override fun onSaveInstanceState(outState: Bundle) {
            super.onSaveInstanceState(outState)
            outState.putString("pending_together_code", _pendingTogetherCode.value)
            if (!startupComplete) {
                outState.putParcelable("startup_initial_intent", startupIntent)
                outState.putBoolean("startup_read_together", startupReadTogether)
                outState.putParcelableArrayList("startup_pending_intents", ArrayList(pendingStartupIntents))
            }
        }

        private fun handleIntent(intent: Intent?, readTogetherInvite: Boolean = true) {
            if (intent == null) return

            val action = intent.action

            // 1. Voice search / Media play from search (Google Assistant, Android Auto, Gemini)
            val isMediaPlayFromSearch = action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH ||
                    action == "android.media.action.MEDIA_PLAY_FROM_SEARCH" ||
                    action == "android.intent.action.MEDIA_SEARCH"

            val queryFromSearch = intent.getStringExtra(SearchManager.QUERY)
                ?: intent.getStringExtra("query")
                ?: intent.getStringExtra(MediaStore.EXTRA_MEDIA_TITLE)
                ?: intent.getStringExtra(MediaStore.EXTRA_MEDIA_ARTIST)

            val openSearch = intent.getBooleanExtra("open_search", false) || isMediaPlayFromSearch
            if (openSearch) {
                if (!queryFromSearch.isNullOrBlank()) {
                    _initialSearchQuery.value = queryFromSearch
                }
                _shouldOpenSearch.value = true
                intent.removeExtra("open_search")
            }

            when (action) {
                com.alananasss.kittytune.ui.common.LauncherShortcuts.ACTION_SHORTCUT_SEARCH -> {
                    com.alananasss.kittytune.ui.common.LauncherShortcuts.reportUsed(
                        applicationContext,
                        com.alananasss.kittytune.ui.common.LauncherShortcuts.ID_SEARCH
                    )
                    _shouldOpenSearch.value = true
                    intent.action = null
                }
                com.alananasss.kittytune.ui.common.LauncherShortcuts.ACTION_SHORTCUT_PLAY_LIKES -> {
                    com.alananasss.kittytune.ui.common.LauncherShortcuts.reportUsed(
                        applicationContext,
                        com.alananasss.kittytune.ui.common.LauncherShortcuts.ID_PLAY_LIKES
                    )
                    intent.action = null
                    handleShortcutPlayLikes()
                }
                com.alananasss.kittytune.ui.common.LauncherShortcuts.ACTION_SHORTCUT_CHANGE_APP_ICON -> {
                    com.alananasss.kittytune.ui.common.LauncherShortcuts.reportUsed(
                        applicationContext,
                        com.alananasss.kittytune.ui.common.LauncherShortcuts.ID_CHANGE_APP_ICON
                    )
                    intent.action = null
                    lifecycleScope.launch {
                        KittyTuneApp.instance.ensurePlayerDependencies()
                        KittyTuneApp.instance.playerViewModel.navigateToPlaylistId = "app_icon_settings"
                    }
                }
                com.alananasss.kittytune.ui.search.ProcessTextSearchActivity.ACTION_PLAY_TRACK,
                com.alananasss.kittytune.ui.search.ProcessTextSearchActivity.ACTION_PLAY_NEXT -> {
                    val isQueueNext = action == com.alananasss.kittytune.ui.search.ProcessTextSearchActivity.ACTION_PLAY_NEXT
                    val trackId = intent.getLongExtra(
                        com.alananasss.kittytune.ui.search.ProcessTextSearchActivity.EXTRA_TRACK_ID,
                        0L
                    )
                    val trackJson = intent.getStringExtra(
                        com.alananasss.kittytune.ui.search.ProcessTextSearchActivity.EXTRA_TRACK_JSON
                    )
                    intent.action = null
                    intent.removeExtra(com.alananasss.kittytune.ui.search.ProcessTextSearchActivity.EXTRA_TRACK_ID)
                    intent.removeExtra(com.alananasss.kittytune.ui.search.ProcessTextSearchActivity.EXTRA_TRACK_JSON)
                    handleProcessTextTrackAction(trackId, trackJson, queueNext = isQueueNext)
                }
                com.alananasss.kittytune.ui.search.ProcessTextSearchActivity.ACTION_OPEN_DESTINATION -> {
                    val destination = intent.getStringExtra(
                        com.alananasss.kittytune.ui.search.ProcessTextSearchActivity.EXTRA_DESTINATION
                    )
                    intent.action = null
                    intent.removeExtra(com.alananasss.kittytune.ui.search.ProcessTextSearchActivity.EXTRA_DESTINATION)
                    if (!destination.isNullOrBlank()) {
                        lifecycleScope.launch {
                            KittyTuneApp.instance.ensurePlayerDependencies()
                            KittyTuneApp.instance.playerViewModel.navigateToPlaylistId = destination
                        }
                    }
                }
            }

            if (intent.getBooleanExtra(com.alananasss.kittytune.data.alarm.AlarmCenter.EXTRA_OPEN_ALARMS, false)) {
                KittyTuneApp.instance.playerViewModel.navigateToPlaylistId = "alarms"
                intent.removeExtra(com.alananasss.kittytune.data.alarm.AlarmCenter.EXTRA_OPEN_ALARMS)
            }

            intent.getStringExtra(com.alananasss.kittytune.data.notifications.AppNotifiers.EXTRA_OPENS)?.let {
                KittyTuneApp.instance.playerViewModel.navigateToPlaylistId = it
                intent.removeExtra(com.alananasss.kittytune.data.notifications.AppNotifiers.EXTRA_OPENS)
            }

            intent.getStringExtra(com.alananasss.kittytune.ui.widget.LikesWidget.ACTION_KEY)?.let { widgetAction ->
                val trackId = intent.getLongExtra(com.alananasss.kittytune.ui.widget.LikesWidget.EXTRA_TRACK_ID, 0L)
                val userId = intent.getLongExtra(com.alananasss.kittytune.ui.widget.LikesWidget.EXTRA_USER_ID, 0L)
                intent.removeExtra(com.alananasss.kittytune.ui.widget.LikesWidget.ACTION_KEY)
                intent.removeExtra(com.alananasss.kittytune.ui.widget.LikesWidget.EXTRA_TRACK_ID)
                intent.removeExtra(com.alananasss.kittytune.ui.widget.LikesWidget.EXTRA_USER_ID)
                handleWidgetNavigationAction(widgetAction, trackId, userId)
            }

            // 2. Capture Listen Along deep links, SoundCloud OAuth callback redirects & gem imports
            val data = intent.data
            if (data != null) {
                val togetherCode = com.alananasss.kittytune.data.together.TogetherLinks.extractCodeFromUri(data)
                if (togetherCode != null) {
                    if (readTogetherInvite) _pendingTogetherCode.value = togetherCode
                    return
                }

                // The end of SoundCloud's payment page for supporting an artist.
                if (data.scheme == "soundcloud" && data.host == "creator-commerce") {
                    KittyTuneApp.instance.playerViewModel.artistSupport.onReturn(data.toString())
                    intent.data = null
                    return
                }

                // The end of its page for buying a track.
                if (data.scheme == "soundcloud" && data.host == "paid-download") {
                    KittyTuneApp.instance.playerViewModel.trackSupport.onReturn(data.toString())
                    intent.data = null
                    return
                }

                // A SoundCloud link (track, playlist, profile, on.soundcloud.com short link, or the
                // official app's soundcloud:// uri) opens in KittyTune through the search, which
                // resolves it like a pasted link. Login callbacks keep their own handling below.
                if (action == Intent.ACTION_VIEW && isSoundCloudContentLink(data)) {
                    val link = data.toString()
                    _initialSearchQuery.value = com.alananasss.kittytune.data.sharing.ShareLinks.appUriToUrn(link) ?: link
                    _shouldOpenSearch.value = true
                    return
                }

                val code = data.getQueryParameter("code")
                if (code != null) {
                    com.alananasss.kittytune.data.AuthFlowManager.setAuthCode(code)
                }

                // Music import (Transfer your gems) callback: soundcloud://musicapi/auth?data64=...
                if (data.scheme == "soundcloud" && data.host == "musicapi" && data.path?.startsWith("/auth") == true) {
                    data.getQueryParameter("data64")?.let { data64 ->
                        com.alananasss.kittytune.data.musicimport.MusicApiAuth.fromData64(data64)?.let { auth ->
                            com.alananasss.kittytune.data.musicimport.MusicImportCoordinator.deliverAuth(auth)
                        }
                    }
                }

                // 3. Audio file playback from file managers / external apps
                if (action == Intent.ACTION_VIEW) {
                    val mimeType = intent.type ?: contentResolver.getType(data)
                    val isAudio = mimeType?.startsWith("audio/") == true ||
                            mimeType == "application/ogg" ||
                            mimeType == "application/x-ogg" ||
                            mimeType == "application/opus" ||
                            mimeType == "application/x-flac" ||
                            data.scheme == "content" ||
                            data.scheme == "file"
                    if (isAudio && data.scheme != "sc" && data.scheme != "soundcloud" && data.scheme != "https") {
                        try {
                            val mediaItem = androidx.media3.common.MediaItem.Builder()
                                .setUri(data)
                                .setMediaMetadata(
                                    androidx.media3.common.MediaMetadata.Builder()
                                        .setTitle(data.lastPathSegment?.substringAfterLast('/') ?: "Audio")
                                        .build()
                                )
                                .build()
                            MusicManager.player.setMediaItem(mediaItem)
                            MusicManager.player.prepare()
                            MusicManager.player.play()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }
            }
        }

        private fun isSoundCloudContentLink(data: android.net.Uri): Boolean {
            val scheme = data.scheme?.lowercase() ?: return false
            if (scheme == "soundcloud") {
                return com.alananasss.kittytune.data.sharing.ShareLinks.appUriToUrn(data.toString()) != null
            }
            if (scheme != "https" && scheme != "http") return false
            val host = data.host?.lowercase() ?: return false
            if (host !in com.alananasss.kittytune.data.sharing.ShareLinks.APP_HOSTS) return false
            val path = data.path.orEmpty()
            if (path.startsWith("/auth_mobile_callback") || path.startsWith("/connect") || path.startsWith("/signin")) return false
            // The bare site or a page that is not an item (soundcloud.com/, /discover) has nothing to open.
            return host == "on.soundcloud.com" || host == "soundcloud.app.goo.gl" || path.trim('/').isNotEmpty()
        }

        private fun refreshThemeState() {
            themeModeState = preferences.getThemeMode()
            dynamicColorState = preferences.getDynamicTheme()
            trackDynamicColorState = preferences.getTrackDynamicTheme()
            pureBlackState = preferences.getPureBlack()
            keyColorState = preferences.getKeyColor()
            colorStyleState = preferences.getColorStyle()
            colorSpecState = preferences.getColorSpec()
            paletteState = preferences.getThemePalette()
            darkSlotsState = com.alananasss.kittytune.data.theme.ThemeColors.decode(preferences.getThemeColors(isDark = true))
            lightSlotsState = com.alananasss.kittytune.data.theme.ThemeColors.decode(preferences.getThemeColors(isDark = false))
            customFontEnabledState = preferences.getCustomFontEnabled()
            fontWghtState = preferences.getFontWght()
            fontWdthState = preferences.getFontWdth()
            fontSlntState = preferences.getFontSlnt()
            fontRondState = preferences.getFontRond()
            fontGradState = preferences.getFontGrad()
            fontOpszState = preferences.getFontOpsz()
        }

        override fun onDestroy() {
            startupDrawGate?.let { window.decorView.viewTreeObserver.removeOnPreDrawListener(it) }
            startupDrawGate = null
            if (::sharedPrefs.isInitialized) sharedPrefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
            super.onDestroy()
        }

        private fun handleWidgetNavigationAction(widgetAction: String, trackId: Long, userId: Long) {
            lifecycleScope.launch {
                KittyTuneApp.instance.ensurePlayerDependencies()
                val pvm = KittyTuneApp.instance.playerViewModel
                when (widgetAction) {
                    com.alananasss.kittytune.ui.widget.LikesWidget.ACTION_TRACK_LIKES -> {
                        val tokenManager = TokenManager(applicationContext)
                        val isLoggedOut = (tokenManager.isGuestMode() || tokenManager.getAccessToken().isNullOrBlank()) &&
                            LikeRepository.likedTracks.value.isEmpty()
                        pvm.navigateToPlaylistId = if (isLoggedOut) "login" else "likes"
                    }
                    com.alananasss.kittytune.ui.widget.LikesWidget.ACTION_PROFILE -> {
                        pvm.navigateToPlaylistId = if (userId > 0L) "profile/$userId" else "login"
                    }
                    com.alananasss.kittytune.ui.widget.LikesWidget.ACTION_PLAY_LIKED_TRACK -> {
                        if (trackId <= 0L) return@launch
                        val likes = LikeRepository.awaitTracks(applicationContext)
                        val idx = likes.indexOfFirst { it.id == trackId }
                        val context = com.alananasss.kittytune.ui.player.PlaybackContext(
                            displayText = getString(R.string.widget_liked_tracks_name),
                            navigationId = "likes",
                        )
                        if (idx >= 0) {
                            pvm.playPlaylist(likes, startIndex = idx, context = context)
                        } else {
                            val fetched = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching {
                                    com.alananasss.kittytune.data.network.RetrofitClient.create(applicationContext)
                                        .getTrackMobile(trackId)
                                        .toDomainTrack()
                                }.getOrNull()
                            }
                            if (fetched != null) {
                                pvm.playPlaylist(listOf(fetched), startIndex = 0, context = context)
                            } else {
                                pvm.navigateToPlaylistId = "likes"
                            }
                        }
                    }
                    com.alananasss.kittytune.ui.widget.CommunityWidget.ACTION_PLAY_COMMUNITY_TRACK -> {
                        if (trackId <= 0L) return@launch
                        val cached = com.alananasss.kittytune.ui.widget.CommunityWidgetRepo.loadCachedTracks(applicationContext)
                        val queue = cached.map { it.toDomainTrack() }
                        val idx = queue.indexOfFirst { it.id == trackId }
                        val context = com.alananasss.kittytune.ui.player.PlaybackContext(
                            displayText = getString(R.string.widget_community_header),
                            navigationId = "home",
                        )
                        if (idx >= 0) {
                            pvm.playPlaylist(queue, startIndex = idx, context = context)
                        } else {
                            val fetched = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching {
                                    com.alananasss.kittytune.data.network.RetrofitClient.create(applicationContext)
                                        .getTrackMobile(trackId)
                                        .toDomainTrack()
                                }.getOrNull()
                            }
                            if (fetched != null) {
                                pvm.playPlaylist(listOf(fetched), startIndex = 0, context = context)
                            } else {
                                pvm.navigateToPlaylistId = "home"
                            }
                        }
                    }
                }
            }
        }

        private fun handleShortcutPlayLikes() {
            lifecycleScope.launch {
                KittyTuneApp.instance.ensurePlayerDependencies()
                val pvm = KittyTuneApp.instance.playerViewModel
                val likes = LikeRepository.awaitTracks(applicationContext)
                if (likes.isNotEmpty()) {
                    pvm.playPlaylist(
                        likes,
                        startIndex = 0,
                        context = com.alananasss.kittytune.ui.player.PlaybackContext(
                            displayText = getString(R.string.widget_liked_tracks_name),
                            navigationId = "likes",
                        ),
                    )
                    pvm.navigateToPlaylistId = "likes"
                } else {
                    val tokenManager = TokenManager(applicationContext)
                    val isLoggedOut = tokenManager.isGuestMode() || tokenManager.getAccessToken().isNullOrBlank()
                    pvm.navigateToPlaylistId = if (isLoggedOut) "login" else "likes"
                }
            }
        }

        private fun handleProcessTextTrackAction(
            trackId: Long,
            trackJson: String?,
            queueNext: Boolean,
        ) {
            lifecycleScope.launch {
                KittyTuneApp.instance.ensurePlayerDependencies()
                val pvm = KittyTuneApp.instance.playerViewModel
                val parsedTrack = trackJson?.takeIf { it.isNotBlank() }?.let { raw ->
                    runCatching {
                        com.google.gson.Gson().fromJson(raw, com.alananasss.kittytune.domain.Track::class.java)
                    }.getOrNull()
                }
                val resolvedTrack = parsedTrack ?: if (trackId > 0L) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            com.alananasss.kittytune.data.network.RetrofitClient.create(applicationContext)
                                .getTrackMobile(trackId)
                                .toDomainTrack()
                        }.getOrNull()
                    }
                } else {
                    null
                }
                if (resolvedTrack != null) {
                    if (queueNext) {
                        pvm.insertNext(listOf(resolvedTrack))
                    } else {
                        pvm.playPlaylist(
                            listOf(resolvedTrack),
                            startIndex = 0,
                            context = com.alananasss.kittytune.ui.player.PlaybackContext(
                                displayText = getString(R.string.nav_search),
                                navigationId = "home",
                            ),
                        )
                        pvm.isPlayerExpanded = true
                    }
                } else {
                    _shouldOpenSearch.value = true
                }
            }
        }
    }

