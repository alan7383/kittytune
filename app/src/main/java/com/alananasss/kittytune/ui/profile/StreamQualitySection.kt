package com.alananasss.kittytune.ui.profile

import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.DataSaver
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.SettingsGroupTitle
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable

/** Stream quality and the data saver that overrides it. */
@Composable
internal fun StreamQualitySection() {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }
    var dataSaverEnabled by remember { mutableStateOf(prefs.getDataSaverEnabled()) }
    var dataSaverMeteredOnly by remember { mutableStateOf(prefs.getDataSaverMeteredOnly()) }
    var dataSaverLyricsRestrict by remember { mutableStateOf(prefs.getDataSaverLyricsRestrictEnabled()) }
    var dataSaverLyricsProviders by remember { mutableStateOf(prefs.getDataSaverLyricsProviders()) }
    var showDataSaverLyricsDialog by remember { mutableStateOf(false) }
    var audioQuality by remember { mutableStateOf(prefs.getAudioQuality()) }
    var showQualityDialog by remember { mutableStateOf(false) }
    // Re-computed on every recomposition of the screen: flipping either switch above
    // re-reads it, so the forced-eco state never goes stale while the user is looking.
    val dataSaverActive = DataSaver.isActive(context)

    if (showQualityDialog) {
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            title = { Text(stringResource(R.string.pref_quality)) },
            text = {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .hapticClickable {
                                audioQuality = "HIGH"
                                prefs.setAudioQuality("HIGH")
                                showQualityDialog = false
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = audioQuality == "HIGH", onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(stringResource(R.string.quality_high), fontWeight = FontWeight.SemiBold)
                            Text(stringResource(R.string.quality_high_sub), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .hapticClickable {
                                audioQuality = "LOW"
                                prefs.setAudioQuality("LOW")
                                showQualityDialog = false
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = audioQuality == "LOW", onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(stringResource(R.string.quality_low), fontWeight = FontWeight.SemiBold)
                            Text(stringResource(R.string.quality_low_sub), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = hapticAction(HapticKind.UI) { showQualityDialog = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    if (showDataSaverLyricsDialog) {
        DataSaverLyricsProvidersDialog(
            prefs = prefs,
            onDismiss = { showDataSaverLyricsDialog = false },
            onSaved = { dataSaverLyricsProviders = it },
        )
    }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        SettingsGroupTitle(stringResource(R.string.quality_data_section))

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // The one traffic switch: eco streams everywhere, light covers,
            // no animated artwork. Nested item appears only while it is on.
            SettingsItem(
                shape = RoundedCornerShape(
                    topStart = 24.dp,
                    topEnd = 24.dp,
                    bottomStart = 4.dp,
                    bottomEnd = 4.dp
                ),
                title = stringResource(R.string.data_saver_title),
                subtitle = stringResource(R.string.data_saver_sub),
                icon = Icons.Rounded.DataSaverOn,
                hasSwitch = true,
                switchState = dataSaverEnabled,
                onSwitchChange = { dataSaverEnabled = it; prefs.setDataSaverEnabled(it) },
                highlightKey = "pref_data_saver"
            )

            AnimatedVisibility(
                visible = dataSaverEnabled,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SettingsItem(
                        shape = RoundedCornerShape(4.dp),
                        title = stringResource(R.string.data_saver_metered_only),
                        subtitle = stringResource(R.string.data_saver_metered_only_sub),
                        hasSwitch = true,
                        switchState = dataSaverMeteredOnly,
                        onSwitchChange = { dataSaverMeteredOnly = it; prefs.setDataSaverMeteredOnly(it) }
                    )

                    // Lyrics lookups are a surprising amount of traffic on a weak
                    // network: 15 providers × several spellings per track. The
                    // allowlist below trims that without touching normal playback.
                    SettingsItem(
                        shape = RoundedCornerShape(4.dp),
                        title = stringResource(R.string.data_saver_lyrics_restrict_title),
                        subtitle = stringResource(R.string.data_saver_lyrics_restrict_sub),
                        hasSwitch = true,
                        switchState = dataSaverLyricsRestrict,
                        onSwitchChange = {
                            dataSaverLyricsRestrict = it
                            prefs.setDataSaverLyricsRestrictEnabled(it)
                        },
                        highlightKey = "pref_data_saver_lyrics"
                    )

                    AnimatedVisibility(
                        visible = dataSaverLyricsRestrict,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        SettingsItem(
                            shape = RoundedCornerShape(4.dp),
                            title = stringResource(R.string.data_saver_lyrics_sources_title),
                            subtitle = dataSaverLyricsProviders.joinToString(", ") { it.displayName },
                            onClick = hapticAction(HapticKind.UI) { showDataSaverLyricsDialog = true }
                        )
                    }
                }
            }

            // Stream quality, moved here from the audio screen. While the data
            // saver is active the choice is overridden — the row reflects that
            // and stops opening the dialog until the saver lets go.
            SettingsItem(
                shape = RoundedCornerShape(
                    topStart = 4.dp,
                    topEnd = 4.dp,
                    bottomStart = 24.dp,
                    bottomEnd = 24.dp
                ),
                title = stringResource(R.string.pref_quality),
                subtitle = when {
                    dataSaverActive -> stringResource(R.string.data_saver_forced_eco)
                    audioQuality == "HIGH" -> stringResource(R.string.quality_high)
                    else -> stringResource(R.string.quality_low)
                },
                icon = Icons.Rounded.GraphicEq,
                onClick = hapticAction(HapticKind.UI) { showQualityDialog = true }.takeUnless { dataSaverActive },
                highlightKey = "pref_quality"
            )
        }
    }

}
