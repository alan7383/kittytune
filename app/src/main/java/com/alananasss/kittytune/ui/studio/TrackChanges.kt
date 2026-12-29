@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.alananasss.kittytune.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.data.studio.StudioAccess
import com.alananasss.kittytune.data.studio.StudioTrack
import com.alananasss.kittytune.ui.profile.artistGutter
import com.alananasss.kittytune.ui.common.Tip
import com.alananasss.kittytune.ui.upload.ConfirmDialog
import com.alananasss.kittytune.ui.upload.UploadViewModel

/*
 * Managing uploads: picking several, deleting them, and changing who can listen to them.
 */

/** Asks before the changes that cannot be taken back, or that show a track to everyone, and does the others at once. */
internal class TrackChanges(private val studio: ArtistStudio) {
    /** The tracks whose details are being changed together. */
    var editing by mutableStateOf<List<StudioTrack>?>(null)

    var asked by mutableStateOf<Pair<List<StudioTrack>, TrackChange>?>(null)
        private set

    fun ask(tracks: List<StudioTrack>, change: TrackChange) {
        val concerned = if (change is TrackChange.Access) tracks.filter { it.access != change.access } else tracks
        when {
            concerned.isEmpty() -> studio.stopSelecting()
            change == TrackChange.Delete || change == TrackChange.Access(StudioAccess.PUBLIC) -> asked = concerned to change
            else -> studio.change(concerned, change)
        }
    }

    fun answer(yes: Boolean) {
        val (tracks, change) = asked ?: return
        asked = null
        if (yes) studio.change(tracks, change)
    }
}

@Composable
internal fun rememberTrackChanges(studio: ArtistStudio): TrackChanges {
    val changes = remember(studio) { TrackChanges(studio) }
    changes.editing?.let { tracks ->
        BatchEditPanel(tracks.size, UploadViewModel.current().account, { changes.editing = null; changes.ask(tracks, TrackChange.Details(it)) }) { changes.editing = null }
    }
    changes.asked?.let { (tracks, change) ->
        val deleting = change == TrackChange.Delete
        ConfirmDialog(
            title = when {
                !deleting -> str("studio_publish_title")
                tracks.size == 1 -> str("edit_track_delete_dialog_title")
                else -> str("studio_delete_title", tracks.size)
            },
            body = named(tracks) + "\n\n" + (if (deleting) str("studio_delete_body") + "\n\n" + str("studio_delete_kept") else str("studio_publish_body")),
            action = if (deleting) str("btn_delete") else StudioAccess.PUBLIC.label(),
            busy = false, onConfirm = { changes.answer(true) }, onClose = { changes.answer(false) },
        )
    }
    return changes
}

/** The first titles and how many more there are, so that a mistake is seen before it is made. */
private fun named(tracks: List<StudioTrack>): String {
    val lines = tracks.take(NAMED).map { "• ${it.title}" }
    return (if (tracks.size > NAMED) lines + str("studio_and_more", tracks.size - NAMED) else lines).joinToString("\n")
}

private const val NAMED = 4

/** Who can listen, with a check on what it is now. */
@Composable
internal fun AccessItems(current: StudioAccess?, onChoose: (StudioAccess) -> Unit) {
    StudioAccess.entries.forEach { access ->
        DropdownMenuItem(
            text = { Text(access.label()) }, leadingIcon = { Icon(access.icon, null) },
            trailingIcon = if (access == current) { { Icon(Icons.Rounded.Check, null) } } else null,
            onClick = hapticAction(HapticKind.UI) { onChoose(access) },
        )
    }
}

/** Over the cover while tracks are being picked. */
@Composable
internal fun PickMark(picked: Boolean) {
    Box(
        Modifier.size(32.dp).clip(CircleShape)
            .background(if (picked) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f))
            .border(2.dp, if (picked) MaterialTheme.colorScheme.onPrimary else Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (picked) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp)) }
}

/** What can be done with the [picked] tracks, over the list. While it is being done, how far it is. */
@Composable
internal fun SelectionBar(picked: List<StudioTrack>, shown: Int, studio: ArtistStudio, changes: TrackChanges, onAll: () -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    val progress = studio.changing
    val on = MaterialTheme.colorScheme.onPrimaryContainer
    Column(
        Modifier.padding(horizontal = artistGutter(), vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BarButton(Icons.Rounded.Close, str("btn_close"), progress == null, on) { studio.stopSelecting() }
            Text(
                if (progress != null) str("studio_changing", progress.done, progress.total) else str("studio_selected_count", picked.size),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = on, maxLines = 1, modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
            )
            BarButton(Icons.Rounded.SelectAll, str("studio_select_all"), progress == null && picked.size < shown, on, onAll)
            BarButton(Icons.Rounded.Edit, str("studio_edit"), progress == null && picked.isNotEmpty(), on) { changes.editing = picked }
            Box {
                BarButton(Icons.Rounded.Visibility, str("upload_visibility_title"), progress == null && picked.isNotEmpty(), on) { choosing = true }
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }, shape = RoundedCornerShape(20.dp)) {
                    AccessItems(picked.map { it.access }.distinct().singleOrNull()) { choosing = false; changes.ask(picked, TrackChange.Access(it)) }
                }
            }
            BarButton(Icons.Rounded.Delete, str("btn_delete"), progress == null && picked.isNotEmpty(), on) { changes.ask(picked, TrackChange.Delete) }
        }
        if (progress != null) {
            LinearProgressIndicator(progress = { progress.done.toFloat() / progress.total }, modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, enabled: Boolean, color: Color, onClick: () -> Unit) {
    Tip(label) {
        IconButton(onClick = hapticAction(HapticKind.UI, onClick), enabled = enabled, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(44.dp), colors = IconButtonDefaults.iconButtonColors(contentColor = color, disabledContentColor = color.copy(alpha = 0.38f))) {
            Icon(icon, contentDescription = label)
        }
    }
}
