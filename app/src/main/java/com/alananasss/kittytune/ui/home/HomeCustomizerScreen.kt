@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.home

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import com.alananasss.kittytune.R
import com.alananasss.kittytune.audio.haptics.performAppHaptic
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.local.HomeBuiltInSection
import com.alananasss.kittytune.data.local.HomeFeedDensity
import com.alananasss.kittytune.data.local.HomeHeroConfig
import com.alananasss.kittytune.data.local.HomeLayoutConfig
import com.alananasss.kittytune.data.local.HomeLayoutResolver
import com.alananasss.kittytune.data.local.HomeNewSectionsPlacement
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.local.canonicalHomeSectionKey
import com.alananasss.kittytune.data.local.isSoundCloudDynamicKey
import com.alananasss.kittytune.domain.getHighResAvatarUrl
import com.alananasss.kittytune.domain.isDefaultAvatar
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.getSettingsShape
import com.alananasss.kittytune.ui.common.rememberAppHaptics
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.theme.animatePaletteColor
import com.alananasss.kittytune.utils.SoundCloudLocalizationUtils
import sh.calvin.reorderable.ReorderableColumn

internal enum class HomeCustomizerTab { HEADER, LAYOUT, CARDS }

@Immutable
internal data class HomeCustomizerSectionItem(
    val key: String,
    val title: String,
    val subtitle: String?,
    val icon: ImageVector,
    val isSoundCloud: Boolean,
    val isBuiltIn: Boolean,
    val isFeatureCard: Boolean,
    val isCurrentlyLoaded: Boolean,
    val isVisible: Boolean,
    val suppressedByMasterToggle: Boolean = false,
)

@Immutable
internal data class HomeBuiltInToggles(
    val showMyWave: Boolean = HomeBuiltInSection.MY_WAVE.defaultVisible,
    val showCharts: Boolean = HomeBuiltInSection.CHARTS.defaultVisible,
    val showListeningStats: Boolean = HomeBuiltInSection.LISTENING_STATS.defaultVisible,
    val showYourMix: Boolean = HomeBuiltInSection.YOUR_MIX.defaultVisible,
) {
    val isDefault: Boolean
        get() = showMyWave == HomeBuiltInSection.MY_WAVE.defaultVisible &&
            showCharts == HomeBuiltInSection.CHARTS.defaultVisible &&
            showListeningStats == HomeBuiltInSection.LISTENING_STATS.defaultVisible &&
            showYourMix == HomeBuiltInSection.YOUR_MIX.defaultVisible
}

/**
 * Dedicated full-screen Home page customizer styled after ii-p3drovfx's `settings-expressive`
 * and Material 3 Expressive, adaptive across phone portrait, phone landscape, and tablets.
 */
