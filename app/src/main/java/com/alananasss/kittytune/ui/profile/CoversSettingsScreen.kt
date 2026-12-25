package com.alananasss.kittytune.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.ui.common.AutoScrollToHighlightedItem
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.SettingsScaffold

/** Animated and tilting covers, and the moving artist profiles. */
@Composable
fun CoversSettingsScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }
    var animatedCovers by remember { mutableStateOf(prefs.getAnimatedCoversEnabled()) }
    var animatedCoversFadeUi by remember { mutableStateOf(prefs.getAnimatedCoversFadeUiEnabled()) }
    val gyroscopeCovers by remember(prefs) { prefs.getGyroscopeCoversFlow() }
        .collectAsState(initial = prefs.getGyroscopeCoversEnabled())
    val gyroFlatCover by remember(prefs) { prefs.getGyroscopeFlatCoverFlow() }
        .collectAsState(initial = prefs.getGyroscopeFlatCover())
    var animatedArtistProfiles by remember { mutableStateOf(prefs.getAnimatedArtistProfilesEnabled()) }

    val musicVideo by remember(prefs) { prefs.getMusicVideoBackgroundFlow() }
        .collectAsState(initial = prefs.getMusicVideoBackgroundEnabled())
    val musicVideoBlur by remember(prefs) { prefs.getMusicVideoBlurFlow() }
        .collectAsState(initial = prefs.getMusicVideoBlurEnabled())

    val listState = rememberLazyListState()

    AutoScrollToHighlightedItem(
        listState = listState,
        keyToIndex = mapOf(
            "pref_animated_covers" to 0,
            "pref_animated_covers_fade_ui" to 0,
            "pref_music_video_background" to 0,
            "pref_music_video_blur" to 0,
            "pref_gyroscope_covers" to 0,
            "pref_gyro_flat_cover" to 0,
            "pref_animated_artist_profiles" to 0,
        )
    )

    SettingsScaffold(
        title = stringResource(R.string.settings_page_covers),
        onBackClick = onBackClick
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 180.dp)
        ) {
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
                                title = stringResource(R.string.pref_music_video_background),
                                subtitle = stringResource(R.string.pref_music_video_background_desc),
                                icon = Icons.Rounded.Movie,
                                hasSwitch = true,
                                switchState = musicVideo,
                                onSwitchChange = prefs::setMusicVideoBackgroundEnabled,
                                highlightKey = "pref_music_video_background"
                            )
                        }
                        if (musicVideo) {
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_music_video_blur),
                                    subtitle = stringResource(R.string.pref_music_video_blur_desc),
                                    icon = Icons.Rounded.BlurOn,
                                    hasSwitch = true,
                                    switchState = musicVideoBlur,
                                    onSwitchChange = prefs::setMusicVideoBlurEnabled,
                                    highlightKey = "pref_music_video_blur"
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
                    }
                )
            }
        }
    }
}
