package com.alananasss.kittytune.ui.player.lyrics.editor

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.lyrics.CustomLyricsStore
import com.alananasss.kittytune.data.lyrics.LrcLibPublisher
import com.alananasss.kittytune.data.network.GeniusClient
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.player.lyrics.LyricSinger
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The lyrics editor on Android (desktop tester's list, 28, 29 and 87), for touch: the editor while it is open, and
 * while its preview plays a small bar to come back to it. Placed once, over the whole app.
 */
@Composable
fun LyricsEditorHost(viewModel: PlayerViewModel) {
    val editor = viewModel.lyricsEditor ?: return
    if (viewModel.lyricsEditorPreview) LyricsPreviewBar(viewModel) else LyricsEditorDialog(viewModel, editor)
}

@Composable
private fun LyricsPreviewBar(viewModel: PlayerViewModel) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
        Surface(shape = CircleShape, color = scheme.inverseSurface, shadowElevation = 12.dp) {
            Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Visibility, null, tint = scheme.inverseOnSurface, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Button(onClick = { viewModel.endLyricsPreview() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.lyrics_editor_back)) }
                Spacer(Modifier.width(6.dp))
                FilledTonalButton(onClick = { viewModel.saveLyricsEditor() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.lyrics_editor_save)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LyricsEditorDialog(viewModel: PlayerViewModel, editor: LyricsEditorState) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    var publishing by remember { mutableStateOf(false) }
    var askPublish by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val track = viewModel.uiCurrentTrack

    Dialog(
        onDismissRequest = { viewModel.closeLyricsEditor() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(color = scheme.surface, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
                // Title, and what to do with the result.
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    IconButton(onClick = { viewModel.closeLyricsEditor() }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.btn_close))
                    }
                    Box(
                        Modifier.size(36.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(scheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.TouchApp, null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(20.dp)) }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.lyrics_editor_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(track?.title.orEmpty(), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(
                        onClick = {
                            if (editor.stage == EditorStage.TEXT) editor.applyText()
                            viewModel.previewLyricsEditor()
                        },
                        enabled = editor.timedCount > 0,
                        shapes = IconButtonDefaults.shapes(),
                    ) { Icon(Icons.Rounded.Visibility, stringResource(R.string.lyrics_editor_preview)) }
                    IconButton(onClick = { askPublish = true }, enabled = !publishing && editor.timedCount > 0, shapes = IconButtonDefaults.shapes()) {
                        if (publishing) LoadingIndicator(Modifier.size(22.dp)) else Icon(Icons.Rounded.CloudUpload, stringResource(R.string.lyrics_editor_publish))
                    }
                    Button(onClick = { viewModel.saveLyricsEditor() }, enabled = editor.timedCount > 0, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.lyrics_editor_save))
                    }
                }
                Spacer(Modifier.height(8.dp))
                ExpressiveConnectedButtonGroup(
                    options = EditorStage.entries.toList(),
                    selectedOption = editor.stage,
                    onOptionSelected = { stage ->
                        if (stage != EditorStage.TEXT && editor.stage == EditorStage.TEXT) editor.applyText()
                        editor.stage = stage
                    },
                    uncheckedContainerColor = scheme.surfaceContainerHigh,
                    labelProvider = {
                        Text(
                            stringResource(
                                when (it) {
                                    EditorStage.TEXT -> R.string.lyrics_editor_stage_text
                                    EditorStage.SYNC -> R.string.lyrics_editor_stage_sync
                                    EditorStage.DUET -> R.string.lyrics_editor_stage_duet
                                }
                            ),
                            maxLines = 1,
                        )
                    },
                )
                Spacer(Modifier.height(8.dp))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (editor.stage) {
                        EditorStage.TEXT -> TextStage(viewModel, editor)
                        EditorStage.SYNC -> SyncStage(viewModel, editor)
                        EditorStage.DUET -> DuetStage(editor)
                    }
                }
            }
        }
    }

    if (askPublish) {
        val incomplete = stringResource(R.string.lyrics_editor_publish_incomplete)
        val published = stringResource(R.string.lyrics_editor_published)
        AlertDialog(
            onDismissRequest = { askPublish = false },
            title = { Text(stringResource(R.string.lyrics_editor_publish_title)) },
            text = { Text(stringResource(R.string.lyrics_editor_publish_desc)) },
            confirmButton = {
                Button(
                    onClick = {
                        askPublish = false
                        val t = track
                        if (!editor.prepareOutput(requireComplete = true) || t == null) {
                            Toast.makeText(context, incomplete, Toast.LENGTH_SHORT).show()
                        } else {
                            val lines = editor.build(viewModel.duration)
                            publishing = true
                            scope.launch {
                                val result = LrcLibPublisher.publish(
                                    LrcLibPublisher.Submission(
                                        trackName = t.title.orEmpty(),
                                        artistName = t.displayArtist.ifBlank { t.user?.username.orEmpty() },
                                        albumName = t.publisherMetadata?.albumTitle.orEmpty(),
                                        durationSeconds = (viewModel.duration / 1000).toInt(),
                                        plainLyrics = LyricsEditorExport.toPlain(lines),
                                        syncedLyrics = LyricsEditorExport.toLrc(lines),
                                    )
                                )
                                publishing = false
                                val message = when (result) {
                                    LrcLibPublisher.Result.Published -> published
                                    is LrcLibPublisher.Result.Failed -> context.getString(R.string.lyrics_editor_publish_failed, result.message)
                                }
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.lyrics_editor_publish)) }
            },
            dismissButton = {
                TextButton(onClick = { askPublish = false }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.btn_cancel)) }
            },
        )
    }
}

