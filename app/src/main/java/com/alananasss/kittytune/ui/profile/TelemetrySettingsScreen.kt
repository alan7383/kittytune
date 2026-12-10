package com.alananasss.kittytune.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Route
import com.alananasss.kittytune.ui.design.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.annotation.StringRes
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.network.SoundCloudTelemetryTracker
import com.alananasss.kittytune.ui.common.SettingsGroupTitle
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.SettingsScaffold
import com.alananasss.kittytune.ui.common.getSettingsShape
import java.text.DateFormat
import java.util.Date

/**
 * What KittyTune tells SoundCloud about the user's listening, one switch per kind of data,
 * with the queue and a log of what actually went out.
 */
@Composable
fun TelemetrySettingsScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }
    val isGuest = remember { TokenManager(context).isGuestMode() }
    SoundCloudTelemetryTracker.init(context)

    var plays by remember { mutableStateOf(prefs.getSoundCloudHistorySyncEnabled()) }
    var contexts by remember { mutableStateOf(prefs.getScTelemetryContextsEnabled()) }
    var source by remember { mutableStateOf(prefs.getScTelemetrySourceEnabled()) }
    var device by remember { mutableStateOf(prefs.getScTelemetryDeviceEnabled()) }
    var link by remember { mutableStateOf(prefs.getScTelemetryLinkAccountEnabled()) }
    var downloads by remember { mutableStateOf(prefs.getScTelemetryDownloadsEnabled()) }
    var alt by remember { mutableStateOf(prefs.getScTelemetryAltSourcesEnabled()) }
    var previews by remember { mutableStateOf(prefs.getScTelemetryPreviewsEnabled()) }
    var wifiOnly by remember { mutableStateOf(prefs.getScTelemetryWifiOnly()) }
    val privateSession by SoundCloudTelemetryTracker.privateSession.collectAsState()

    val pending by SoundCloudTelemetryTracker.pendingCount.collectAsState()
    val sent by SoundCloudTelemetryTracker.sentCount.collectAsState()
    val lastError by SoundCloudTelemetryTracker.lastError.collectAsState()
    val log by SoundCloudTelemetryTracker.log.collectAsState()
    var logExpanded by remember { mutableStateOf(false) }
    val timeFormat = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }

    SettingsScaffold(
        title = stringResource(R.string.sc_telemetry_title),
        onBackClick = onBackClick
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .padding(top = innerPadding.calculateTopPadding())
                .fillMaxSize(),
            contentPadding = PaddingValues(
                bottom = innerPadding.calculateBottomPadding() + 180.dp,
                top = 16.dp,
                start = 16.dp,
                end = 16.dp
            )
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    Text(
                        text = stringResource(R.string.sc_telemetry_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }

            item {
                Column(modifier = Modifier.padding(top = 16.dp)) {
                    SettingsItem(
                        shape = getSettingsShape(1, 0),
                        title = stringResource(R.string.sc_telemetry_private_title),
                        subtitle = stringResource(R.string.sc_telemetry_private_sub),
                        icon = Icons.Rounded.VisibilityOff,
                        hasSwitch = true,
                        switchState = privateSession,
                        onSwitchChange = { SoundCloudTelemetryTracker.setPrivateSession(it) }
                    )
                }
            }

            item {
                SettingsGroupTitle(stringResource(R.string.sc_telemetry_group_what))
                // A guest has no account: plays go out anonymously, and the account-only rows
                // (linking, Recently played) do not apply, so they are not shown.
                SwitchGroup(
                    enabled = !privateSession,
                    rows = buildList {
                        val playsSub = if (isGuest) R.string.sc_telemetry_guest_sub else R.string.sc_telemetry_plays_sub
                        add(TelemetrySwitch(R.string.sc_telemetry_plays_title, playsSub, Icons.Rounded.PlayCircle, plays, "pref_sc_sync") {
                            plays = it; prefs.setSoundCloudHistorySyncEnabled(it)
                        })
                        if (plays && !isGuest) {
                            add(TelemetrySwitch(R.string.sc_telemetry_link_title, R.string.sc_telemetry_link_sub, Icons.Rounded.AccountCircle, link) {
                                link = it; prefs.setScTelemetryLinkAccountEnabled(it)
                            })
                            add(TelemetrySwitch(R.string.sc_telemetry_contexts_title, R.string.sc_telemetry_contexts_sub, Icons.Rounded.History, contexts) {
                                contexts = it; prefs.setScTelemetryContextsEnabled(it)
                            })
                        }
                        if (plays) {
                            add(TelemetrySwitch(R.string.sc_telemetry_source_title, R.string.sc_telemetry_source_sub, Icons.Rounded.Route, source) {
                                source = it; prefs.setScTelemetrySourceEnabled(it)
                            })
                            add(TelemetrySwitch(R.string.sc_telemetry_device_title, R.string.sc_telemetry_device_sub, Icons.Rounded.PhoneAndroid, device) {
                                device = it; prefs.setScTelemetryDeviceEnabled(it)
                            })
                        }
                    }
                )
            }

            if (plays) item {
                SettingsGroupTitle(stringResource(R.string.sc_telemetry_group_which))
                SwitchGroup(
                    enabled = !privateSession,
                    rows = listOf(
                        TelemetrySwitch(R.string.sc_telemetry_downloads_title, R.string.sc_telemetry_downloads_sub, Icons.Rounded.DownloadDone, downloads) {
                            downloads = it; prefs.setScTelemetryDownloadsEnabled(it)
                        },
                        TelemetrySwitch(R.string.sc_telemetry_alt_title, R.string.sc_telemetry_alt_sub, Icons.Rounded.SwapHoriz, alt) {
                            alt = it; prefs.setScTelemetryAltSourcesEnabled(it)
                        },
                        TelemetrySwitch(R.string.sc_telemetry_previews_title, R.string.sc_telemetry_previews_sub, Icons.Rounded.Movie, previews) {
                            previews = it; prefs.setScTelemetryPreviewsEnabled(it)
                        },
                    )
                )
            }

            item {
                SettingsGroupTitle(stringResource(R.string.sc_telemetry_group_delivery))
                val count = if (pending > 0) 4 else 2
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SettingsItem(
                        shape = getSettingsShape(count, 0),
                        title = stringResource(R.string.sc_telemetry_wifi_title),
                        subtitle = stringResource(R.string.sc_telemetry_wifi_sub),
                        icon = Icons.Rounded.Wifi,
                        hasSwitch = true,
                        switchState = wifiOnly,
                        onSwitchChange = {
                            wifiOnly = it
                            prefs.setScTelemetryWifiOnly(it)
                            if (!it) SoundCloudTelemetryTracker.flushNow()
                        }
                    )
                    SettingsItem(
                        shape = getSettingsShape(count, 1),
                        title = stringResource(R.string.sc_telemetry_sent, sent.toInt()),
                        subtitle = lastError?.let { stringResource(R.string.sc_telemetry_last_error, it) },
                        icon = Icons.Rounded.CloudUpload
                    )
                    if (pending > 0) {
                        SettingsItem(
                            shape = getSettingsShape(count, 2),
                            title = stringResource(R.string.sc_telemetry_pending, pending),
                            subtitle = stringResource(R.string.sc_telemetry_pending_sub),
                            trailingText = stringResource(R.string.sc_telemetry_flush),
                            icon = Icons.Rounded.CloudUpload,
                            onClick = { SoundCloudTelemetryTracker.flushNow() }
                        )
                        SettingsItem(
                            shape = getSettingsShape(count, 3),
                            title = stringResource(R.string.sc_telemetry_clear),
                            icon = Icons.Rounded.Delete,
                            onClick = { SoundCloudTelemetryTracker.clearPending() }
                        )
                    }
                }
            }

            item { SettingsGroupTitle(stringResource(R.string.sc_telemetry_group_log)) }
            if (log.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.sc_telemetry_log_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            } else {
                items(if (logExpanded) log else log.take(LOG_PREVIEW), key = { "${it.timestamp}-${it.action}-${it.positionMs}" }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = timeFormat.format(Date(entry.timestamp)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = buildString {
                                    append(entry.action)
                                    entry.detail?.let { append(" · ").append(it) }
                                    append(" · ").append(formatPosition(entry.positionMs))
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = listOf(entry.trackTitle, entry.artist).filter { it.isNotBlank() }.joinToString(" — "),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (log.size > LOG_PREVIEW) item(key = "log-toggle") {
                    androidx.compose.material3.TextButton(onClick = { logExpanded = !logExpanded }) {
                        Text(
                            if (logExpanded) stringResource(R.string.detail_show_less)
                            else "${stringResource(R.string.listening_stats_show_all)} (${log.size})"
                        )
                    }
                }
            }
        }
    }
}

/** The log keeps the last 100 reports in memory; the page shows the newest few unless expanded. */
private const val LOG_PREVIEW = 8

private fun formatPosition(ms: Long): String {
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}

private class TelemetrySwitch(
    @StringRes val title: Int,
    @StringRes val subtitle: Int,
    val icon: ImageVector,
    val checked: Boolean,
    val highlightKey: String? = null,
    val onChange: (Boolean) -> Unit,
)

@Composable
private fun SwitchGroup(rows: List<TelemetrySwitch>, enabled: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { i, row ->
            SettingsItem(
                shape = getSettingsShape(rows.size, i),
                title = stringResource(row.title),
                subtitle = stringResource(row.subtitle),
                icon = row.icon,
                hasSwitch = true,
                switchState = row.checked,
                onSwitchChange = row.onChange,
                highlightKey = row.highlightKey,
                enabled = enabled
            )
        }
    }
}
