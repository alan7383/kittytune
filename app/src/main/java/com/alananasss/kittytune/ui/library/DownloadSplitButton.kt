package com.alananasss.kittytune.ui.library

import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.data.DownloadBatch
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.domain.Track

/**
 * Download, with the cover viewer's split button. The button does the usual thing at once: fetch the songs, as many as
 * was last set here, then pause and resume them. The arrow holds the rest: how many, exactly which, stop, remove.
 *
 * [shown] is the list as the page sorts or filters it, [start] downloads the songs picked from it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DownloadSplitButton(
    title: String,
    shown: List<Track>,
    savedIds: Set<Long>,
    batch: DownloadBatch?,
    isFullyDownloaded: Boolean,
    canRemove: Boolean,
    start: (List<Track>) -> Unit,
    onRemove: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    /** Whether the list is kept downloaded by itself; null for one that cannot be. */
    auto: Boolean? = null,
    onAutoChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }
    var count by remember { mutableIntStateOf(prefs.getDownloadCount()) }
    var showMenu by remember { mutableStateOf(false) }
    // The page hands over a list that changes in place, hence the size.
    val missing = remember(shown, shown.size, savedIds) { nextDownloads(shown, savedIds, 0).size }
    val colors = ButtonDefaults.filledTonalButtonColors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )
    val icon: ImageVector
    val label: String
    when {
        batch?.paused == true -> { icon = Icons.Rounded.PlayArrow; label = stringResource(R.string.btn_resume) }
        batch != null -> { icon = Icons.Rounded.Pause; label = "${batch.done} / ${batch.total}" }
        isFullyDownloaded -> { icon = Icons.Rounded.DownloadDone; label = stringResource(R.string.btn_downloaded) }
        count in 1 until missing -> { icon = Icons.Rounded.Download; label = stringResource(R.string.download_pick_action, count) }
        else -> { icon = Icons.Rounded.Download; label = stringResource(R.string.btn_download) }
    }

    Box(modifier) {
        SplitButtonLayout(
            leadingButton = {
                SplitButtonDefaults.LeadingButton(
                    onClick = hapticAction(HapticKind.UI) {
                        when {
                            batch?.paused == true -> DownloadManager.resumeBatch(batch.id)
                            batch != null -> DownloadManager.pauseBatch(batch.id)
                            isFullyDownloaded -> showMenu = true
                            else -> nextDownloads(shown, savedIds, count).takeIf { it.isNotEmpty() }?.let(start)
                        }
                     },
                    colors = colors,
                ) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(label, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            },
            trailingButton = {
                SplitButtonDefaults.TrailingButton(
                    checked = showMenu,
                    onCheckedChange = { showMenu = it },
                    colors = colors,
                ) {
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = stringResource(R.string.download_menu_options), modifier = Modifier.size(20.dp))
                }
            },
        )
        DropdownMenuPopup(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            val choose = if (batch != null || isFullyDownloaded) null
            else DownloadOption(stringResource(R.string.download_menu_choose), Icons.Rounded.Checklist) { DownloadPrompt.ask(title, shown.toList(), start) }
            val rest = listOfNotNull(
                auto?.let { on -> DownloadOption(stringResource(R.string.auto_download_playlist), Icons.Rounded.Autorenew, checked = on) { onAutoChange(!on) } },
                DownloadOption(stringResource(R.string.download_menu_settings), Icons.Rounded.Settings, onClick = onOpenSettings),
                if (batch == null) null
                else DownloadOption(stringResource(R.string.playlist_menu_cancel_download), Icons.Rounded.Close, danger = true) { DownloadManager.cancelBatch(batch.id) },
                if (batch != null || !canRemove) null
                else DownloadOption(stringResource(R.string.playlist_menu_remove_download), Icons.Rounded.DeleteOutline, danger = true, onClick = onRemove),
            )
            val close = { showMenu = false }
            if (choose != null) {
                OptionGroup(index = 0, groups = 3, options = listOf(choose), onClose = close)
                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                CountGroup(count) { choice ->
                    showMenu = false
                    count = choice
                    prefs.setDownloadCount(choice)
                }
                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            }
            OptionGroup(index = if (choose != null) 2 else 0, groups = if (choose != null) 3 else 1, options = rest, onClose = close)
        }
    }
}

private class DownloadOption(val text: String, val icon: ImageVector, val danger: Boolean = false, val checked: Boolean? = null, val onClick: () -> Unit)

/** The options that belong together share a rounded group, like in the comments' menu. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OptionGroup(index: Int, groups: Int, options: List<DownloadOption>, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    DropdownMenuGroup(shapes = MenuDefaults.groupShape(index, groups), containerColor = colors.surfaceContainerHigh) {
        val tick: @Composable () -> Unit = { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(20.dp)) }
        options.forEachIndexed { row, option ->
            DropdownMenuItem(
                onClick = hapticAction(HapticKind.UI) { onClose(); option.onClick() },
                text = { Text(option.text, style = MaterialTheme.typography.labelLarge) },
                shape = MenuDefaults.itemShape(row, options.size).shape,
                leadingIcon = { Icon(option.icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
                modifier = if (option.checked == null) Modifier else Modifier.semantics { toggleableState = ToggleableState(option.checked) },
                trailingContent = tick.takeIf { option.checked == true },
                colors = MenuDefaults.itemColors(
                    textColor = if (option.danger) colors.error else colors.onSurface,
                    leadingIconColor = if (option.danger) colors.error else colors.primary,
                ),
            )
        }
    }
}

/** How many songs one click fetches; the one in use is lit. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CountGroup(count: Int, onPick: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val choices = listOf(0) + DOWNLOAD_COUNTS
    DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, 3), containerColor = colors.surfaceContainerHigh) {
        MenuDefaults.DropdownMenuGroupLabel { Text(stringResource(R.string.download_menu_count)) }
        choices.forEachIndexed { row, choice ->
            SelectableDropdownMenuItem(
                selected = choice == count,
                onClick = hapticAction(HapticKind.UI) { onPick(choice) },
                text = {
                    Text(
                        if (choice == 0) stringResource(R.string.download_menu_all) else stringResource(R.string.download_pick_first, choice),
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
                shapes = MenuDefaults.itemShape(row, choices.size),
                selectedLeadingIcon = { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(20.dp)) },
            )
        }
    }
}
