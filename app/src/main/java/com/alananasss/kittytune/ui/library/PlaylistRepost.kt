package com.alananasss.kittytune.ui.library

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.RepostRepository
import com.alananasss.kittytune.ui.player.RepostDialog

/** Reposting a playlist, or taking the repost back. One host at the top of the window, for every menu that offers it. */
object PlaylistRepost {
    internal var pending by mutableStateOf<Pair<Long, Boolean>?>(null)

    fun ask(playlistId: Long, reposted: Boolean) {
        pending = playlistId to reposted
    }
}

/** Whether the listener has reposted [playlistId]. */
@Composable
internal fun isPlaylistReposted(playlistId: Long): Boolean {
    LaunchedEffect(Unit) { RepostRepository.loadPlaylistReposts() }
    val ids by RepostRepository.repostedPlaylistIds.collectAsState()
    return playlistId in ids
}

@Composable
fun PlaylistRepostHost() {
    val (id, reposted) = PlaylistRepost.pending ?: return
    val close = { PlaylistRepost.pending = null }
    if (!reposted) RepostDialog(onDismiss = close, onConfirm = { caption -> close(); RepostRepository.repostPlaylist(id, caption) })
    else AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.dialog_repost_delete_title)) },
        text = { Text(stringResource(R.string.playlist_repost_delete_msg)) },
        confirmButton = {
            TextButton(
                onClick = { close(); RepostRepository.removePlaylistRepost(id) },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.btn_delete)) }
        },
        dismissButton = { TextButton(onClick = close, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.btn_cancel)) } },
    )
}
