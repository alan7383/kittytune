package com.alananasss.kittytune.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.PlaylistCopy
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.common.KittyOutlinedTextField
import com.alananasss.kittytune.ui.common.SettingsSwitch
import kotlinx.coroutines.launch

/**
 * Asked for from a playlist's menu and shown by [CopyPlaylistHost]. It is not part of the playlist's page on purpose:
 * that function is so long that a few more variables in it made code Android refuses to load (VerifyError).
 */
object CopyPlaylistPrompt {
    internal class Request(val source: String?, val title: String, val songs: List<Track>)

    internal var pending by mutableStateOf<Request?>(null)

    /** What "Copy playlist" does on the page at [route], or null where there is nothing to copy. */
    internal fun action(
        route: String, id: Long, mine: Boolean, album: Boolean, urn: String?, local: Boolean,
        title: String, songs: List<Track>, close: () -> Unit,
    ): (() -> Unit)? {
        if (!PlaylistCopy.isPlaylist(route)) return null
        val source = if (local) null else PlaylistCopy.sourceUrn(route, id, mine, album, urn)
        if (source == null && songs.isEmpty()) return null
        return {
            close()
            pending = Request(source, title, songs.toList())
        }
    }
}

/** Put once near the top of the window. */
@Composable
fun CopyPlaylistHost() {
    val request = CopyPlaylistPrompt.pending ?: return
    val app = KittyTuneApp.instance
    CopyPlaylistDialog(
        title = request.title,
        onSoundCloud = remember(request) { !TokenManager(app).isGuestMode() },
        onDismiss = { CopyPlaylistPrompt.pending = null },
        onCopied = { id ->
            CopyPlaylistPrompt.pending = null
            app.playerViewModel.navigateToPlaylistId = if (id < 0) "local_playlist:$id" else id.toString()
        },
        copy = { name, isPublic -> PlaylistCopy.copy(RetrofitClient.create(app), request.source, name, isPublic, request.songs) },
    )
}

/** Names the copy and says who may see it; private unless asked, as in the official app. Stays open on an error. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CopyPlaylistDialog(
    title: String,
    /** False in guest mode, where the copy stays on this device. */
    onSoundCloud: Boolean,
    onDismiss: () -> Unit,
    onCopied: (Long) -> Unit,
    copy: suspend (name: String, isPublic: Boolean) -> PlaylistCopy.Outcome,
) {
    val scope = rememberCoroutineScope()
    val initial = if (title.isBlank()) "" else stringResource(R.string.playlist_copy_name, title)
    var name by remember { mutableStateOf(initial) }
    var isPublic by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!copying) onDismiss() },
        icon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
        title = { Text(stringResource(R.string.playlist_copy)) },
        text = {
            Column {
                KittyOutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text(stringResource(R.string.lib_create_playlist_hint)) },
                    isError = error != null,
                    singleLine = true,
                    enabled = !copying,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (onSoundCloud) {
                    Spacer(Modifier.height(16.dp))
                    Row(
                        Modifier.fillMaxWidth().toggleable(isPublic, enabled = !copying, role = Role.Switch) { isPublic = it },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.playlist_copy_public), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.playlist_copy_public_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        SettingsSwitch(checked = isPublic, onCheckedChange = null, enabled = !copying)
                    }
                }
                error?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    copying = true
                    error = null
                    scope.launch {
                        when (val outcome = copy(name, isPublic)) {
                            is PlaylistCopy.Outcome.Copied -> {
                                Toaster.show(str("playlist_copied", outcome.title))
                                onCopied(outcome.id)
                            }
                            PlaylistCopy.Outcome.Offline -> error = str("playlist_copy_offline")
                            PlaylistCopy.Outcome.Refused -> error = str("playlist_copy_failed")
                        }
                        copying = false
                    }
                },
                shapes = ButtonDefaults.shapes(),
                enabled = name.isNotBlank() && !copying,
            ) {
                if (copying) {
                    LoadingIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.playlist_copy_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes(), enabled = !copying) { Text(stringResource(R.string.btn_cancel)) }
        },
    )
}
