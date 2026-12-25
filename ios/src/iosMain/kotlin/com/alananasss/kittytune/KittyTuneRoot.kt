package com.alananasss.kittytune

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.alananasss.kittytune.audio.haptics.HapticUtil
import com.alananasss.kittytune.data.AchievementManager
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.RepostRepository
import com.alananasss.kittytune.data.SessionManager
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.UpdateManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.theme.ThemeColors
import com.alananasss.kittytune.data.zapret.ZapretManager
import com.alananasss.kittytune.ui.MainScreen
import com.alananasss.kittytune.ui.common.CoverViewerOverlay
import com.alananasss.kittytune.ui.theme.ProvideWallpaper
import com.alananasss.kittytune.ui.theme.SoundTuneTheme
import com.alananasss.kittytune.ui.theme.ThemeState
import com.alananasss.kittytune.ui.theme.getDynamicTypography
import com.zionhuang.innertube.YouTube
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What MainActivity does on Android: opens the stores, follows the theme settings and shows the app. */
@Composable
internal fun KittyTuneRoot() {
    val app = KittyTuneApp.instance
    val preferences = remember { PlayerPreferences(app) }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withContext(kotlinx.coroutines.Dispatchers.Default) { app.ensurePlayerDependencies() }
        AchievementManager.resetSessionAchievements()
        ready = true
        YouTube.visitorData().onSuccess { YouTube.visitorData = it }
    }
    Themed(preferences) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (!ready) { Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }; return@Surface }
            // A new language asks for the app to be opened again.
            key(android.app.Restarts.count.intValue) { Shown(preferences) }
        }
    }
}

@Composable
private fun Shown(preferences: PlayerPreferences) {
    val app = KittyTuneApp.instance
    val scope = rememberCoroutineScope()
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            val tokens = TokenManager(app)
            if (!tokens.getAccessToken().isNullOrEmpty() && !tokens.isGuestMode()) scope.launch {
                SessionManager.requestSessionRefresh(context = app, force = tokens.shouldRefreshAccessToken())
                RepostRepository.refreshReposts()
                DownloadManager.refreshFollowings()
            }
            AchievementManager.checkDailyStreak()
            // iOS may have closed the bypass while the app slept.
            if (ZapretManager.isEnabled()) scope.launch { delay(1_000); ZapretManager.setEnabled(app, true) }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) { if (preferences.getAutoUpdateEnabled()) UpdateManager.checkForUpdate(app, isManual = false) }

    val search by AppLinks.search.collectAsState()
    val together by AppLinks.together.collectAsState()
    val player = androidx.lifecycle.viewmodel.compose.viewModel<com.alananasss.kittytune.ui.player.PlayerViewModel>()
    LaunchedEffect(player) { AppLinks.player.collect { if (it) player.isPlayerExpanded = true } }
    ProvideWallpaper {
        MainScreen(
            shouldOpenSearch = search != null,
            initialSearchQuery = search,
            onSearchHandled = { AppLinks.search.value = null },
            pendingTogetherCode = together,
            onTogetherHandled = { AppLinks.together.value = null },
        )
    }
    CoverViewerOverlay()
}

@Composable
private fun Themed(preferences: PlayerPreferences, content: @Composable () -> Unit) {
    val app = KittyTuneApp.instance
    var version by remember { mutableStateOf(0) }
    DisposableEffect(Unit) {
        val stored = app.getSharedPreferences("player_state", android.content.Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key in THEME_KEYS || key?.startsWith("font_") == true || key?.startsWith("theme_") == true) version++
        }
        stored.registerOnSharedPreferenceChangeListener(listener)
        onDispose { stored.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val look = remember(version) { Look(preferences) }
    SoundTuneTheme(
        themeMode = look.mode,
        dynamicColor = look.dynamic,
        trackDynamicColor = look.trackDynamic,
        pureBlack = look.pureBlack,
        keyColor = ThemeState.previewKeyColor ?: look.keyColor,
        colorStyle = look.style,
        colorSpec = look.spec,
        palette = look.palette,
        darkSlots = look.darkSlots,
        lightSlots = look.lightSlots,
        typography = getDynamicTypography(look.customFont, look.wght, look.wdth, look.slnt, look.rond, look.grad, look.opsz),
    ) {
        val haptics = LocalHapticFeedback.current
        val context = LocalContext.current
        val gated = remember(haptics, context) { HapticUtil.gate(context, haptics) }
        CompositionLocalProvider(LocalHapticFeedback provides gated, content = content)
    }
}

private val THEME_KEYS = setOf("dynamic_theme_enabled", "track_dynamic_theme_enabled", "app_theme_mode", "pure_black_enabled", "custom_font_enabled", "key_color", "color_style", "color_spec")

private class Look(p: PlayerPreferences) {
    val mode = p.getThemeMode()
    val dynamic = p.getDynamicTheme()
    val trackDynamic = p.getTrackDynamicTheme()
    val pureBlack = p.getPureBlack()
    val keyColor = p.getKeyColor()
    val style = p.getColorStyle()
    val spec = p.getColorSpec()
    val palette = p.getThemePalette()
    val darkSlots = ThemeColors.decode(p.getThemeColors(isDark = true))
    val lightSlots = ThemeColors.decode(p.getThemeColors(isDark = false))
    val customFont = p.getCustomFontEnabled()
    val wght = p.getFontWght()
    val wdth = p.getFontWdth()
    val slnt = p.getFontSlnt()
    val rond = p.getFontRond()
    val grad = p.getFontGrad()
    val opsz = p.getFontOpsz()
}
