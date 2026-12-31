package com.alananasss.kittytune.ui.profile

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.AutoDownloadLibrary
import com.alananasss.kittytune.data.AutoDownloadReport
import com.alananasss.kittytune.data.AutoDownloadStatus
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.DownloadStorageLimit
import com.alananasss.kittytune.data.DownloadWifiOnly
import com.alananasss.kittytune.ui.common.SettingsGroup
import com.alananasss.kittytune.ui.common.SettingsItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the automatic downloads are doing, in a line; null when there is nothing to say. */
internal fun autoDownloadState(report: AutoDownloadReport): String? = when (report.status) {
    AutoDownloadStatus.OFF -> null
    AutoDownloadStatus.CHECKING, AutoDownloadStatus.CHANGED -> str("auto_download_state_checking")
    AutoDownloadStatus.UP_TO_DATE -> str("auto_download_state_done")
    AutoDownloadStatus.DOWNLOADING -> str("auto_download_state_running", report.left)
    AutoDownloadStatus.WAITING_FOR_WIFI -> str("auto_download_state_wifi", report.left)
    AutoDownloadStatus.OFFLINE -> str("auto_download_state_offline", report.left)
    AutoDownloadStatus.STORAGE_FULL -> str("auto_download_state_full", report.left)
    AutoDownloadStatus.STOPPED -> str("auto_download_state_stopped")
    AutoDownloadStatus.RETRYING -> str("auto_download_state_retrying")
}

/** Storage → Downloads: what is downloaded without asking, and how much room all downloads may take. */
@Composable
fun AutoDownloadSettings(formatSize: (Long) -> String) {
    val report by AutoDownloadLibrary.report.collectAsState()
    val likesOn by AutoDownloadLibrary.likesOn.collectAsState(initial = AutoDownloadLibrary.isLikesOn())
    val playlists by AutoDownloadLibrary.playlists.collectAsState(initial = emptyMap())
    var limit by remember { mutableIntStateOf(DownloadStorageLimit.gigabytes) }
    var used by remember { mutableLongStateOf(0L) }
    var choosingLimit by remember { mutableStateOf(false) }
    var showPlaylists by remember { mutableStateOf(false) }
    var wifiOnly by remember { mutableStateOf(DownloadWifiOnly.isOn) }
    val saved by DownloadManager.downloadedIds.collectAsState()
    LaunchedEffect(saved) { used = withContext(Dispatchers.IO) { DownloadStorageLimit.usedBytes() } }

    fun limitName(gigabytes: Int) = if (gigabytes == 0) str("download_limit_none") else formatSize(gigabytes * 1_000_000_000L).withoutDecimals()

    if (choosingLimit) {
        ChoiceDialog(
            title = str("download_limit"),
            options = DownloadStorageLimit.CHOICES.map { it to limitName(it) },
            selected = limit,
            onSelect = {
                limit = it
                DownloadStorageLimit.gigabytes = it
            },
            onDismiss = { choosingLimit = false },
        )
    }
    if (showPlaylists) KeptPlaylistsDialog(playlists) { showPlaylists = false }

    val state = autoDownloadState(report)
    SettingsGroup(
        title = str("auto_download_title"),
        items = buildList {
            add { shape ->
                SettingsItem(
                    shape = shape,
                    title = str("auto_download_likes"),
                    highlightKey = "auto_download_likes",
                    subtitle = state?.takeIf { likesOn } ?: str("auto_download_likes_sub"),
                    icon = Icons.Rounded.Favorite,
                    hasSwitch = true,
                    switchState = likesOn,
                    onSwitchChange = { AutoDownloadLibrary.setLikes(it) },
                )
            }
            if (playlists.isNotEmpty()) add { shape ->
                SettingsItem(
                    shape = shape,
                    title = str("auto_download_playlists"),
                    subtitle = state?.takeIf { !likesOn },
                    trailingText = playlists.size.toString(),
                    icon = Icons.AutoMirrored.Rounded.PlaylistAddCheck,
                    onClick = { showPlaylists = true },
                )
            }
            if (likesOn || playlists.isNotEmpty()) add { shape ->
                SettingsItem(
                    shape = shape,
                    title = str("auto_download_wifi"),
                    highlightKey = "auto_download_wifi",
                    subtitle = str("auto_download_wifi_sub"),
                    icon = Icons.Rounded.Wifi,
                    hasSwitch = true,
                    switchState = wifiOnly,
                    onSwitchChange = {
                        wifiOnly = it
                        DownloadWifiOnly.isOn = it
                    },
                )
            }
            add { shape ->
                SettingsItem(
                    shape = shape,
                    title = str("download_limit"),
                    highlightKey = "download_limit",
                    subtitle = if (limit == 0) str("download_limit_none") else str("download_limit_used", formatSize(used), limitName(limit)),
                    icon = Icons.Rounded.DataUsage,
                    onClick = { choosingLimit = true },
                )
            }
        },
    )
}

/** The way out for a playlist whose page is no longer at hand. */
@Composable
private fun KeptPlaylistsDialog(playlists: Map<Long, String>, onDismiss: () -> Unit) {
    // Still listed once switched off, so that a slip can be taken back.
    val listed = remember { playlists }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str("auto_download_playlists")) },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                listed.forEach { (id, title) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        com.alananasss.kittytune.ui.common.SettingsSwitch(checked = id in playlists, onCheckedChange = { on ->
                            if (on) AutoDownloadLibrary.keepPlaylist(com.alananasss.kittytune.domain.Playlist(id, title, null, null, null, null, null))
                            else AutoDownloadLibrary.setPlaylist(id, on = false)
                        })
                    }
                }
            }
        },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(str("btn_close")) } },
    )
}

/** A single choice: pick one of [options] and it closes. */
@Composable
private fun <T> ChoiceDialog(title: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                options.forEach { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .selectable(selected = value == selected, role = Role.RadioButton) {
                                onSelect(value)
                                onDismiss()
                            }
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = value == selected, onClick = null)
                        Text(label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(str("btn_cancel")) } },
    )
}

/** "2.00 GB" as "2 GB": the limits offered are whole numbers. */
internal fun String.withoutDecimals() = replace(Regex("(?<=\\d)[.,]0+(?=\\D|$)"), "")