@Composable
fun HomeCustomizerScreen(
    homeViewModel: HomeViewModel,
    playerViewModel: PlayerViewModel,
    onBackClick: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { PlayerPreferences(context) }
    val heroConfig by remember(prefs) { prefs.getHomeHeroConfigFlow() }
        .collectAsState(initial = prefs.getHomeHeroConfig())
    val layoutConfig by remember(prefs) { prefs.getHomeLayoutConfigFlow() }
        .collectAsState(initial = prefs.getHomeLayoutConfig())
    val showMyWave by remember(prefs) { prefs.getShowHomeMyWaveFlow() }
        .collectAsState(initial = prefs.getShowHomeMyWave())
    val showCharts by remember(prefs) { prefs.getShowHomeChartsFlow() }
        .collectAsState(initial = prefs.getShowHomeCharts())
    val showListeningStats by remember(prefs) { prefs.getShowHomeListeningStatsFlow() }
        .collectAsState(initial = prefs.getShowHomeListeningStats())
    val showYourMix by remember(prefs) { prefs.getShowHomeYourMixFlow() }
        .collectAsState(initial = prefs.getShowHomeYourMix())
    val history by homeViewModel.historyFlow.collectAsState(initial = emptyList())
    val homeClips by com.alananasss.kittytune.data.artist.ArtistClips.homeClips.collectAsState()
    val likedTracks by LikeRepository.likedTracks.collectAsState()

    val toggles = HomeBuiltInToggles(showMyWave, showCharts, showListeningStats, showYourMix)
    val user = homeViewModel.userProfile ?: playerViewModel.currentUser
    val guestLabel = stringResource(R.string.guest_user)
    val likedLabel = stringResource(R.string.lib_liked_tracks)
    val currentTrack = playerViewModel.currentTrack

    val previewData = remember(user, likedTracks.size, currentTrack, playerViewModel.isPlaying, guestLabel, likedLabel) {
        HomeHeroData(
            username = user?.username?.takeIf { it.isNotBlank() } ?: guestLabel,
            avatarUrl = user?.avatarUrl?.takeUnless { it.isDefaultAvatar() }?.getHighResAvatarUrl(),
            bannerUrl = user?.bannerUrl,
            verified = user?.verified == true,
            shortcuts = sampleHeroShortcuts(likedLabel),
            likedCount = likedTracks.size,
            currentTrackTitle = currentTrack?.title?.takeIf { it.isNotBlank() },
            currentTrackArtwork = currentTrack?.fullResArtwork,
            isPlaying = playerViewModel.isPlaying,
        )
    }

    val liveShelves = remember(homeViewModel.homeSections.toList()) {
        homeViewModel.homeSections.filter { it.layout != HomeLayout.SHORTCUTS }
    }
    val hasHistory = remember(history) {
        history.any { it.id != "playlist:0" && !it.title.equals("history", ignoreCase = true) }
    }

    val hasUpload = com.alananasss.kittytune.ui.studio.hasLatestUpload(playerViewModel)
    val builtInMeta = listOf(
        HomeBuiltInSection.MY_WAVE to Triple(stringResource(R.string.wave_title), stringResource(R.string.pref_home_my_wave_desc), Icons.Rounded.Waves),
        HomeBuiltInSection.CONTINUE to Triple(stringResource(R.string.home_continue), stringResource(R.string.home_customizer_continue_desc), Icons.Rounded.History),
        HomeBuiltInSection.LATEST_UPLOAD to Triple(stringResource(R.string.studio_latest_upload), stringResource(R.string.home_customizer_upload_desc), Icons.Rounded.CloudUpload),
        HomeBuiltInSection.LISTENING_STATS to Triple(stringResource(R.string.listening_stats_title), stringResource(R.string.pref_home_listening_stats_desc), Icons.Rounded.BarChart),
        HomeBuiltInSection.CHARTS to Triple(stringResource(R.string.chart_section_title), stringResource(R.string.pref_home_charts_desc), Icons.Rounded.Leaderboard),
        HomeBuiltInSection.HOME_CLIPS to Triple(stringResource(R.string.home_clips_title), stringResource(R.string.home_customizer_clips_desc), Icons.Rounded.PlayCircle),
        HomeBuiltInSection.FROM_ARTISTS to Triple(stringResource(R.string.home_from_your_artists), stringResource(R.string.home_customizer_artists_desc), Icons.Rounded.NewReleases),
        HomeBuiltInSection.YOUR_MIX to Triple(stringResource(R.string.mix_title), stringResource(R.string.pref_home_your_mix_desc), Icons.Rounded.AutoAwesome),
    )
    val emptyHint = stringResource(R.string.home_customizer_empty_now)
    val absentHint = stringResource(R.string.home_customizer_absent_now)

    val items = remember(
        liveShelves, layoutConfig, toggles, hasHistory, hasUpload, homeClips.size, homeViewModel.artistReleases.size,
        emptyHint, absentHint, context,
    ) {
        val defaults = ArrayList<HomeCustomizerSectionItem>()
        for ((section, meta) in builtInMeta) {
            val loaded = when (section) {
                HomeBuiltInSection.CONTINUE -> hasHistory
                HomeBuiltInSection.HOME_CLIPS -> homeClips.isNotEmpty()
                HomeBuiltInSection.LATEST_UPLOAD -> hasUpload
                HomeBuiltInSection.FROM_ARTISTS -> homeViewModel.artistReleases.isNotEmpty()
                else -> true
            }
            val visible = when (section) {
                HomeBuiltInSection.MY_WAVE -> toggles.showMyWave
                HomeBuiltInSection.CHARTS -> toggles.showCharts
                HomeBuiltInSection.LISTENING_STATS -> toggles.showListeningStats
                HomeBuiltInSection.YOUR_MIX -> toggles.showYourMix
                else -> section.key !in layoutConfig.hidden
            }
            defaults += HomeCustomizerSectionItem(
                key = section.key,
                title = meta.first,
                subtitle = if (loaded) meta.second else "$emptyHint · ${meta.second}",
                icon = meta.third,
                isSoundCloud = false,
                isBuiltIn = true,
                isFeatureCard = section.isFeatureCard,
                isCurrentlyLoaded = loaded,
                isVisible = visible,
            )
        }
        val seen = defaults.map { it.key }.toHashSet()
        for (shelf in liveShelves) {
            val key = canonicalHomeSectionKey(shelf.urn, shelf.id, shelf.title)
            if (!seen.add(key)) continue
            val title = SoundCloudLocalizationUtils.localizeSectionTitle(shelf.title, context)
                .ifBlank { shelf.urn?.substringAfterLast(':')?.replace('-', ' ')?.replaceFirstChar { it.uppercase() } ?: "Section" }
            val isSc = isSoundCloudDynamicKey(key) || shelf.layout != null
            val suppressed = isSc && !layoutConfig.showSoundCloudShelves
            val visible = key !in layoutConfig.hidden && !suppressed
            defaults += HomeCustomizerSectionItem(
                key = key,
                title = title,
                subtitle = SoundCloudLocalizationUtils.localizeSectionSubtitle(shelf.subtitle, context),
                icon = iconForHomeSection(shelf),
                isSoundCloud = isSc,
                isBuiltIn = false,
                isFeatureCard = shelf.layout == HomeLayout.PROMO || shelf.layout == HomeLayout.SPOTLIGHT,
                isCurrentlyLoaded = true,
                isVisible = visible,
                suppressedByMasterToggle = suppressed,
            )
        }
        val ordered = HomeLayoutResolver.resolveOrder(
            defaults = defaults,
            keyOf = { it.key },
            isSoundCloudOf = { it.isSoundCloud },
            config = layoutConfig,
        ).toMutableList()
        for (hiddenKey in layoutConfig.hidden) {
            if (hiddenKey !in seen && HomeBuiltInSection.fromKey(hiddenKey) == null) {
                val label = layoutConfig.knownLabels[hiddenKey]
                    ?: hiddenKey.substringAfter(':').replace('-', ' ').replace('_', ' ').replaceFirstChar { it.uppercase() }
                ordered += HomeCustomizerSectionItem(
                    key = hiddenKey,
                    title = label,
                    subtitle = absentHint,
                    icon = if (isSoundCloudDynamicKey(hiddenKey)) Icons.Rounded.Cloud else Icons.Rounded.LibraryMusic,
                    isSoundCloud = isSoundCloudDynamicKey(hiddenKey),
                    isBuiltIn = false,
                    isFeatureCard = false,
                    isCurrentlyLoaded = false,
                    isVisible = false,
                )
            }
        }
        ordered
    }

    LaunchedEffect(liveShelves, layoutConfig.order, layoutConfig.hidden) {
        if (layoutConfig.order.isEmpty() && layoutConfig.hidden.isEmpty()) return@LaunchedEffect
        val liveLabels = liveShelves.associate { s ->
            canonicalHomeSectionKey(s.urn, s.id, s.title) to SoundCloudLocalizationUtils.localizeSectionTitle(s.title, context)
        }.filterValues { it.isNotBlank() }
        val updated = HomeLayoutResolver.pruneAndRememberLabels(layoutConfig, liveLabels)
        if (updated != layoutConfig) prefs.setHomeLayoutConfig(updated)
    }

    val haptics = rememberAppHaptics()
    val scheme = MaterialTheme.colorScheme
    var activeTab by rememberSaveable { mutableStateOf(HomeCustomizerTab.HEADER) }
    var greetingDraft by remember { mutableStateOf(heroConfig.customGreeting) }
    var showResetConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(heroConfig.customGreeting) {
        if (greetingDraft != heroConfig.customGreeting && heroConfig.customGreeting.isEmpty()) {
            greetingDraft = ""
        }
    }

    fun toggleBuiltIn(section: HomeBuiltInSection, enabled: Boolean) {
        haptics.perform(HapticKind.LIGHT)
        when (section) {
            HomeBuiltInSection.MY_WAVE -> prefs.setShowHomeMyWave(enabled)
            HomeBuiltInSection.CHARTS -> prefs.setShowHomeCharts(enabled)
            HomeBuiltInSection.LISTENING_STATS -> prefs.setShowHomeListeningStats(enabled)
            HomeBuiltInSection.YOUR_MIX -> prefs.setShowHomeYourMix(enabled)
            else -> {
                val nextHidden = if (enabled) layoutConfig.hidden - section.key else layoutConfig.hidden + section.key
                prefs.setHomeLayoutConfig(layoutConfig.copy(hidden = nextHidden))
            }
        }
    }

    val visibleItems = remember(items) { items.filter { it.isVisible } }
    val hiddenItems = remember(items) { items.filter { !it.isVisible } }
    val isDefault = heroConfig == HomeHeroConfig.DEFAULT && layoutConfig.isDefault && toggles.isDefault && greetingDraft.isEmpty()
    val styleLabel = stringResource(heroConfig.style.titleRes())
    val summaryText = stringResource(R.string.home_customizer_summary, styleLabel, visibleItems.size, hiddenItems.size)

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            icon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
            title = { Text(stringResource(R.string.home_customizer_reset_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.home_customizer_reset_desc)) },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        haptics.perform(HapticKind.UI)
                        showResetConfirm = false
                        greetingDraft = ""
                        prefs.resetHomeCustomization()
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = scheme.errorContainer,
                        contentColor = scheme.onErrorContainer,
                    ),
                ) {
                    Text(stringResource(R.string.home_hero_reset), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        // Pinned expressive header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = 980.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            haptics.perform(HapticKind.LIGHT)
                            onBackClick()
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = scheme.surfaceContainerHigh,
                            contentColor = scheme.onSurface,
                        ),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.btn_close))
                    }
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(MaterialShapes.Cookie9Sided.toShape())
                            .background(scheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.DashboardCustomize,
                            contentDescription = null,
                            tint = scheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.home_customizer_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!isDefault) {
                        FilledTonalIconButton(
                            onClick = {
                                haptics.perform(HapticKind.LIGHT)
                                showResetConfirm = true
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = scheme.surfaceContainerHigh,
                                contentColor = scheme.onSurface,
                            ),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = stringResource(R.string.home_hero_reset), modifier = Modifier.size(20.dp))
                        }
                    }
                }

                ExpressiveConnectedButtonGroup(
                    options = HomeCustomizerTab.entries,
                    selectedOption = activeTab,
                    onOptionSelected = {
                        haptics.perform(HapticKind.LIGHT)
                        activeTab = it
                    },
                    fillMaxWidth = true,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    uncheckedContainerColor = scheme.surfaceContainer,
                    checkedContainerColor = scheme.secondaryContainer,
                    checkedContentColor = scheme.onSecondaryContainer,
                    iconProvider = { tab ->
                        val icon = when (tab) {
                            HomeCustomizerTab.LAYOUT -> Icons.Rounded.ViewAgenda
                            HomeCustomizerTab.HEADER -> Icons.Rounded.Palette
                            HomeCustomizerTab.CARDS -> Icons.Rounded.Tune
                        }
                        Icon(icon, contentDescription = null, modifier = Modifier.size(17.dp))
                    },
                    labelProvider = { tab ->
                        val label = when (tab) {
                            HomeCustomizerTab.LAYOUT -> stringResource(R.string.home_customizer_tab_layout)
                            HomeCustomizerTab.HEADER -> stringResource(R.string.home_customizer_tab_header)
                            HomeCustomizerTab.CARDS -> stringResource(R.string.home_customizer_tab_cards)
                        }
                        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    modifier = Modifier.widthIn(max = 520.dp),
                )
            }
        }

        AnimatedContent(
            targetState = activeTab,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "homeCustomizerTab",
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { tab ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp, bottom = 140.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(Modifier.fillMaxWidth().widthIn(max = 980.dp)) {
                    when (tab) {
                        HomeCustomizerTab.LAYOUT -> AndroidHomeLayoutTab(
                            heroConfig = heroConfig,
                            layoutConfig = layoutConfig,
                            visibleItems = visibleItems,
                            hiddenItems = hiddenItems,
                            onEditHeader = { activeTab = HomeCustomizerTab.HEADER },
                            onMove = { from, to ->
                                val visibleKeys = visibleItems.map { it.key }
                                val nextOrder = HomeLayoutResolver.moveVisibleKey(
                                    visibleKeys = visibleKeys,
                                    existingOrder = layoutConfig.order,
                                    fromIndex = from,
                                    toIndex = to,
                                )
                                val labels = items.associate { it.key to it.title }
                                prefs.setHomeLayoutConfig(
                                    HomeLayoutResolver.pruneAndRememberLabels(
                                        layoutConfig.copy(order = nextOrder),
                                        labels,
                                    )
                                )
                            },
                            onHide = { item ->
                                val builtIn = HomeBuiltInSection.fromKey(item.key)
                                if (builtIn != null && builtIn.isFeatureCard) {
                                    toggleBuiltIn(builtIn, false)
                                } else {
                                    haptics.perform(HapticKind.LIGHT)
                                    prefs.setHomeLayoutConfig(
                                        layoutConfig.copy(
                                            hidden = layoutConfig.hidden + item.key,
                                            knownLabels = if (item.isBuiltIn) layoutConfig.knownLabels
                                            else layoutConfig.knownLabels + (item.key to item.title),
                                        )
                                    )
                                }
                            },
                            onShow = { item ->
                                val builtIn = HomeBuiltInSection.fromKey(item.key)
                                if (builtIn != null && builtIn.isFeatureCard) {
                                    toggleBuiltIn(builtIn, true)
                                } else {
                                    haptics.perform(HapticKind.LIGHT)
                                    var next = layoutConfig.copy(hidden = layoutConfig.hidden - item.key)
                                    if (item.suppressedByMasterToggle) next = next.copy(showSoundCloudShelves = true)
                                    prefs.setHomeLayoutConfig(next)
                                }
                            },
                            onForget = { item ->
                                haptics.perform(HapticKind.LIGHT)
                                prefs.setHomeLayoutConfig(
                                    layoutConfig.copy(
                                        order = layoutConfig.order - item.key,
                                        hidden = layoutConfig.hidden - item.key,
                                        knownLabels = layoutConfig.knownLabels - item.key,
                                    )
                                )
                            },
                            onResetOrder = {
                                haptics.perform(HapticKind.UI)
                                prefs.setHomeLayoutConfig(layoutConfig.copy(order = emptyList()))
                            },
                        )

                        HomeCustomizerTab.HEADER -> HomeHeroCustomizerFields(
                            config = heroConfig,
                            greetingDraft = greetingDraft,
                            previewData = previewData,
                            onConfigChange = { prefs.setHomeHeroConfig(it) },
                            onGreetingDraftChange = { greetingDraft = it },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        HomeCustomizerTab.CARDS -> AndroidHomeCardsAndFeedTab(
                            layoutConfig = layoutConfig,
                            toggles = toggles,
                            isRefreshing = homeViewModel.isRefreshing,
                            onToggleBuiltIn = ::toggleBuiltIn,
                            onLayoutConfigChange = { prefs.setHomeLayoutConfig(it) },
                            onRefreshFeed = {
                                haptics.perform(HapticKind.UI)
                                homeViewModel.refreshData(forceReleases = true)
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun iconForHomeSection(section: HomeSection): ImageVector {
    val urn = section.urn.orEmpty()
    return when (section.layout) {
        HomeLayout.CONTENT_WALL -> if (urn.contains("crew")) Icons.Rounded.Groups else Icons.Rounded.TrendingUp
        HomeLayout.PAIR -> if (urn.contains("favorites")) Icons.Rounded.Favorite else Icons.Rounded.AutoAwesome
        HomeLayout.SPOTLIGHT -> Icons.Rounded.LocalFireDepartment
        HomeLayout.REPOSTS -> Icons.Rounded.Repeat
        HomeLayout.UPDATES -> Icons.Rounded.NewReleases
        HomeLayout.PROMO -> Icons.Rounded.AutoAwesome
        HomeLayout.LIST_PREVIEW -> Icons.Rounded.LibraryMusic
        else -> when (section.type) {
            SectionType.ARTISTS_ROW -> Icons.Rounded.Groups
            SectionType.DISCOVERY_ROW -> Icons.Rounded.Explore
            SectionType.HIGHLIGHT_ROW, SectionType.ARTIST_UPDATES_ROW -> Icons.Rounded.NewReleases
            SectionType.REPOSTS_ROW -> Icons.Rounded.Repeat
            SectionType.STATIONS_ROW -> if (urn.contains("station")) Icons.Rounded.Radio else Icons.Rounded.LibraryMusic
            SectionType.TRACKS_ROW -> Icons.Rounded.LibraryMusic
        }
    }
}

@Composable
private fun AndroidHomeLayoutTab(
    heroConfig: HomeHeroConfig,
    layoutConfig: HomeLayoutConfig,
    visibleItems: List<HomeCustomizerSectionItem>,
    hiddenItems: List<HomeCustomizerSectionItem>,
    onEditHeader: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onHide: (HomeCustomizerSectionItem) -> Unit,
    onShow: (HomeCustomizerSectionItem) -> Unit,
    onForget: (HomeCustomizerSectionItem) -> Unit,
    onResetOrder: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val showSidePreview = maxWidth >= 780.dp
        val editorColumn: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = scheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onEditHeader)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(heroConfig.avatarShape.toPolygon().toShape())
                                .background(scheme.secondary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.PushPin, contentDescription = null, tint = scheme.onSecondary, modifier = Modifier.size(18.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.pref_home_header),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSecondaryContainer,
                            )
                            Text(
                                text = "${stringResource(heroConfig.style.titleRes())} · ${stringResource(R.string.home_customizer_pinned_top)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSecondaryContainer.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FilledTonalButton(
                            onClick = onEditHeader,
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = scheme.secondary,
                                contentColor = scheme.onSecondary,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(stringResource(R.string.home_customizer_edit), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.home_customizer_visible_title, visibleItems.size),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = scheme.primary,
                            )
                            Text(
                                text = stringResource(R.string.home_customizer_drag_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        if (layoutConfig.order.isNotEmpty()) {
                            TextButton(onClick = onResetOrder) {
                                Text(stringResource(R.string.home_customizer_reset_order))
                            }
                        }
                    }

                    if (visibleItems.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = scheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.home_customizer_none_visible),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(18.dp),
                            )
                        }
                    } else {
                        ReorderableColumn(
                            list = visibleItems,
                            onSettle = { from, to ->
                                onMove(from, to)
                                view.performAppHaptic(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
                            },
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)),
                        ) { index, item, isDragging ->
                            key(item.key) {
                                ReorderableItem {
                                    val elevation by animateDpAsState(if (isDragging) 6.dp else 0.dp, label = "homeDragElev")
                                    val accent = shelfAccent(index)
                                    Surface(
                                        shape = if (isDragging) RoundedCornerShape(18.dp) else getSettingsShape(visibleItems.size, index),
                                        color = if (isDragging) scheme.surfaceContainerHighest else scheme.surfaceContainer,
                                        shadowElevation = elevation,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 60.dp)
                                                .padding(start = 2.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            IconButton(
                                                onClick = {},
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .draggableHandle(
                                                        onDragStarted = { view.performAppHaptic(HapticFeedbackConstants.DRAG_START) },
                                                    ),
                                            ) {
                                                Icon(
                                                    Icons.Rounded.DragIndicator,
                                                    contentDescription = null,
                                                    tint = scheme.onSurfaceVariant,
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(accent.shape)
                                                    .background(accent.container),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(item.icon, contentDescription = null, tint = accent.onContainer, modifier = Modifier.size(17.dp))
                                            }
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Text(
                                                        text = item.title,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = scheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false),
                                                    )
                                                    AndroidSourceTag(isSoundCloud = item.isSoundCloud)
                                                }
                                                if (!item.subtitle.isNullOrBlank()) {
                                                    Text(
                                                        text = item.subtitle,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = scheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = { onMove(index, index - 1) },
                                                enabled = index > 0,
                                                modifier = Modifier.size(30.dp),
                                            ) {
                                                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = { onMove(index, index + 1) },
                                                enabled = index < visibleItems.lastIndex,
                                                modifier = Modifier.size(30.dp),
                                            ) {
                                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = { onHide(item) },
                                                modifier = Modifier.size(34.dp),
                                            ) {
                                                Icon(
                                                    Icons.Rounded.VisibilityOff,
                                                    contentDescription = stringResource(R.string.home_customizer_hide),
                                                    tint = scheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (hiddenItems.isNotEmpty()) {
                    CustomizerSection(title = stringResource(R.string.home_customizer_hidden_title, hiddenItems.size)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            hiddenItems.forEachIndexed { idx, item ->
                                Surface(
                                    shape = getSettingsShape(hiddenItems.size, idx),
                                    color = scheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 56.dp)
                                            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(scheme.surfaceContainerHigh),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(item.icon, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                        }
                                        Column(Modifier.weight(1f).alpha(0.78f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = item.title,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = scheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                AndroidSourceTag(isSoundCloud = item.isSoundCloud)
                                            }
                                            if (!item.subtitle.isNullOrBlank()) {
                                                Text(
                                                    text = item.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = scheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        if (!item.isBuiltIn && !item.isCurrentlyLoaded) {
                                            IconButton(onClick = { onForget(item) }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.home_customizer_forget), modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        FilledTonalButton(
                                            onClick = { onShow(item) },
                                            shapes = ButtonDefaults.shapes(),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.height(34.dp),
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(3.dp))
                                            Text(stringResource(R.string.home_customizer_show), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showSidePreview) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                editorColumn(Modifier.weight(1f))
                AndroidHomeMiniPagePreview(
                    heroConfig = heroConfig,
                    layoutConfig = layoutConfig,
                    visibleItems = visibleItems,
                    modifier = Modifier.width(248.dp),
                )
            }
        } else {
            editorColumn(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun AndroidSourceTag(isSoundCloud: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (isSoundCloud) scheme.tertiaryContainer.copy(alpha = 0.7f) else scheme.secondaryContainer.copy(alpha = 0.7f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = stringResource(if (isSoundCloud) R.string.home_customizer_source_sc else R.string.home_customizer_source_app),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            fontWeight = FontWeight.Bold,
            color = if (isSoundCloud) scheme.onTertiaryContainer else scheme.onSecondaryContainer,
            maxLines = 1,
        )
    }
}

@Composable
private fun AndroidHomeMiniPagePreview(
    heroConfig: HomeHeroConfig,
    layoutConfig: HomeLayoutConfig,
    visibleItems: List<HomeCustomizerSectionItem>,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val palette = resolveHeroPalette(heroConfig.accent, scheme)
    val gap = if (layoutConfig.density == HomeFeedDensity.COMPACT) 6.dp else 10.dp
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = scheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            Text(
                text = stringResource(R.string.home_customizer_preview_label),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surface)
                    .padding(6.dp),
            ) {
                HeroStyleMiniature(
                    style = heroConfig.style,
                    palette = palette,
                    avatarShape = heroConfig.avatarShape,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            val shown = visibleItems.take(10)
            shown.forEachIndexed { idx, item ->
                val accent = shelfAccent(idx)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (item.isFeatureCard) 28.dp else 24.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (item.isFeatureCard) accent.container.copy(alpha = 0.65f) else scheme.surfaceContainerHigh)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (layoutConfig.showSectionBadges) {
                        Box(Modifier.size(11.dp).clip(accent.shape).background(accent.onContainer.copy(alpha = 0.7f)))
                    }
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.isFeatureCard) accent.onContainer else scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            val extra = visibleItems.size - shown.size
            if (extra > 0) {
                Text(
                    text = stringResource(R.string.home_customizer_preview_more, extra),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

private data class AndroidHomeCardTileSpec(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val activePolygon: RoundedPolygon,
    val checked: Boolean,
    val onToggle: (Boolean) -> Unit,
)

@Composable
private fun AndroidHomeCardsAndFeedTab(
    layoutConfig: HomeLayoutConfig,
    toggles: HomeBuiltInToggles,
    isRefreshing: Boolean,
    onToggleBuiltIn: (HomeBuiltInSection, Boolean) -> Unit,
    onLayoutConfigChange: (HomeLayoutConfig) -> Unit,
    onRefreshFeed: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        CustomizerSection(title = stringResource(R.string.pref_home_cards_group_title)) {
            val tiles = listOf(
                AndroidHomeCardTileSpec(
                    title = stringResource(R.string.wave_title),
                    description = stringResource(R.string.pref_home_my_wave_desc),
                    icon = Icons.Rounded.Waves,
                    activePolygon = MaterialShapes.Cookie12Sided,
                    checked = toggles.showMyWave,
                    onToggle = { onToggleBuiltIn(HomeBuiltInSection.MY_WAVE, it) },
                ),
                AndroidHomeCardTileSpec(
                    title = stringResource(R.string.chart_section_title),
                    description = stringResource(R.string.pref_home_charts_desc),
                    icon = Icons.Rounded.Leaderboard,
                    activePolygon = MaterialShapes.Sunny,
                    checked = toggles.showCharts,
                    onToggle = { onToggleBuiltIn(HomeBuiltInSection.CHARTS, it) },
                ),
                AndroidHomeCardTileSpec(
                    title = stringResource(R.string.listening_stats_title),
                    description = stringResource(R.string.pref_home_listening_stats_desc),
                    icon = Icons.Rounded.BarChart,
                    activePolygon = MaterialShapes.Flower,
                    checked = toggles.showListeningStats,
                    onToggle = { onToggleBuiltIn(HomeBuiltInSection.LISTENING_STATS, it) },
                ),
                AndroidHomeCardTileSpec(
                    title = stringResource(R.string.mix_title),
                    description = stringResource(R.string.pref_home_your_mix_desc),
                    icon = Icons.Rounded.AutoAwesome,
                    activePolygon = MaterialShapes.SoftBurst,
                    checked = toggles.showYourMix,
                    onToggle = { onToggleBuiltIn(HomeBuiltInSection.YOUR_MIX, it) },
                ),
                AndroidHomeCardTileSpec(
                    title = stringResource(R.string.home_continue),
                    description = stringResource(R.string.home_customizer_continue_desc),
                    icon = Icons.Rounded.History,
                    activePolygon = MaterialShapes.Clover4Leaf,
                    checked = HomeBuiltInSection.CONTINUE.key !in layoutConfig.hidden,
                    onToggle = { onToggleBuiltIn(HomeBuiltInSection.CONTINUE, it) },
                ),
                AndroidHomeCardTileSpec(
                    title = stringResource(R.string.home_from_your_artists),
                    description = stringResource(R.string.home_customizer_artists_desc),
                    icon = Icons.Rounded.NewReleases,
                    activePolygon = MaterialShapes.Gem,
                    checked = HomeBuiltInSection.FROM_ARTISTS.key !in layoutConfig.hidden,
                    onToggle = { onToggleBuiltIn(HomeBuiltInSection.FROM_ARTISTS, it) },
                ),
                AndroidHomeCardTileSpec(
                    title = stringResource(R.string.home_clips_title),
                    description = stringResource(R.string.home_customizer_clips_desc),
                    icon = Icons.Rounded.PlayCircle,
                    activePolygon = MaterialShapes.Cookie9Sided,
                    checked = HomeBuiltInSection.HOME_CLIPS.key !in layoutConfig.hidden,
                    onToggle = { onToggleBuiltIn(HomeBuiltInSection.HOME_CLIPS, it) },
                ),
                AndroidHomeCardTileSpec(
                    title = stringResource(R.string.studio_latest_upload),
                    description = stringResource(R.string.home_customizer_upload_desc),
                    icon = Icons.Rounded.CloudUpload,
                    activePolygon = MaterialShapes.Pentagon,
                    checked = HomeBuiltInSection.LATEST_UPLOAD.key !in layoutConfig.hidden,
                    onToggle = { onToggleBuiltIn(HomeBuiltInSection.LATEST_UPLOAD, it) },
                ),
                AndroidHomeCardTileSpec(
                    title = stringResource(R.string.home_customizer_sc_shelves),
                    description = stringResource(R.string.home_customizer_sc_shelves_desc),
                    icon = Icons.Rounded.Cloud,
                    activePolygon = MaterialShapes.Puffy,
                    checked = layoutConfig.showSoundCloudShelves,
                    onToggle = { onLayoutConfigChange(layoutConfig.copy(showSoundCloudShelves = it)) },
                ),
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cols = if (maxWidth >= 780.dp) 4 else 2
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    tiles.chunked(cols).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { spec ->
                                AndroidHomeExpressiveFeatureTile(spec, Modifier.weight(1f))
                            }
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        CustomizerSection(title = stringResource(R.string.home_customizer_feed_display)) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = scheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.home_customizer_density), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        ExpressiveConnectedButtonGroup(
                            options = HomeFeedDensity.entries,
                            selectedOption = layoutConfig.density,
                            onOptionSelected = { onLayoutConfigChange(layoutConfig.copy(density = it)) },
                            fillMaxWidth = true,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            uncheckedContainerColor = scheme.surfaceContainerHigh,
                            checkedContainerColor = scheme.secondaryContainer,
                            checkedContentColor = scheme.onSecondaryContainer,
                            labelProvider = { d ->
                                val label = if (d == HomeFeedDensity.COMFORTABLE) {
                                    stringResource(R.string.home_customizer_density_comfortable)
                                } else {
                                    stringResource(R.string.home_customizer_density_compact)
                                }
                                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            },
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.home_customizer_new_sections), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        ExpressiveConnectedButtonGroup(
                            options = HomeNewSectionsPlacement.entries,
                            selectedOption = layoutConfig.newSectionsPlacement,
                            onOptionSelected = { onLayoutConfigChange(layoutConfig.copy(newSectionsPlacement = it)) },
                            fillMaxWidth = true,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                            uncheckedContainerColor = scheme.surfaceContainerHigh,
                            checkedContainerColor = scheme.secondaryContainer,
                            checkedContentColor = scheme.onSecondaryContainer,
                            labelProvider = { p ->
                                val label = when (p) {
                                    HomeNewSectionsPlacement.DEFAULT_SPOT -> stringResource(R.string.home_customizer_new_default)
                                    HomeNewSectionsPlacement.TOP_OF_FEED -> stringResource(R.string.home_customizer_new_top)
                                    HomeNewSectionsPlacement.BOTTOM -> stringResource(R.string.home_customizer_new_bottom)
                                }
                                Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                        )
                    }
                }
            }
        }

        // Shelf titles: the very same settings rows as the rest of the app
        CustomizerSection(title = stringResource(R.string.home_customizer_shelf_titles)) {
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SettingsItem(
                    shape = getSettingsShape(2, 0),
                    title = stringResource(R.string.home_customizer_show_subtitles),
                    subtitle = stringResource(R.string.home_customizer_show_subtitles_desc),
                    icon = Icons.Rounded.Subtitles,
                    hasSwitch = true,
                    switchState = layoutConfig.showSubtitles,
                    onSwitchChange = { onLayoutConfigChange(layoutConfig.copy(showSubtitles = it)) },
                )
                SettingsItem(
                    shape = getSettingsShape(2, 1),
                    title = stringResource(R.string.home_customizer_show_badges),
                    subtitle = stringResource(R.string.home_customizer_show_badges_desc),
                    icon = Icons.Rounded.AutoAwesome,
                    hasSwitch = true,
                    switchState = layoutConfig.showSectionBadges,
                    onSwitchChange = { onLayoutConfigChange(layoutConfig.copy(showSectionBadges = it)) },
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = scheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier.size(36.dp).clip(MaterialShapes.Sunny.toShape()).background(scheme.tertiaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Cloud, contentDescription = null, tint = scheme.onTertiaryContainer, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = stringResource(R.string.home_customizer_dynamic_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalIconButton(
                    onClick = onRefreshFeed,
                    enabled = !isRefreshing,
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.home_customizer_refresh), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun AndroidHomeExpressiveFeatureTile(
    spec: AndroidHomeCardTileSpec,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = animatePaletteColor(
        selected = spec.checked,
        selectedColor = scheme.secondaryContainer,
        unselectedColor = scheme.surfaceContainer,
        animationSpec = tween(160),
        label = "homeCardTileBg",
    )
    val fg by animateColorAsState(
        if (spec.checked) scheme.onSecondaryContainer else scheme.onSurface,
        tween(160),
        label = "homeCardTileFg",
    )
    val iconBg by animateColorAsState(
        if (spec.checked) scheme.secondary else scheme.surfaceContainerHighest,
        tween(160),
        label = "homeCardTileIconBg",
    )
    val iconFg by animateColorAsState(
        if (spec.checked) scheme.onSecondary else scheme.onSurfaceVariant,
        tween(160),
        label = "homeCardTileIconFg",
    )
    val iconShape = rememberMorphingPolygonShape(
        from = MaterialShapes.Circle,
        to = spec.activePolygon,
        active = spec.checked,
    )
    Column(
        modifier = modifier
            .height(136.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = ripple()) { spec.onToggle(!spec.checked) }
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                Modifier.size(38.dp).clip(iconShape).background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(spec.icon, contentDescription = null, tint = iconFg, modifier = Modifier.size(19.dp))
            }
            HomeCustomizerSwitch(checked = spec.checked, onCheckedChange = null)
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = spec.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = spec.description,
                style = MaterialTheme.typography.bodySmall,
                color = fg.copy(alpha = 0.78f),
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
