package com.alananasss.kittytune.ui.musicimport

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.HeartBroken
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.musicimport.ImportedLikesOutcome
import com.alananasss.kittytune.data.musicimport.ImportedLikesSource
import com.alananasss.kittytune.data.musicimport.MusicApi
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.ui.player.ConfirmCommentAction
import com.alananasss.kittytune.ui.studio.StudioBlock
import com.alananasss.kittytune.ui.studio.StudioGroup
import com.alananasss.kittytune.ui.upload.UploadPanel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A service the listener is signed in to, and the id SoundCloud knows that sign-in by. */
internal data class ConnectedService(val platform: MusicApi, val name: String, val userPlatformUuid: String)

/** What is left of each service's imported likes. A service missing from [counts] is still being asked for; null could not be. */
internal class ImportedLikesState(
    private val scope: CoroutineScope, val services: List<ConnectedService>, private val count: suspend (String) -> Int?,
    private val remove: suspend (String) -> ImportedLikesOutcome, private val move: suspend (String) -> ImportedLikesOutcome,
    private val done: (ImportedLikesOutcome) -> Unit,
) {
    val counts = mutableStateMapOf<MusicApi, Int?>()
    var working by mutableStateOf<MusicApi?>(null)
        private set

    fun load() = services.forEach { service -> scope.launch { counts[service.platform] = count(service.userPlatformUuid) } }

    fun take(service: ConnectedService, toPlaylist: Boolean) {
        if (working != null || (counts[service.platform] ?: 0) == 0) return
        working = service.platform
        scope.launch {
            try {
                val outcome = if (toPlaylist) move(service.userPlatformUuid) else remove(service.userPlatformUuid)
                counts[service.platform] = count(service.userPlatformUuid)
                done(outcome)
            } finally {
                working = null
            }
        }
    }
}

internal fun ImportedLikesOutcome.message(): String = str(
    when (this) {
        ImportedLikesOutcome.REMOVED -> "imported_likes_removed"
        ImportedLikesOutcome.MOVED -> "imported_likes_moved"
        ImportedLikesOutcome.NOTHING_TO_MOVE -> "imported_likes_nothing_to_move"
        ImportedLikesOutcome.PLAYLIST_FAILED -> "imported_likes_playlist_failed"
        ImportedLikesOutcome.FAILED -> "imported_likes_failed"
    }
)

@Composable
internal fun ImportedLikesPanel(services: List<ConnectedService>, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val state = remember(services) {
        val source = ImportedLikesSource(RetrofitClient.create(com.alananasss.kittytune.KittyTuneApp.instance))
        ImportedLikesState(scope, services, source::count, source::remove, source::moveToPlaylist) { outcome ->
            Toaster.show(outcome.message())
            if (outcome != ImportedLikesOutcome.FAILED && outcome != ImportedLikesOutcome.NOTHING_TO_MOVE) DownloadManager.notifyLibraryUpdated()
        }
    }
    LaunchedEffect(state) { state.load() }
    UploadPanel(str("imported_likes_title"), onClose) { ImportedLikesContent(state) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ImportedLikesContent(state: ImportedLikesState) {
    var asking by remember { mutableStateOf<Pair<ConnectedService, Boolean>?>(null) }
    asking?.let { (service, toPlaylist) ->
        val count = state.counts[service.platform] ?: 0
        ConfirmCommentAction(
            icon = if (toPlaylist) Icons.AutoMirrored.Rounded.PlaylistAdd else Icons.Rounded.HeartBroken,
            title = str(if (toPlaylist) "imported_likes_move_title" else "imported_likes_remove_title"),
            text = str(if (toPlaylist) "imported_likes_move_msg" else "imported_likes_remove_msg", count, service.name),
            action = str(if (toPlaylist) "imported_likes_move" else "imported_likes_remove"),
            onConfirm = { state.take(service, toPlaylist) },
            onClose = { asking = null },
            danger = !toPlaylist,
        )
    }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(str("imported_likes_sub"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        StudioGroup(state.services.map { service ->
            { shape ->
                StudioBlock(shape) {
                    val known = service.platform in state.counts
                    val count = state.counts[service.platform]
                    val busy = state.working == service.platform
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(service.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                when {
                                    !known -> str("imported_likes_checking")
                                    count == null -> str("imported_likes_unknown")
                                    count == 0 -> str("imported_likes_none")
                                    else -> str("imported_likes_count", count)
                                },
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!known || busy) LoadingIndicator(Modifier.size(36.dp))
                    }
                    if (count != null && count > 0) {
                        Spacer(Modifier.height(12.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(
                                onClick = { asking = service to false }, enabled = state.working == null, shapes = ButtonDefaults.shapes(),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
                            ) {
                                Icon(Icons.Rounded.HeartBroken, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                                Text(str("imported_likes_remove"))
                            }
                            FilledTonalButton(onClick = { asking = service to true }, enabled = state.working == null, shapes = ButtonDefaults.shapes()) {
                                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                                Text(str("imported_likes_move"))
                            }
                        }
                    }
                }
            }
        })
    }
}
