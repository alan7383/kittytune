package com.alananasss.kittytune.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.LibraryCategoryLayout
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.local.ReleaseDateDisplay
import com.alananasss.kittytune.data.local.StartDestination
import com.alananasss.kittytune.data.local.TrackRemovalMethod
import com.alananasss.kittytune.data.local.TrackSwipeAction
import com.alananasss.kittytune.ui.common.AutoScrollToHighlightedItem
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.SettingsScaffold
import com.alananasss.kittytune.ui.common.SplitSettingsItem
import com.alananasss.kittytune.ui.common.TrackRemovalMethodDialog
import com.alananasss.kittytune.ui.common.TrackSwipeActionDialog
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable
import com.alananasss.kittytune.ui.common.trackRemovalMethodIcon
import com.alananasss.kittytune.ui.home.titleRes

/** What the app opens on, the home screen's layout and the feed. The cards live in the customizer. */
@Composable
fun HomeScreenSettingsScreen(
    onOpenCustomizer: () -> Unit,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }
    var startDestination by remember { mutableStateOf(prefs.getStartDestination()) }
    var showStartDialog by remember { mutableStateOf(false) }
    val heroConfig by remember(prefs) { prefs.getHomeHeroConfigFlow() }
        .collectAsState(initial = prefs.getHomeHeroConfig())
    var feedVideoSamples by remember { mutableStateOf(prefs.getFeedVideoSamplesEnabled()) }
    var feedOfficialOnly by remember { mutableStateOf(prefs.getFeedOfficialOnlyEnabled()) }

    if (showStartDialog) {
        AlertDialog(
            onDismissRequest = { showStartDialog = false },
            title = { Text(stringResource(R.string.pref_start_screen)) },
            text = {
                Column {
                    val onSelected: (StartDestination) -> Unit = { selected ->
                        startDestination = selected
                        prefs.setStartDestination(selected)
                        showStartDialog = false
                    }
                    StartDestRadioButton(stringResource(R.string.nav_home), StartDestination.HOME, startDestination, onSelected)
                    StartDestRadioButton(stringResource(R.string.nav_library), StartDestination.LIBRARY, startDestination, onSelected)
                }
            },
            confirmButton = {}
        )
    }

    val listState = rememberLazyListState()

    AutoScrollToHighlightedItem(
        listState = listState,
        keyToIndex = mapOf(
            "pref_home_header" to 0,
            "pref_start_screen" to 0,
            "pref_feed_official_only" to 1,
            "pref_feed_video_samples" to 1,
        )
    )

    SettingsScaffold(
        title = stringResource(R.string.settings_page_home),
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
                    title = stringResource(R.string.settings_page_home),
                    items = buildList {
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.home_customizer_title),
                                subtitle = stringResource(R.string.home_customizer_settings_desc),
                                trailingText = stringResource(heroConfig.style.titleRes()),
                                icon = Icons.Rounded.DashboardCustomize,
                                onClick = onOpenCustomizer,
                                highlightKey = "pref_home_header",
                            )
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_start_screen),
                                subtitle = if (startDestination == StartDestination.HOME) {
                                    stringResource(R.string.nav_home)
                                } else {
                                    stringResource(R.string.nav_library)
                                },
                                icon = Icons.Rounded.Home,
                                onClick = hapticAction(HapticKind.UI) { showStartDialog = true },
                                highlightKey = "pref_start_screen"
                            )
                        }
                    }
                )
            }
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
        }
    }
}

