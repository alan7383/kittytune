package com.alananasss.kittytune.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable
import com.alananasss.kittytune.data.local.AppLanguage
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.local.StartDestination
import androidx.compose.foundation.lazy.rememberLazyListState
import com.alananasss.kittytune.ui.common.AutoScrollToHighlightedItem
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.SettingsScaffold

/** The app itself: its language, updates, notices and experiments. */
@Composable
fun MiscGeneralSettingsScreen(
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }
    var appLanguage by remember { mutableStateOf(prefs.getAppLanguage()) }
    var autoUpdate by remember { mutableStateOf(prefs.getAutoUpdateEnabled()) }
    var betaUpdates by remember { mutableStateOf(prefs.getBetaUpdatesEnabled()) }
    var playlistOverflowParts by remember { mutableStateOf(prefs.getPlaylistOverflowPartsEnabled()) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showBetaWarning by remember { mutableStateOf(false) }
    var achievementPopupsEnabled by remember { mutableStateOf(prefs.getAchievementPopupsEnabled()) }

    if (showBetaWarning) {
        AlertDialog(
            onDismissRequest = { showBetaWarning = false },
            title = { Text(stringResource(R.string.beta_warning_title)) },
            text = { Text(stringResource(R.string.beta_warning_message)) },
            confirmButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) {
                    showBetaWarning = false
                    betaUpdates = true
                    prefs.setBetaUpdatesEnabled(true)
                }) { Text(stringResource(R.string.btn_enable)) }
            },
            dismissButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) { showBetaWarning = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(stringResource(R.string.pref_language)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val onSelected: (AppLanguage) -> Unit = { selected ->
                        appLanguage = selected
                        prefs.setAppLanguage(selected)
                        showLanguageDialog = false
                        restartApp(context)
                    }
                    LanguageRadioButton(stringResource(R.string.theme_system), AppLanguage.SYSTEM, appLanguage, onSelected)
                    LanguageRadioButton(stringResource(R.string.lang_french), AppLanguage.FRENCH, appLanguage, onSelected)
                    LanguageRadioButton(stringResource(R.string.lang_english), AppLanguage.ENGLISH, appLanguage, onSelected)
                    LanguageRadioButton(stringResource(R.string.lang_german), AppLanguage.GERMAN, appLanguage, onSelected)
                    LanguageRadioButton(stringResource(R.string.lang_russian), AppLanguage.RUSSIAN, appLanguage, onSelected)
                    LanguageRadioButton(stringResource(R.string.lang_hungarian), AppLanguage.HUNGARIAN, appLanguage, onSelected)
                    LanguageRadioButton(stringResource(R.string.lang_vietnamese), AppLanguage.VIETNAMESE, appLanguage, onSelected)
                    LanguageRadioButton(stringResource(R.string.lang_italian), AppLanguage.ITALIAN, appLanguage, onSelected)
                    LanguageRadioButton(stringResource(R.string.lang_turkish), AppLanguage.TURKISH, appLanguage, onSelected)
                    LanguageRadioButton(stringResource(R.string.lang_brazilian_portuguese), AppLanguage.BRAZILIAN_PORTUGUESE, appLanguage, onSelected)
                }
            },
            confirmButton = {}
        )
    }

    val listState = rememberLazyListState()

    AutoScrollToHighlightedItem(
        listState = listState,
        keyToIndex = mapOf(
            "pref_language" to 0,
            "pref_auto_update" to 0,
            "pref_beta_updates" to 0,
            "pref_achievement_popups" to 0,
            PLAYLIST_OVERFLOW_HIGHLIGHT_KEY to 1,
        )
    )

    SettingsScaffold(
        title = stringResource(R.string.settings_page_general),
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
                    title = stringResource(R.string.settings_page_general),
                    items = buildList {
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_language),
                                subtitle = when (appLanguage) {
                                    AppLanguage.SYSTEM -> stringResource(R.string.theme_system)
                                    AppLanguage.FRENCH -> stringResource(R.string.lang_french)
                                    AppLanguage.ENGLISH -> stringResource(R.string.lang_english)
                                    AppLanguage.GERMAN -> stringResource(R.string.lang_german)
                                    AppLanguage.HUNGARIAN -> stringResource(R.string.lang_hungarian)
                                    AppLanguage.RUSSIAN -> stringResource(R.string.lang_russian)
                                    AppLanguage.VIETNAMESE -> stringResource(R.string.lang_vietnamese)
                                    AppLanguage.ITALIAN -> stringResource(R.string.lang_italian)
                                    AppLanguage.TURKISH -> stringResource(R.string.lang_turkish)
                                    AppLanguage.BRAZILIAN_PORTUGUESE -> stringResource(R.string.lang_brazilian_portuguese)
                                },
                                icon = Icons.Rounded.Translate,
                                onClick = hapticAction(HapticKind.UI) { showLanguageDialog = true },
                                highlightKey = "pref_language"
                            )
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_auto_update),
                                subtitle = stringResource(R.string.pref_auto_update_sub),
                                icon = Icons.Rounded.SystemUpdate,
                                hasSwitch = true,
                                switchState = autoUpdate,
                                onSwitchChange = {
                                    autoUpdate = it
                                    prefs.setAutoUpdateEnabled(it)
                                },
                                highlightKey = "pref_auto_update"
                            )
                        }
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.beta_updates_title),
                                subtitle = stringResource(R.string.beta_updates_subtitle),
                                icon = Icons.Rounded.Science,
                                hasSwitch = true,
                                switchState = betaUpdates,
                                onSwitchChange = {
                                    if (it) {
                                        showBetaWarning = true
                                    } else {
                                        betaUpdates = false
                                        prefs.setBetaUpdatesEnabled(false)
                                    }
                                },
                                highlightKey = "pref_beta_updates"
                            )
                        }
                        add { shape ->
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
                    }
                )
            }
            item {
                SettingsGroup(
                    title = stringResource(R.string.settings_experimental_title),
                    items = buildList {
                        add { shape ->
                            SettingsItem(
                                shape = shape,
                                title = stringResource(R.string.pref_playlist_overflow_parts),
                                subtitle = stringResource(R.string.pref_playlist_overflow_parts_sub),
                                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                hasSwitch = true,
                                switchState = playlistOverflowParts,
                                onSwitchChange = {
                                    playlistOverflowParts = it
                                    prefs.setPlaylistOverflowPartsEnabled(it)
                                },
                                highlightKey = PLAYLIST_OVERFLOW_HIGHLIGHT_KEY
                            )
                        }
                    }
                )
            }
        }
    }
}

/** The settings row of the experimental 500+ playlists toggle, which the "playlist is full" message opens. */
const val PLAYLIST_OVERFLOW_HIGHLIGHT_KEY = "pref_playlist_overflow_parts"
/** The page that holds it. */
const val PLAYLIST_OVERFLOW_SETTINGS_ROUTE = "misc_general_settings"

@Composable
internal fun LanguageRadioButton(
    text: String,
    lang: AppLanguage,
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .hapticClickable { onSelect(lang) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = (lang == selected), onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}

@Composable
internal fun StartDestRadioButton(
    text: String,
    dest: StartDestination,
    selected: StartDestination,
    onSelect: (StartDestination) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .hapticClickable { onSelect(dest) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = (dest == selected), onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}
