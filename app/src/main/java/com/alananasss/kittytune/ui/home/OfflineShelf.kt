package com.alananasss.kittytune.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.data.OfflineBackup
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.player.PlayerViewModel

/** The songs heard lately that still play with the network down. Null until they are known. */
@Composable
internal fun rememberOfflineBackup(offline: Boolean): List<Track>? {
    val context = LocalContext.current
    val tracks by produceState<List<Track>?>(null, offline) { value = if (offline) OfflineBackup.tracks(context) else null }
    return tracks
}

@Composable
internal fun OfflineShelf(tracks: List<Track>, playerViewModel: PlayerViewModel) {
    val section = HomeSection(
        title = stringResource(R.string.offline_backup_title), content = tracks, type = SectionType.TRACKS_ROW, id = "offline_backup",
    )
    Column {
        ShelfHeader(
            title = section.title,
            subtitle = stringResource(R.string.offline_backup_sub),
            icon = Icons.Rounded.CloudOff,
            accent = shelfAccent(0),
            trailing = {
                FilledIconButton(onClick = hapticAction(HapticKind.MEDIUM) { playFromShelf(section, tracks.first(), playerViewModel) }) {
                    Icon(Icons.Rounded.PlayArrow, stringResource(R.string.action_play))
                }
            },
        )
        ShelfRow(gap = 14.dp) {
            itemsIndexed(tracks, key = { i, it -> "$i:${it.id}" }) { _, track -> ShelfCard(track, null, section, playerViewModel) }
        }
    }
}
