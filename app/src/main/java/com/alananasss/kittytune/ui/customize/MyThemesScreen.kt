package com.alananasss.kittytune.ui.customize

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.theme.KittyTheme
import com.alananasss.kittytune.data.theme.SavedTheme
import com.alananasss.kittytune.data.theme.ThemeStore
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MyThemesScreen(onBackClick: () -> Unit) {
    val activity = LocalContext.current
    val context = activity.applicationContext
    val saved by ThemeStore.themes.collectAsState()
    val previous by ThemeStore.undo.collectAsState()
    val current by currentTheme()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var name by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<SavedTheme?>(null) }
    var exporting by remember { mutableStateOf<SavedTheme?>(null) }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { ThemeStore.reload(context) } }

    fun tell(message: Int) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    fun save() {
        val chosen = name
        if (chosen.isBlank()) return
        name = ""
        focus.clearFocus()
        scope.launch { if (!withContext(Dispatchers.IO) { ThemeStore.save(context, chosen) }) tell(R.string.theme_save_failed) }
    }

    // Any file: no app knows this type, so a file manager would grey the themes out.
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { if (!withContext(Dispatchers.IO) { ThemeStore.import(context, uri) }) tell(R.string.theme_rejected) }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val item = exporting
        exporting = null
        if (uri != null && item != null) scope.launch {
            val done = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)!!.use { it.write(item.pack.encode()) } }.isSuccess
            }
            if (!done) tell(R.string.theme_save_failed)
        }
    }

    CustomizeScaffold(stringResource(R.string.my_themes_title), onBackClick) {
        val s = MaterialTheme.colorScheme
        SettingsCard(stringResource(R.string.my_themes_save_title)) {
            Text(stringResource(R.string.my_themes_save_sub), style = MaterialTheme.typography.bodyMedium, color = s.onSurfaceVariant)
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(s.surfaceContainerHighest).padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextField(
                    value = name,
                    onValueChange = { name = it.take(KittyTheme.MAX_NAME) },
                    placeholder = { Text(stringResource(R.string.my_themes_name_hint)) },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions { save() },
                    modifier = Modifier.weight(1f),
                )
                FilledIconButton(hapticAction(HapticKind.UI) { save() }, enabled = name.isNotBlank(), modifier = Modifier.size(52.dp), shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Save, stringResource(R.string.btn_save))
                }
            }
        }

        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(Icons.Rounded.FileUpload, stringResource(R.string.theme_import), colors = tonalButton()) { importer.launch(arrayOf("*/*")) }
                if (previous != null) {
                    PillButton(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.theme_undo), colors = tonalButton()) {
                        scope.launch(Dispatchers.IO) { ThemeStore.undo(context) }
                    }
                }
            }
            if (saved.isEmpty()) EmptyState(Icons.Rounded.Palette, MaterialShapes.Cookie9Sided.toShape(), stringResource(R.string.my_themes_empty))
            AdaptiveGrid(saved, minWidth = 150.dp, maxColumns = 4) { item ->
                val look = rememberThemeLook(item.theme, item.pack) { item.pack.wallpaper }
                ThemeCard(
                    name = item.theme.name,
                    isActive = item.theme.looksLike(current),
                    onClick = { scope.launch(Dispatchers.IO) { ThemeStore.apply(context, item.pack) } },
                    picture = { ThemePreview(look, Modifier.fillMaxWidth()) },
                ) {
                    var open by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = hapticAction(HapticKind.UI) { open = true }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.MoreVert, stringResource(R.string.theme_actions, item.theme.name))
                        }
                        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(20.dp)) {
                            @Composable
                            fun entry(icon: ImageVector, label: Int, color: Color = s.onSurface, action: () -> Unit) = DropdownMenuItem(
                                text = { Text(stringResource(label)) }, leadingIcon = { Icon(icon, null) },
                                onClick = hapticAction(HapticKind.UI) { open = false; action() },
                                colors = MenuDefaults.itemColors(textColor = color, leadingIconColor = color),
                            )
                            entry(Icons.Rounded.Share, R.string.btn_share) {
                                scope.launch {
                                    val sent = withContext(Dispatchers.IO) { runCatching { sharedFile(context, item) }.getOrNull() }
                                    if (sent == null) tell(R.string.theme_save_failed) else activity.shareTheme(sent)
                                }
                            }
                            entry(Icons.Rounded.FileDownload, R.string.theme_export) {
                                exporting = item
                                exporter.launch("${fileNameOf(item.theme.name)}.${KittyTheme.EXTENSION}")
                            }
                            entry(Icons.Rounded.Save, R.string.theme_update_saved) { scope.launch(Dispatchers.IO) { ThemeStore.update(context, item) } }
                            entry(Icons.Rounded.Delete, R.string.btn_delete, s.error) { deleting = item }
                        }
                    }
                }
            }
        }
    }

    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.theme_delete_title, item.theme.name)) },
            text = { Text(stringResource(R.string.theme_delete_text)) },
            confirmButton = {
                Button(
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError),
                    onClick = hapticAction(HapticKind.UI) { deleting = null; scope.launch(Dispatchers.IO) { ThemeStore.delete(context, item) } },
                ) { Text(stringResource(R.string.btn_delete)) }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { deleting = null }) { Text(stringResource(R.string.btn_cancel)) } },
        )
    }
}

/** A copy under the theme's own name, since the stored one is named after an id. */
private fun sharedFile(context: Context, item: SavedTheme): File {
    val folder = File(context.cacheDir, "shared_themes").apply { deleteRecursively(); mkdirs() }
    return File(folder, "${fileNameOf(item.theme.name)}.${KittyTheme.EXTENSION}").apply { writeBytes(item.pack.encode()) }
}

private fun Context.shareTheme(file: File) {
    val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
    val send = Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    startActivity(Intent.createChooser(send, null))
}

private fun fileNameOf(name: String): String = name.map { if (it.isLetterOrDigit() || it in " -_") it else '_' }.joinToString("").trim().ifBlank { "theme" }
