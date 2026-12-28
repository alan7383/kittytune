@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.alananasss.kittytune.ui.upload

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.data.upload.UploadState
import com.alananasss.kittytune.data.upload.UploadStep
import com.alananasss.kittytune.ui.studio.StudioBlock
import com.alananasss.kittytune.ui.studio.StudioGroup

/** Where the page leads once the track is up. */
class UploadLinks(val back: () -> Unit, val studio: () -> Unit, val track: (Long) -> Unit, val share: (Long) -> Unit, val login: () -> Unit, val web: (String) -> Unit)

private val STEPS = listOf(UploadStep.UPLOADING_FILE, UploadStep.TRANSCODING, UploadStep.CREATING_TRACK, UploadStep.UPLOADING_ARTWORK)

/** Takes the page while the track goes up, and says how it ended. */
@Composable
internal fun UploadOutcome(viewModel: UploadViewModel, state: UploadState, links: UploadLinks) {
    UploadPage(Modifier.fillMaxSize(), padding = PaddingValues(20.dp), vertical = Arrangement.Center, horizontal = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            when (state) {
                is UploadState.Uploading -> InProgress(viewModel, state, links)
                is UploadState.Success -> Done(viewModel, state, links)
                is UploadState.Error -> Failed(viewModel, state)
                else -> Unit
            }
        }
    }
}

