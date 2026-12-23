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

/** What a search leaves out. */
@Composable
fun SearchResultsSettingsScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }
    var verifiedFilterEnabled by remember { mutableStateOf(prefs.getVerifiedFilterEnabled()) }
    var hideVideoSongsEnabled by remember { mutableStateOf(prefs.getHideVideoSongs()) }
    var hideYoutubeShortsEnabled by remember { mutableStateOf(prefs.getHideYoutubeShorts()) }
    var rememberSearchFilter by remember { mutableStateOf(prefs.getRememberSearchFilter()) }

    val listState = rememberLazyListState()

    AutoScrollToHighlightedItem(
        listState = listState,
        keyToIndex = mapOf(
            "pref_verified_filter" to 0,
            "pref_hide_video_songs" to 0,
            "pref_hide_youtube_shorts" to 0,
            "pref_remember_search_filter" to 0,
        )
    )

    SettingsScaffold(
        title = stringResource(R.string.settings_page_results),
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
                    title = stringResource(R.string.settings_page_results),
                    items = buildList {
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_verified_filter),
                                subtitle = stringResource(R.string.pref_verified_filter_sub),
                                icon = Icons.Rounded.Verified,
                                hasSwitch = true,
                                switchState = verifiedFilterEnabled,
                                onSwitchChange = {
                                    verifiedFilterEnabled = it
                                    prefs.setVerifiedFilterEnabled(it)
                                },
                                highlightKey = "pref_verified_filter"
                            )
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_hide_video_songs),
                                subtitle = stringResource(R.string.pref_hide_video_songs_sub),
                                hasSwitch = true,
                                switchState = hideVideoSongsEnabled,
                                onSwitchChange = {
                                    hideVideoSongsEnabled = it
                                    prefs.setHideVideoSongs(it)
                                },
                                highlightKey = "pref_hide_video_songs"
                            )
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_hide_youtube_shorts),
                                subtitle = stringResource(R.string.pref_hide_youtube_shorts_sub),
                                hasSwitch = true,
                                switchState = hideYoutubeShortsEnabled,
                                onSwitchChange = {
                                    hideYoutubeShortsEnabled = it
                                    prefs.setHideYoutubeShorts(it)
                                },
                                highlightKey = "pref_hide_youtube_shorts"
                            )
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_remember_search_filter),
                                subtitle = stringResource(R.string.pref_remember_search_filter_sub),
                                icon = Icons.Rounded.FilterList,
                                hasSwitch = true,
                                switchState = rememberSearchFilter,
                                onSwitchChange = {
                                    rememberSearchFilter = it
                                    prefs.setRememberSearchFilter(it)
                                },
                                highlightKey = "pref_remember_search_filter"
                            )
                        }
                    }
                )
            }
        }
    }
}

/** Pausing what the app remembers of listens and searches. */
@Composable
fun HistorySettingsScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }
    var pauseListenHistory by remember { mutableStateOf(prefs.getPauseListenHistory()) }
    var pauseSearchHistory by remember { mutableStateOf(prefs.getPauseSearchHistory()) }

    val listState = rememberLazyListState()

    AutoScrollToHighlightedItem(
        listState = listState,
        keyToIndex = mapOf(
            "pref_pause_listen_history" to 0,
            "pref_pause_search_history" to 0,
        )
    )

    SettingsScaffold(
        title = stringResource(R.string.settings_page_history),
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
                    title = stringResource(R.string.settings_page_history),
                    items = buildList {
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_pause_listen_history),
                                subtitle = stringResource(R.string.pref_pause_listen_history_sub),
                                hasSwitch = true,
                                switchState = pauseListenHistory,
                                onSwitchChange = { pauseListenHistory = it; prefs.setPauseListenHistory(it) },
                                highlightKey = "pref_pause_listen_history"
                            )
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_pause_search_history),
                                subtitle = stringResource(R.string.pref_pause_search_history_sub),
                                hasSwitch = true,
                                switchState = pauseSearchHistory,
                                onSwitchChange = { pauseSearchHistory = it; prefs.setPauseSearchHistory(it) },
                                highlightKey = "pref_pause_search_history"
                            )
                        }
                    }
                )
            }
        }
    }
}
