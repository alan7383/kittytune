@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.ui.profile.agoLabel
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.data.upload.SavedTrack
import com.alananasss.kittytune.ui.common.Tip
import com.alananasss.kittytune.ui.profile.GROUP_GAP
import com.alananasss.kittytune.ui.profile.artistGroupShape
import com.alananasss.kittytune.ui.upload.UploadPanel

/** The details of the tracks deleted from here, to upload one again without writing everything a second time. */
@Composable
internal fun DeletedTracksPanel(tracks: List<SavedTrack>, artworkOf: (Long) -> String?, onReuse: (SavedTrack) -> Unit, onForget: (SavedTrack) -> Unit, onClose: () -> Unit) {
    UploadPanel(str("studio_deleted_title"), onClose) {
        Text(str("studio_deleted_hint"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        LazyColumn(Modifier.heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
            itemsIndexed(tracks, key = { _, saved -> saved.id }) { index, saved ->
                StudioBlock(artistGroupShape(index, tracks.size, outer = 24.dp), padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StudioCover(artworkOf(saved.id), 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(saved.track.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(saved.track.artist.ifBlank { null }, agoLabel(saved.savedAtMs)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Tip(str("studio_deleted_reuse")) { IconButton(onClick = hapticAction(HapticKind.UI) { onReuse(saved) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.CloudUpload, str("studio_deleted_reuse")) } }
                        Tip(str("studio_deleted_forget")) { IconButton(onClick = hapticAction(HapticKind.UI) { onForget(saved) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Delete, str("studio_deleted_forget")) } }
                    }
                }
            }
        }
    }
}
