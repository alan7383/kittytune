package com.alananasss.kittytune.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.PlaylistParts
import com.alananasss.kittytune.data.PlaylistPartsStore
import com.alananasss.kittytune.data.local.LocalPlaylist
import com.alananasss.kittytune.ui.common.getSettingsShape
import kotlinx.coroutines.launch

/**
 * The parts of a playlist, and the account's other playlists that could become one (issue #128).
 *
 * For someone who already split a long playlist by hand, like "Chill" and "Chill #1": linking puts a part line
 * in the chosen playlist's description, so KittyTune here and on the desktop reads both as one playlist.
 * Playlists whose title looks like a part of this one come first. Nothing is linked without a tap, and a
 * linked part can be unlinked again.
 */
@Composable
internal fun LinkedPlaylistsDialog(
    headId: Long,
    headTitle: String,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val chains by PlaylistPartsStore.chains.collectAsState()
    val owned by DownloadManager.getUserPlaylistsFlow().collectAsState(initial = emptyList())
    val allOwned by remember { DownloadManager.getOwnedPlaylistsWithPartsFlow() }.collectAsState(initial = emptyList())
    var busyId by remember { mutableStateOf<Long?>(null) }
    var failed by remember { mutableStateOf(false) }

    val partIds = chains[headId].orEmpty()
    // A part made a moment ago may not be in this device's library yet: it is named after its place.
    val linked = partIds.mapIndexed { i, id ->
        allOwned.firstOrNull { it.id == id } ?: LocalPlaylist(
            id = id,
            title = PlaylistParts.partTitle(headTitle, i + 2),
            artist = "",
            artworkUrl = "",
            trackCount = 0,
            isUserCreated = true,
        )
    }
    val heads = chains.keys
    val candidates = owned
        .filter { it.id > 0 && it.id != headId && it.isUserCreated && it.id !in heads }
        .sortedWith(compareBy<LocalPlaylist>({ PlaylistParts.numberedAfter(headTitle, it.title) ?: Int.MAX_VALUE }, { it.title.lowercase() }))

    fun run(id: Long, action: suspend () -> Boolean) {
        busyId = id
        failed = false
        scope.launch {
            val ok = action()
            busyId = null
            if (ok) onChanged() else failed = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Link, contentDescription = null) },
        title = { Text(stringResource(R.string.linked_playlists_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    stringResource(R.string.linked_playlists_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (failed) {
                    Text(
                        stringResource(R.string.linked_playlists_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (linked.isNotEmpty()) {
                    SectionLabel(stringResource(R.string.linked_playlists_parts))
                    PlaylistRows(linked, busyId, actionIcon = { Icon(Icons.Rounded.LinkOff, null, Modifier.size(18.dp)) },
                        actionLabel = stringResource(R.string.linked_playlists_unlink)) { p ->
                        run(p.id) { DownloadManager.unlinkPlaylistPart(headId, p.id) }
                    }
                }
                SectionLabel(stringResource(R.string.linked_playlists_add))
                if (candidates.isEmpty()) {
                    Text(
                        stringResource(R.string.linked_playlists_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    PlaylistRows(candidates, busyId, actionIcon = { Icon(Icons.Rounded.Link, null, Modifier.size(18.dp)) },
                        actionLabel = stringResource(R.string.linked_playlists_link)) { p ->
                        run(p.id) { DownloadManager.linkPlaylistPart(headId, p.id) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_close)) } },
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

@Composable
private fun PlaylistRows(
    playlists: List<LocalPlaylist>,
    busyId: Long?,
    actionIcon: @Composable () -> Unit,
    actionLabel: String,
    onAction: (LocalPlaylist) -> Unit,
) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        playlists.forEachIndexed { i, p ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(getSettingsShape(playlists.size, i))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(p.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        androidx.compose.ui.res.pluralStringResource(R.plurals.linked_playlists_track_count, p.trackCount, p.trackCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box(contentAlignment = Alignment.Center) {
                    if (busyId == p.id) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        FilledTonalButton(onClick = { onAction(p) }, enabled = busyId == null) {
                            actionIcon()
                            Text(actionLabel, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
        }
    }
}