/** How the library lists its categories, and what albums and playlists show. */
@Composable
fun LibrarySettingsScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }
    var libraryCategoryLayout by remember { mutableStateOf(prefs.getLibraryCategoryLayout()) }
    var showCategoryLayoutDialog by remember { mutableStateOf(false) }
    val trackRemovalMethodPref by prefs.getTrackRemovalMethodFlow().collectAsState(initial = prefs.getTrackRemovalMethod())
    var trackRemovalMethod by remember { mutableStateOf(prefs.getTrackRemovalMethod()) }
    LaunchedEffect(trackRemovalMethodPref) {
        trackRemovalMethod = trackRemovalMethodPref
    }
    var showTrackRemovalDialog by remember { mutableStateOf(false) }
    val trackSwipeActionPref by prefs.getTrackSwipeActionFlow().collectAsState(initial = prefs.getTrackSwipeAction())
    var trackSwipeAction by remember { mutableStateOf(prefs.getTrackSwipeAction()) }
    LaunchedEffect(trackSwipeActionPref) {
        trackSwipeAction = trackSwipeActionPref
    }
    var showTrackSwipeDialog by remember { mutableStateOf(false) }
    var showPlaylistTotalDuration by remember { mutableStateOf(prefs.getShowPlaylistTotalDuration()) }
    var albumReleaseDateDisplay by remember { mutableStateOf(prefs.getAlbumReleaseDateDisplay()) }
    var showReleaseDateDialog by remember { mutableStateOf(false) }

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

    if (showTrackSwipeDialog) {
        TrackSwipeActionDialog(
            currentAction = trackSwipeAction,
            onActionSelected = { action ->
                trackSwipeAction = action
                prefs.setTrackSwipeAction(action)
                showTrackSwipeDialog = false
            },
            onDismissRequest = { showTrackSwipeDialog = false }
        )
    }

    if (showReleaseDateDialog) {
        val releaseDateOptions = ReleaseDateDisplay.entries
        AlertDialog(
            onDismissRequest = { showReleaseDateDialog = false },
            title = { Text(stringResource(R.string.pref_album_release_date)) },
            text = {
                Column {
                    val onSelected: (ReleaseDateDisplay) -> Unit = { selected ->
                        albumReleaseDateDisplay = selected
                        prefs.setAlbumReleaseDateDisplay(selected)
                        showReleaseDateDialog = false
                    }
                    releaseDateOptions.forEach { option ->
                        val text = when (option) {
                            ReleaseDateDisplay.SHORT -> stringResource(R.string.pref_release_date_short)
                            ReleaseDateDisplay.FULL -> stringResource(R.string.pref_release_date_full)
                            ReleaseDateDisplay.OFF -> stringResource(R.string.pref_release_date_off)
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .hapticClickable { onSelected(option) }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = (option == albumReleaseDateDisplay), onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(text)
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    val listState = rememberLazyListState()

    AutoScrollToHighlightedItem(
        listState = listState,
        keyToIndex = mapOf(
            "pref_library_category_layout" to 0,
            "pref_track_removal" to 0,
            "pref_show_playlist_total_duration" to 0,
            "pref_album_release_date" to 0,
        )
    )

    SettingsScaffold(
        title = stringResource(R.string.nav_library),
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
                    title = stringResource(R.string.nav_library),
                    items = buildList {
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_library_category_layout_title),
                                subtitle = stringResource(libraryCategoryLayout.titleRes),
                                icon = Icons.Rounded.FilterList,
                                onClick = hapticAction(HapticKind.UI) { showCategoryLayoutDialog = true },
                                highlightKey = "pref_library_category_layout"
                            )
                        }
                        add { shape ->
                            SplitSettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_track_swipe_action_title),
                                subtitle = stringResource(trackSwipeAction.titleRes),
                                icon = Icons.Rounded.SwipeRight,
                                onClick = hapticAction(HapticKind.UI) { showTrackSwipeDialog = true },
                                switchState = trackSwipeAction == TrackSwipeAction.PLAY_NEXT,
                                onSwitchChange = { enabled ->
                                    val nextAction = if (enabled) {
                                        TrackSwipeAction.PLAY_NEXT
                                    } else {
                                        TrackSwipeAction.REMOVE
                                    }
                                    trackSwipeAction = nextAction
                                    prefs.setTrackSwipeAction(nextAction)
                                },
                                highlightKey = "pref_track_swipe_action"
                            )
                        }
                        add { shape ->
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
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_show_playlist_total_duration),
                                subtitle = stringResource(R.string.pref_show_playlist_total_duration_sub),
                                icon = Icons.Rounded.Schedule,
                                hasSwitch = true,
                                switchState = showPlaylistTotalDuration,
                                onSwitchChange = {
                                    showPlaylistTotalDuration = it
                                    prefs.setShowPlaylistTotalDuration(it)
                                },
                                highlightKey = "pref_show_playlist_total_duration"
                            )
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_album_release_date),
                                subtitle = when (albumReleaseDateDisplay) {
                                    ReleaseDateDisplay.OFF -> stringResource(R.string.pref_release_date_off)
                                    ReleaseDateDisplay.SHORT -> stringResource(R.string.pref_release_date_short)
                                    ReleaseDateDisplay.FULL -> stringResource(R.string.pref_release_date_full)
                                },
                                icon = Icons.Rounded.Event,
                                onClick = hapticAction(HapticKind.UI) { showReleaseDateDialog = true },
                                highlightKey = "pref_album_release_date"
                            )
                        }
                    }
                )
            }
        }
    }
}
