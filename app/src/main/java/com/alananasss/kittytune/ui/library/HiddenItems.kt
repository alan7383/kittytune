package com.alananasss.kittytune.ui.library

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.LibraryHidden

/** The keys hidden from the library, read once and kept up to date. */
@Composable
internal fun rememberHiddenLibraryKeys(): Set<String> {
    LaunchedEffect(Unit) { LibraryHidden.ensureLoaded() }
    val entries by LibraryHidden.entries.collectAsState()
    return remember(entries) { entries.orEmpty().mapTo(HashSet()) { it.key } }
}

/**
 * The way back to what was hidden from the library: an icon with how many things are hidden, among the library's
 * own controls, there only while something is. It opens [HiddenItemsSheet].
 */
@Composable
internal fun HiddenItemsButton() {
    LaunchedEffect(Unit) { LibraryHidden.ensureLoaded() }
    val entries by LibraryHidden.entries.collectAsState()
    val count = entries.orEmpty().size
    if (count == 0) return
    var open by remember { mutableStateOf(false) }
    if (open) HiddenItemsSheet(onDismiss = { open = false })
    IconButton(onClick = { open = true }, shapes = IconButtonDefaults.shapes()) {
        BadgedBox(badge = { Badge { Text(count.coerceAtMost(99).toString()) } }) {
            Icon(
                Icons.Rounded.VisibilityOff,
                contentDescription = stringResource(R.string.lib_hidden_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Everything hidden from the library, to bring back one at a time or all at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HiddenItemsSheet(onDismiss: () -> Unit) {
    val entries by LibraryHidden.entries.collectAsState()
    val list = entries.orEmpty()
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.lib_hidden_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.lib_hidden_desc), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            if (list.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.lib_hidden_empty), color = scheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(Modifier.heightIn(max = 460.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(list, key = { it.key }) { entry ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(scheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                                val coverModel: Any? = remember(entry.artworkUrl) {
                                    val url = entry.artworkUrl
                                    when {
                                        url.isNullOrBlank() -> null
                                        url.startsWith("/") -> java.io.File(url).takeIf { it.isFile }
                                        else -> url
                                    }
                                }
                                if (coverModel != null) {
                                    AsyncImage(model = coverModel, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp))
                                } else {
                                    Icon(
                                        when (entry.kind) {
                                            LibraryHidden.Kind.FOLDER -> Icons.Rounded.Folder
                                            LibraryHidden.Kind.UPLOAD -> Icons.Rounded.CloudUpload
                                            else -> Icons.Rounded.MusicNote
                                        },
                                        contentDescription = null,
                                        tint = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(entry.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                entry.subtitle?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(onClick = { LibraryHidden.show(entry.key) }, shapes = ButtonDefaults.shapes()) {
                                Text(stringResource(R.string.lib_hidden_show))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { LibraryHidden.showAll(); onDismiss() }, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.lib_hidden_show_all))
                }
            }
        }
    }
}

/** Hides [entry] from the library and says so. */
internal fun hideFromLibrary(context: android.content.Context, entry: LibraryHidden.Entry) {
    LibraryHidden.hide(entry)
    Toast.makeText(context, context.getString(R.string.lib_hidden_toast), Toast.LENGTH_SHORT).show()
}