@Composable
private fun Headline(title: String, body: String, icon: ImageVector, error: Boolean = false) {
    val container = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
    val ink = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
    Box(Modifier.size(132.dp).clip((if (error) MaterialShapes.Pentagon else MaterialShapes.Cookie12Sided).toShape()).background(container), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(60.dp))
    }
    Spacer(Modifier.height(20.dp))
    Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
    Spacer(Modifier.height(6.dp))
    Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun InProgress(viewModel: UploadViewModel, state: UploadState.Uploading, links: UploadLinks) {
    val progress by animateFloatAsState(state.progress.coerceIn(0f, 1f), label = "upload")
    val now = STEPS.indexOf(state.step)
    LoadingIndicator(Modifier.size(132.dp))
    Spacer(Modifier.height(16.dp))
    Text(viewModel.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 2)
    if (viewModel.isSeries) Text(str("upload_series_waiting", viewModel.waiting.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text("${(progress * 100).toInt()} %", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(12.dp))
    LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(24.dp))
    val steps = STEPS.filter { it != UploadStep.UPLOADING_ARTWORK || viewModel.artworkBitmap != null }
    StudioGroup(
        steps.map { step ->
            { shape ->
                val index = STEPS.indexOf(step)
                val here = index == now
                StudioBlock(shape, color = if (here) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        when {
                            index < now -> Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                            here -> LoadingIndicator(Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
                            else -> Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = MaterialTheme.colorScheme.outline)
                        }
                        Spacer(Modifier.width(16.dp))
                        Text(str(step.labelKey), style = MaterialTheme.typography.bodyLarge, fontWeight = if (here) FontWeight.Bold else FontWeight.Medium, color = if (here) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                        if (here && step == UploadStep.UPLOADING_FILE) Text("${(viewModel.uploadFileProgress * 100).toInt()} %", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
        },
    )
    Spacer(Modifier.height(16.dp))
    Text(str("upload_background_hint"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Past this point the track may exist already: stopping would leave half of one.
        if (state.step != UploadStep.CREATING_TRACK && state.step != UploadStep.UPLOADING_ARTWORK) {
            TextButton(onClick = hapticAction(HapticKind.UI, viewModel::cancelUpload), shapes = ButtonDefaults.shapes()) { Text(str("upload_btn_cancel")) }
        }
        FilledTonalButton(onClick = hapticAction(HapticKind.UI, links.back), shapes = ButtonDefaults.shapes()) { Text(str("upload_btn_background"), fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun Done(viewModel: UploadViewModel, state: UploadState.Success, links: UploadLinks) {
    val id = state.trackUrn.substringAfterLast(":").toLongOrNull() ?: 0L
    Headline(str("upload_success_title"), if (viewModel.sentCount > 1) str("upload_series_done", viewModel.sentCount) else str("upload_background_done", state.trackTitle), Icons.Rounded.CheckCircle)
    val warnings = viewModel.uploadWarnings.map { str(it) }
    val offersAmplify = viewModel.amplifyProblem == null && !viewModel.amplify
    val notes = buildList<@Composable (androidx.compose.ui.graphics.Shape) -> Unit> {
        warnings.forEach { warning ->
            add { shape ->
                StudioBlock(shape, color = MaterialTheme.colorScheme.errorContainer) {
                    Row { Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer); Spacer(Modifier.width(12.dp)); Text(warning, color = MaterialTheme.colorScheme.onErrorContainer) }
                }
            }
        }
        if (offersAmplify) add { shape ->
            StudioBlock(shape) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Campaign, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(if (viewModel.isAmplified) str("amplify_pending_desc") else str("amplify_what"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
                if (!viewModel.isAmplified) {
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = hapticAction(HapticKind.UI, viewModel::amplifyUploaded), enabled = !viewModel.isAmplifying, shapes = ButtonDefaults.shapes()) {
                        if (viewModel.isAmplifying) LoadingIndicator(Modifier.size(24.dp)) else Text(str("amplify_track"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
    if (notes.isNotEmpty()) {
        StudioGroup(notes)
        Spacer(Modifier.height(20.dp))
    }
    fun leave(where: () -> Unit) { viewModel.reset(); where() }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (viewModel.waiting.isNotEmpty()) {
            Button(onClick = hapticAction(HapticKind.UI, viewModel::next), shapes = ButtonDefaults.shapes(), modifier = Modifier.height(56.dp)) { ButtonLabel(Icons.Rounded.CloudUpload, str("upload_series_next", viewModel.waiting.size)) }
            FilledTonalButton(onClick = hapticAction(HapticKind.UI) { links.share(id) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(56.dp)) { ButtonLabel(Icons.Rounded.Share, str("studio_share")) }
            return@FlowRow
        }
        Button(onClick = hapticAction(HapticKind.UI) { links.share(id) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(56.dp)) { ButtonLabel(Icons.Rounded.Share, str("studio_share")) }
        FilledTonalButton(onClick = hapticAction(HapticKind.UI) { leave { links.track(id) } }, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(56.dp)) { ButtonLabel(Icons.Rounded.MusicNote, str("upload_btn_view_track")) }
        FilledTonalButton(onClick = hapticAction(HapticKind.UI) { leave(links.studio) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(56.dp)) { ButtonLabel(Icons.Rounded.BarChart, str("studio_title")) }
        FilledTonalButton(onClick = hapticAction(HapticKind.UI, viewModel::reset), shapes = ButtonDefaults.shapes(), modifier = Modifier.height(56.dp)) { ButtonLabel(Icons.Rounded.Add, str("upload_btn_upload_another")) }
    }
}

@Composable
private fun Failed(viewModel: UploadViewModel, state: UploadState.Error) {
    Headline(str("upload_error_title"), if (state.formatArg != null) str(state.messageKey, state.formatArg) else str(state.messageKey, ""), Icons.Rounded.ErrorOutline, error = true)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = hapticAction(HapticKind.UI, viewModel::resetToFileSelected), shapes = ButtonDefaults.shapes()) { Text(str("upload_btn_back_to_form")) }
        Button(onClick = hapticAction(HapticKind.UI) { viewModel.resetToFileSelected(); viewModel.startUpload() }, shapes = ButtonDefaults.shapes()) { ButtonLabel(Icons.Rounded.CloudUpload, str("upload_btn_retry")) }
    }
}

@Composable
internal fun ButtonLabel(icon: ImageVector, text: String) {
    Icon(icon, null, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
}