// ─── Text ──────────────────────────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TextStage(viewModel: PlayerViewModel, editor: LyricsEditorState) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fetching by remember { mutableStateOf(false) }
    val nothingOnGenius = stringResource(R.string.lyrics_editor_genius_none)
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = editor.text,
            onValueChange = { editor.text = it },
            placeholder = { Text(stringResource(R.string.lyrics_editor_text_hint)) },
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = {
                    val t = viewModel.uiCurrentTrack
                    if (t != null) {
                        fetching = true
                        scope.launch {
                            val query = listOf(t.title.orEmpty(), t.displayArtist).filter { it.isNotBlank() }.joinToString(" ")
                            val text = GeniusClient.search(query).firstOrNull()?.let { GeniusClient.lyrics(it.id) }
                            fetching = false
                            if (text.isNullOrBlank()) Toast.makeText(context, nothingOnGenius, Toast.LENGTH_SHORT).show()
                            else editor.text = LyricsEditorText.clean(text)
                        }
                    }
                },
                enabled = !fetching,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f),
            ) {
                if (fetching) { LoadingIndicator(Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
                Text(stringResource(R.string.lyrics_editor_from_genius), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(onClick = { editor.text = LyricsEditorText.clean(editor.text) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.lyrics_editor_clean), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(8.dp))
        ExpressiveConnectedButtonGroup(
            options = SyncMode.entries.toList(),
            selectedOption = editor.mode,
            onOptionSelected = { editor.mode = it },
            uncheckedContainerColor = scheme.surfaceContainerHigh,
            labelProvider = { Text(stringResource(if (it == SyncMode.LINE) R.string.lyrics_editor_mode_line else R.string.lyrics_editor_mode_word)) },
        )
        if (CustomLyricsStore.has(editor.trackId)) {
            TextButton(onClick = { viewModel.deleteCustomLyrics(); viewModel.closeLyricsEditor() }, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Delete, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.lyrics_editor_delete_custom))
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { editor.applyText(); editor.stage = EditorStage.SYNC },
            enabled = editor.text.isNotBlank(),
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(bottom = 4.dp),
        ) { Text(stringResource(R.string.lyrics_editor_start_sync), fontWeight = FontWeight.Bold) }
    }
}

// ─── Timing ────────────────────────────────────────────────────────────────────────────────────────────────

/** The playhead as the engine has it this instant, not the value the UI last copied. */
private fun playhead(): Long = MusicManager.player.currentPosition.coerceAtLeast(0L)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SyncStage(viewModel: PlayerViewModel, editor: LyricsEditorState) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    var position by remember { mutableLongStateOf(playhead()) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(Unit) {
        while (true) { position = playhead(); delay(50) }
    }
    LaunchedEffect(editor.cursor) {
        if (editor.lines.isNotEmpty()) listState.animateScrollToItem((editor.cursor - 2).coerceIn(0, editor.lines.lastIndex))
    }
    val duration = viewModel.duration.coerceAtLeast(1L)
    val speeds = listOf(0.5f, 0.75f, 1f)

    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.lyrics_editor_progress, editor.timedCount, editor.lines.size),
            style = MaterialTheme.typography.labelLarge,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.End),
        )
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = 60.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            itemsIndexed(editor.lines) { index, line ->
                val start = line.start
                val nextStart = editor.lines.getOrNull(index + 1)?.start
                SyncLine(
                    line = line,
                    isNext = index == editor.cursor,
                    wordCursor = if (index == editor.cursor) editor.wordCursor else -1,
                    mode = editor.mode,
                    playing = start != null && position >= start && (line.end?.let { position < it } ?: true) && (nextStart?.let { position < it } ?: true),
                    onClick = {
                        editor.moveTo(index)
                        start?.let { viewModel.seekTo((it - 1_500).coerceAtLeast(0)) }
                    },
                )
            }
        }
        Surface(shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.padding(bottom = 8.dp)) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(LyricsEditorExport.stamp(position), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = dragging ?: (position.toFloat() / duration).coerceIn(0f, 1f),
                        onValueChange = { dragging = it },
                        onValueChangeFinished = { dragging?.let { viewModel.seekTo((it * duration).toLong()) }; dragging = null },
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    Text(LyricsEditorExport.stamp(duration), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(onClick = { viewModel.togglePlayPause() }, shapes = IconButtonDefaults.shapes()) {
                        Icon(if (viewModel.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
                    }
                    Spacer(Modifier.width(8.dp))
                    ExpressiveConnectedButtonGroup(
                        options = speeds,
                        selectedOption = viewModel.effectsState.speed.takeIf { it in speeds },
                        onOptionSelected = { viewModel.setCustomSpeed(it) },
                        fillMaxWidth = false,
                        uncheckedContainerColor = scheme.surfaceContainerHighest,
                        labelProvider = { Text(if (it == 1f) "1×" else "$it×", style = MaterialTheme.typography.labelMedium) },
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = { editor.undo()?.let { viewModel.seekTo((it - 2_000).coerceAtLeast(0)) } },
                        shapes = IconButtonDefaults.shapes(),
                    ) { Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.lyrics_editor_undo)) }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { editor.stampEnd(playhead()); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.height(72.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardReturn, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.lyrics_editor_end), maxLines = 2)
                    }
                    // The tap: big, for a thumb, and felt.
                    Button(
                        onClick = { editor.tap(playhead()); haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f).height(72.dp),
                    ) {
                        Icon(Icons.Rounded.TouchApp, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.lyrics_editor_tap), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyncLine(line: EditorLine, isNext: Boolean, wordCursor: Int, mode: SyncMode, playing: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        when {
            isNext -> scheme.primaryContainer
            playing -> scheme.secondaryContainer
            else -> Color.Transparent
        },
        label = "syncLine",
    )
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(container)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = if (isNext) 12.dp else 6.dp),
    ) {
        Text(
            line.start?.let { LyricsEditorExport.stamp(it) } ?: "--:--.--",
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.labelSmall,
            color = if (line.start != null) scheme.primary else scheme.outline,
        )
        val style = if (isNext) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge
        if (mode == SyncMode.WORD && isNext) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                line.words.forEachIndexed { i, w ->
                    Text(
                        w.text,
                        style = style,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            i < wordCursor -> scheme.onPrimaryContainer
                            i == wordCursor -> scheme.primary
                            else -> scheme.onPrimaryContainer.copy(alpha = 0.45f)
                        },
                    )
                }
            }
        } else {
            Text(
                if (line.isBackground) "(${line.text})" else line.text,
                style = style,
                fontWeight = if (isNext) FontWeight.Bold else FontWeight.Medium,
                fontStyle = if (line.isBackground) FontStyle.Italic else null,
                color = if (isNext) scheme.onPrimaryContainer else if (line.start != null && !playing) scheme.onSurface.copy(alpha = 0.6f) else scheme.onSurface,
            )
        }
    }
}

