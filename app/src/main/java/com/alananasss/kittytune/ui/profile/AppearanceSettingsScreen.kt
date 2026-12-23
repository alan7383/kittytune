package com.alananasss.kittytune.ui.profile

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.animation.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.domain.getHighResAvatarUrl
import com.alananasss.kittytune.domain.isDefaultAvatar
import com.alananasss.kittytune.ui.home.HomeHeroData
import com.alananasss.kittytune.ui.home.sampleHeroShortcuts
import com.alananasss.kittytune.ui.home.titleRes
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable
import com.alananasss.kittytune.data.local.AppLanguage
import com.alananasss.kittytune.data.local.LibraryCategoryLayout
import com.alananasss.kittytune.data.local.PlayerActionButtonSlot
import com.alananasss.kittytune.data.local.PlayerBackgroundStyle
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.local.StartDestination
import com.alananasss.kittytune.data.local.TrackRemovalMethod
import com.alananasss.kittytune.ui.common.AutoScrollToHighlightedItem
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsGroupTitle
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.SettingsScaffold
import com.alananasss.kittytune.ui.common.Slider
import com.alananasss.kittytune.ui.common.SplitSettingsItem
import com.alananasss.kittytune.ui.common.TrackRemovalMethodDialog
import com.alananasss.kittytune.ui.common.getSettingsShape
import com.alananasss.kittytune.ui.common.trackRemovalMethodIcon