// ─── Singers ───────────────────────────────────────────────────────────────────────────────────────────────

/** Who sings each line (desktop tester's list, 87): to make a duet, or to fix one the app split wrongly. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DuetStage(editor: LyricsEditorState) {
    val scheme = MaterialTheme.colorScheme
    val singers = listOf(LyricSinger.DEFAULT, LyricSinger.SINGER_1, LyricSinger.SINGER_2, LyricSinger.BOTH)
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Text(stringResource(R.string.lyrics_editor_singer_hint), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        itemsIndexed(editor.lines) { index, line ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(scheme.surfaceContainerHigh)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    if (line.isBackground) "(${line.text})" else line.text,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    textAlign = when (line.singer) {
                        LyricSinger.SINGER_2 -> TextAlign.End
                        LyricSinger.BOTH -> TextAlign.Center
                        else -> TextAlign.Start
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                ExpressiveConnectedButtonGroup(
                    options = singers,
                    selectedOption = line.singer,
                    onOptionSelected = { editor.setSinger(index, it) },
                    uncheckedContainerColor = scheme.surfaceContainerHighest,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    labelProvider = {
                        Text(
                            stringResource(
                                when (it) {
                                    LyricSinger.SINGER_1 -> R.string.lyrics_editor_singer_1
                                    LyricSinger.SINGER_2 -> R.string.lyrics_editor_singer_2
                                    LyricSinger.BOTH -> R.string.lyrics_editor_singer_both
                                    else -> R.string.lyrics_editor_singer_none
                                }
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                    },
                )
                ExpressiveConnectedButtonGroup(
                    options = listOf(true),
                    selectedOption = line.isBackground.takeIf { it },
                    onOptionSelected = { editor.setBackground(index, !line.isBackground) },
                    fillMaxWidth = false,
                    uncheckedContainerColor = scheme.surfaceContainerHighest,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    labelProvider = { Text(stringResource(R.string.lyrics_editor_backing), style = MaterialTheme.typography.labelMedium) },
                )
            }
        }
    }
}