@Composable
fun AppearanceSettingsScreen(
    onNavigateToBottomBarSettings: () -> Unit,
    onNavigateToAppIconSettings: () -> Unit,
    onNavigateToPlayerCustomization: () -> Unit,
    onBackClick: () -> Unit,
    previewUser: User? = null,
    onNavigateToHomeCustomization: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }


    var customFontEnabled by remember { mutableStateOf(prefs.getCustomFontEnabled()) }
    var appIcon by remember { mutableStateOf(prefs.getAppIconId()) }
    var lyricsUnderCover by remember { mutableStateOf(prefs.getLyricsUnderCoverEnabled()) }
    var animatedCovers by remember { mutableStateOf(prefs.getAnimatedCoversEnabled()) }
    var animatedCoversFadeUi by remember { mutableStateOf(prefs.getAnimatedCoversFadeUiEnabled()) }
    val gyroscopeCovers by remember(prefs) { prefs.getGyroscopeCoversFlow() }
        .collectAsState(initial = prefs.getGyroscopeCoversEnabled())
    val gyroFlatCover by remember(prefs) { prefs.getGyroscopeFlatCoverFlow() }
        .collectAsState(initial = prefs.getGyroscopeFlatCover())
    var animatedArtistProfiles by remember { mutableStateOf(prefs.getAnimatedArtistProfilesEnabled()) }
    var libraryCategoryLayout by remember { mutableStateOf(prefs.getLibraryCategoryLayout()) }
    var achievementPopupsEnabled by remember { mutableStateOf(prefs.getAchievementPopupsEnabled()) }
    val showHomeListeningStats by remember(prefs) { prefs.getShowHomeListeningStatsFlow() }
        .collectAsState(initial = prefs.getShowHomeListeningStats())
    val showHomeYourMix by remember(prefs) { prefs.getShowHomeYourMixFlow() }
        .collectAsState(initial = prefs.getShowHomeYourMix())
    val showHomeMyWave by remember(prefs) { prefs.getShowHomeMyWaveFlow() }
        .collectAsState(initial = prefs.getShowHomeMyWave())
    val showHomeCharts by remember(prefs) { prefs.getShowHomeChartsFlow() }
        .collectAsState(initial = prefs.getShowHomeCharts())
    val heroConfig by remember(prefs) { prefs.getHomeHeroConfigFlow() }
        .collectAsState(initial = prefs.getHomeHeroConfig())
    val likedTracks by com.alananasss.kittytune.data.LikeRepository.likedTracks.collectAsState()

    var feedVideoSamples by remember { mutableStateOf(prefs.getFeedVideoSamplesEnabled()) }
    var feedOfficialOnly by remember { mutableStateOf(prefs.getFeedOfficialOnlyEnabled()) }


    var showFontConfigDialog by remember { mutableStateOf(false) }
    var showCategoryLayoutDialog by remember { mutableStateOf(false) }
    val trackRemovalMethodPref by prefs.getTrackRemovalMethodFlow().collectAsState(initial = prefs.getTrackRemovalMethod())
    var trackRemovalMethod by remember { mutableStateOf(prefs.getTrackRemovalMethod()) }
    LaunchedEffect(trackRemovalMethodPref) {
        trackRemovalMethod = trackRemovalMethodPref
    }
    var showTrackRemovalDialog by remember { mutableStateOf(false) }

    if (showFontConfigDialog) {
        var wght by remember { mutableFloatStateOf(prefs.getFontWght().toFloat()) }
        var wdth by remember { mutableFloatStateOf(prefs.getFontWdth()) }
        var slnt by remember { mutableFloatStateOf(prefs.getFontSlnt()) }
        var rond by remember { mutableFloatStateOf(prefs.getFontRond()) }
        var grad by remember { mutableFloatStateOf(prefs.getFontGrad()) }
        var opsz by remember { mutableFloatStateOf(prefs.getFontOpsz()) }

        fun applyPreset(pWght: Float, pWdth: Float, pSlnt: Float, pRond: Float, pGrad: Float, pOpsz: Float) {
            wght = pWght; prefs.setFontWght(pWght.toInt())
            wdth = pWdth; prefs.setFontWdth(pWdth)
            slnt = pSlnt; prefs.setFontSlnt(pSlnt)
            rond = pRond; prefs.setFontRond(pRond)
            grad = pGrad; prefs.setFontGrad(pGrad)
            opsz = pOpsz; prefs.setFontOpsz(pOpsz)
        }

        AlertDialog(
            onDismissRequest = { showFontConfigDialog = false },
            title = { Text(stringResource(R.string.dialog_font_settings_title), fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        item {
                            AssistChip(
                                onClick = hapticAction(HapticKind.UI) { applyPreset(400f, 100f, 0f, 0f, 0f, 14f) },
                                label = { Text(stringResource(R.string.font_preset_default)) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = hapticAction(HapticKind.UI) { applyPreset(600f, 100f, 0f, 100f, 0f, 14f) },
                                label = { Text(stringResource(R.string.font_preset_rounded)) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = hapticAction(HapticKind.UI) { applyPreset(250f, 105f, 0f, 0f, 0f, 14f) },
                                label = { Text(stringResource(R.string.font_preset_elegant)) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = hapticAction(HapticKind.UI) { applyPreset(900f, 110f, 0f, 50f, 0f, 14f) },
                                label = { Text(stringResource(R.string.font_preset_chunky)) }
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.dialog_font_weight, wght.toInt()), style = MaterialTheme.typography.bodyMedium)
                        }
                        Slider(
                            value = wght,
                            onValueChange = { wght = it; prefs.setFontWght(it.toInt()) },
                            valueRange = 100f..1000f,
                            steps = 18
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.dialog_font_width, wdth.toInt()), style = MaterialTheme.typography.bodyMedium)
                        }
                        Slider(
                            value = wdth,
                            onValueChange = { wdth = it; prefs.setFontWdth(it) },
                            valueRange = 25f..151f
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.dialog_font_slant, slnt.toInt()), style = MaterialTheme.typography.bodyMedium)
                        }
                        Slider(
                            value = slnt,
                            onValueChange = { slnt = it; prefs.setFontSlnt(it) },
                            valueRange = -10f..0f
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.dialog_font_roundness, rond.toInt()), style = MaterialTheme.typography.bodyMedium)
                        }
                        Slider(
                            value = rond,
                            onValueChange = { rond = it; prefs.setFontRond(it) },
                            valueRange = 0f..100f
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) { showFontConfigDialog = false }) {
                    Text(stringResource(R.string.btn_close))
                }
            },
            dismissButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) { applyPreset(400f, 100f, 0f, 0f, 0f, 14f) }) {
                    Text(stringResource(R.string.btn_reset))
                }
            }
        )
    }

    if (showCategoryLayoutDialog) {
        AlertDialog(
            onDismissRequest = { showCategoryLayoutDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.pref_library_category_layout_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LibraryCategoryLayout.entries.forEach { layoutOption ->
                        val isSelected = libraryCategoryLayout == layoutOption
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .hapticClickable {
                                    libraryCategoryLayout = layoutOption
                                    prefs.setLibraryCategoryLayout(layoutOption)
                                    showCategoryLayoutDialog = false
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = null
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = stringResource(layoutOption.titleRes),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(layoutOption.descRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) { showCategoryLayoutDialog = false }) {
                    Text(stringResource(R.string.btn_close))
                }
            }
        )
    }

    if (showTrackRemovalDialog) {
        TrackRemovalMethodDialog(
            selectedMethod = trackRemovalMethod,
            onMethodSelected = { method ->
                trackRemovalMethod = method
                prefs.setTrackRemovalMethod(method)
                showTrackRemovalDialog = false
            },
            onDismissRequest = { showTrackRemovalDialog = false }
        )
    }

    val listState = rememberLazyListState()

    AutoScrollToHighlightedItem(
        listState = listState,
        keyToIndex = mapOf(
            "pref_font_custom" to 0,
            "pref_font_variations" to 0,
            "pref_app_icon" to 0,
            "pref_animated_covers" to 1,
            "pref_animated_covers_fade_ui" to 1,
            "pref_gyroscope_covers" to 1,
            "pref_gyro_flat_cover" to 1,
            "pref_animated_artist_profiles" to 1,
            "pref_lyrics_under_cover" to 1,
            "pref_feed_official_only" to 2,
            "pref_feed_video_samples" to 2,
            "pref_library_category_layout" to 3,
            "pref_track_removal" to 3,
            "pref_achievement_popups" to 3,
            "pref_home_listening_stats" to 4,
            "pref_home_your_mix" to 4,
            "pref_home_my_wave" to 4,
            "pref_home_charts" to 4
        )
    )

    SettingsScaffold(
        title = stringResource(R.string.settings_page_display),
        onBackClick = onBackClick
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
            contentPadding = PaddingValues(bottom = 180.dp)
        ) {
            // Section: Fenêtre et texte (Window & Text / Typography)
            item {
                SettingsGroup(
                    title = stringResource(R.string.settings_group_window),
                    items = listOf(
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_font_custom_title),
                                subtitle = stringResource(R.string.pref_font_custom_subtitle),
                                icon = Icons.Rounded.TextFields,
                                hasSwitch = true,
                                switchState = customFontEnabled,
                                onSwitchChange = {
                                    customFontEnabled = it
                                    prefs.setCustomFontEnabled(it)
                                },
                                highlightKey = "pref_font_custom"
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_font_variations_title),
                                subtitle = stringResource(R.string.pref_font_variations_subtitle),
                                icon = Icons.Rounded.Tune,
                                onClick = hapticAction(HapticKind.UI) { showFontConfigDialog = true },
                                highlightKey = "pref_font_variations"
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_app_icon_title),
                                subtitle = stringResource(R.string.pref_app_icon_subtitle),
                                trailingText = getAppIconDisplayName(context, appIcon),
                                icon = Icons.Rounded.Apps,
                                onClick = onNavigateToAppIconSettings,
                                highlightKey = "pref_app_icon"
                            )
                        }
                    )
                )
            }

            // Section: Pochettes (Covers & Artwork)
            item {
                SettingsGroup(
                    title = stringResource(R.string.settings_group_covers),
                    items = buildList {
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_animated_covers),
                                subtitle = stringResource(R.string.pref_animated_covers_desc),
                                icon = Icons.Rounded.PlayCircle,
                                hasSwitch = true,
                                switchState = animatedCovers,
                                onSwitchChange = {
                                    animatedCovers = it
                                    prefs.setAnimatedCoversEnabled(it)
                                },
                                highlightKey = "pref_animated_covers"
                            )
                        }
                        if (animatedCovers) {
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_animated_covers_fade_ui),
                                    subtitle = stringResource(R.string.pref_animated_covers_fade_ui_desc),
                                    icon = Icons.Rounded.Opacity,
                                    hasSwitch = true,
                                    switchState = animatedCoversFadeUi,
                                    onSwitchChange = {
                                        animatedCoversFadeUi = it
                                        prefs.setAnimatedCoversFadeUiEnabled(it)
                                    },
                                    highlightKey = "pref_animated_covers_fade_ui"
                                )
                            }
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_gyroscope_covers),
                                subtitle = stringResource(R.string.pref_gyroscope_covers_desc),
                                icon = Icons.Rounded.Layers,
                                hasSwitch = true,
                                switchState = gyroscopeCovers,
                                onSwitchChange = prefs::setGyroscopeCoversEnabled,
                                highlightKey = "pref_gyroscope_covers"
                            )
                        }
                        if (gyroscopeCovers) {
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_gyro_flat_cover),
                                    subtitle = stringResource(R.string.pref_gyro_flat_cover_desc),
                                    icon = Icons.Rounded.CropSquare,
                                    hasSwitch = true,
                                    switchState = gyroFlatCover,
                                    onSwitchChange = prefs::setGyroscopeFlatCover,
                                    highlightKey = "pref_gyro_flat_cover"
                                )
                            }
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_animated_artist_profiles),
                                subtitle = stringResource(R.string.pref_animated_artist_profiles_desc),
                                icon = Icons.Rounded.AccountCircle,
                                hasSwitch = true,
                                switchState = animatedArtistProfiles,
                                onSwitchChange = {
                                    animatedArtistProfiles = it
                                    prefs.setAnimatedArtistProfilesEnabled(it)
                                },
                                highlightKey = "pref_animated_artist_profiles"
                            )
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_lyrics_under_cover),
                                subtitle = stringResource(R.string.pref_lyrics_under_cover_sub),
                                icon = Icons.Rounded.Lyrics,
                                hasSwitch = true,
                                switchState = lyricsUnderCover,
                                onSwitchChange = {
                                    lyricsUnderCover = it
                                    prefs.setLyricsUnderCoverEnabled(it)
                                },
                                highlightKey = "pref_lyrics_under_cover"
                            )
                        }
                    }
                )
            }

            // Section: Feed visuals — what moves on the active feed card
            item {
                SettingsGroup(
                    title = stringResource(R.string.settings_group_feed),
                    items = buildList {
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_feed_official_only),
                                subtitle = stringResource(R.string.pref_feed_official_only_desc),
                                icon = Icons.Rounded.Verified,
                                hasSwitch = true,
                                switchState = feedOfficialOnly,
                                onSwitchChange = {
                                    feedOfficialOnly = it
                                    prefs.setFeedOfficialOnlyEnabled(it)
                                },
                                highlightKey = "pref_feed_official_only"
                            )
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_feed_video_samples),
                                subtitle = stringResource(R.string.pref_feed_video_samples_desc),
                                icon = Icons.Rounded.PlayArrow,
                                hasSwitch = true,
                                switchState = feedVideoSamples,
                                onSwitchChange = {
                                    feedVideoSamples = it
                                    prefs.setFeedVideoSamplesEnabled(it)
                                },
                                highlightKey = "pref_feed_video_samples"
                            )
                        }
                    }
                )
            }

            // Section: Layouts & UI Display
            item {
                SettingsGroup(
                    title = stringResource(R.string.settings_cat_general),
                    items = listOf(
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_library_category_layout_title),
                                subtitle = stringResource(libraryCategoryLayout.titleRes),
                                icon = Icons.Rounded.FilterList,
                                onClick = hapticAction(HapticKind.UI) { showCategoryLayoutDialog = true },
                                highlightKey = "pref_library_category_layout"
                            )
                        },

                        { shape ->
                            SplitSettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_track_removal_title),
                                subtitle = stringResource(trackRemovalMethod.titleRes),
                                icon = trackRemovalMethodIcon(trackRemovalMethod),
                                onClick = hapticAction(HapticKind.UI) { showTrackRemovalDialog = true },
                                switchState = trackRemovalMethod.isRemovalAllowed,
                                onSwitchChange = { enabled ->
                                    prefs.setTrackRemovalEnabled(enabled)
                                    trackRemovalMethod = prefs.getTrackRemovalMethod()
                                },
                                highlightKey = "pref_track_removal"
                            )
                        },

                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_achievement_popups),
                                subtitle = stringResource(R.string.pref_achievement_popups_sub),
                                icon = Icons.Rounded.EmojiEvents,
                                hasSwitch = true,
                                switchState = achievementPopupsEnabled,
                                onSwitchChange = {
                                    achievementPopupsEnabled = it
                                    prefs.setAchievementPopupsEnabled(it)
                                },
                                highlightKey = "pref_achievement_popups"
                            )
                        }
                    )
                )
            }

            // Section: Home Screen Cards
            item {
                SettingsGroup(
                    title = stringResource(R.string.pref_home_cards_group_title),
                    items = listOf(
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.home_customizer_title),
                                subtitle = stringResource(R.string.home_customizer_settings_desc),
                                trailingText = stringResource(heroConfig.style.titleRes()),
                                icon = Icons.Rounded.DashboardCustomize,
                                onClick = { onNavigateToHomeCustomization?.invoke() },
                                highlightKey = "pref_home_header",
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.listening_stats_title),
                                subtitle = stringResource(R.string.pref_home_listening_stats_desc),
                                icon = Icons.Rounded.BarChart,
                                hasSwitch = true,
                                switchState = showHomeListeningStats,
                                onSwitchChange = { prefs.setShowHomeListeningStats(it) },
                                highlightKey = "pref_home_listening_stats"
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.mix_title),
                                subtitle = stringResource(R.string.pref_home_your_mix_desc),
                                icon = Icons.Rounded.AutoAwesome,
                                hasSwitch = true,
                                switchState = showHomeYourMix,
                                onSwitchChange = { prefs.setShowHomeYourMix(it) },
                                highlightKey = "pref_home_your_mix"
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.wave_title),
                                subtitle = stringResource(R.string.pref_home_my_wave_desc),
                                icon = Icons.Rounded.Waves,
                                hasSwitch = true,
                                switchState = showHomeMyWave,
                                onSwitchChange = { prefs.setShowHomeMyWave(it) },
                                highlightKey = "pref_home_my_wave"
                            )
                        },
                        { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.chart_section_title),
                                subtitle = stringResource(R.string.pref_home_charts_desc),
                                icon = Icons.Rounded.TrendingUp,
                                hasSwitch = true,
                                switchState = showHomeCharts,
                                onSwitchChange = { prefs.setShowHomeCharts(it) },
                                highlightKey = "pref_home_charts"
                            )
                        }
                    )
                )
            }
        }
    }

}

fun restartApp(context: Context) {
    com.alananasss.kittytune.utils.LocaleUtils.applyAppLanguage(context)
    com.alananasss.kittytune.data.network.RetrofitClient.resetClient()
    val activity = context.findActivity()
    if (activity != null) {
        val intent = Intent(activity, activity.javaClass)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity.startActivity(intent)
        activity.finish()
    } else {
        val packageManager = context.packageManager
        val intent = packageManager.getLaunchIntentForPackage(context.packageName)
        val componentName = intent?.component
        val mainIntent = Intent.makeRestartActivityTask(componentName)
        context.startActivity(mainIntent)
        Runtime.getRuntime().exit(0)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
