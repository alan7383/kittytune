@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.alananasss.kittytune.ui.upload

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.studio.StudioBlock
import com.alananasss.kittytune.ui.studio.StudioGroup
import com.alananasss.kittytune.ui.studio.StudioNotice
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

internal fun clock(seconds: Int): String = "%d:%02d".format(seconds / 60, seconds % 60)

/** Chooses which twenty seconds listeners hear when they come across the track. */
@Composable
internal fun SnippetSection(viewModel: UploadViewModel) {
    if (viewModel.trackDurationSeconds <= 0) {
        StudioNotice(Icons.Rounded.Audiotrack, str("upload_advanced_snippet_title"), str("upload_advanced_snippet_no_audio"))
        return
    }
    val player = rememberSnippetPlayer(viewModel)
    var samples by remember { mutableStateOf<FloatArray?>(null) }
    // A file just chosen has no waveform yet; the edited track's would not be its own.
    val url = viewModel.waveformUrl.takeIf { viewModel.selectedFile == null }
    LaunchedEffect(url) { samples = url?.let { loadWaveform(it) } }
    fun move(start: Int) {
        player.stop()
        viewModel.moveSnippet(start)
    }
    StudioGroup(
        listOf(
            { shape ->
                StudioBlock(shape) {
                    Text(str("upload_advanced_snippet_title"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(str("upload_advanced_snippet_desc"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    SnippetWaveform(viewModel, samples, ::move)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${clock(viewModel.snippetStartSeconds)} – ${clock(viewModel.snippetEndSeconds)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                        Text(clock(viewModel.trackDurationSeconds), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            { shape ->
                StudioBlock(shape) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = player::toggle, shapes = ButtonDefaults.shapes()) {
                            if (player.isLoading) LoadingIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                            else Icon(if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (player.isPlaying) str("upload_advanced_snippet_pause") else str("upload_advanced_snippet_play"), fontWeight = FontWeight.Bold)
                        }
                        listOf(-5, -1, 1, 5).forEach { step ->
                            FilledTonalButton(onClick = hapticAction(HapticKind.UI) { move(viewModel.snippetStartSeconds + step) }, shapes = ButtonDefaults.shapes()) { Text("${if (step > 0) "+" else "−"}${kotlin.math.abs(step)} s") }
                        }
                        if (viewModel.isSnippetCustomized) {
                            TextButton(onClick = hapticAction(HapticKind.UI) { move(0); viewModel.isSnippetCustomized = false }, shapes = ButtonDefaults.shapes()) { Text(str("upload_advanced_snippet_reset")) }
                        }
                    }
                }
            },
        ),
    )
}

@Composable
private fun SnippetWaveform(viewModel: UploadViewModel, samples: FloatArray?, move: (Int) -> Unit) {
    val duration = viewModel.trackDurationSeconds
    val length = viewModel.snippetEndSeconds - viewModel.snippetStartSeconds
    val on = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val window = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    val label = str("upload_advanced_snippet_title")
    Canvas(
        Modifier.fillMaxWidth().height(110.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(viewModel.snippetStartSeconds.toFloat(), 0f..(duration - length).coerceAtLeast(0).toFloat())
                setProgress { move(it.toInt()); true }
            }
            .pointerInput(duration) { detectTapGestures { move((it.x / size.width * duration - length / 2f).toInt()) } }
            .pointerInput(duration) {
                var at = 0f
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        val second = start.x / size.width * duration
                        at = viewModel.snippetStartSeconds.toFloat()
                        // Taken outside the window, it comes under the pointer first.
                        if (second < at || second > at + length) at = second - length / 2f
                    },
                    onHorizontalDrag = { change, by ->
                        change.consume()
                        at = (at + by / size.width * duration).coerceIn(0f, (duration - length).coerceAtLeast(0).toFloat())
                        if (at.toInt() != viewModel.snippetStartSeconds) move(at.toInt())
                    },
                )
            },
    ) {
        val left = viewModel.snippetStartSeconds.toFloat() / duration * size.width
        val right = viewModel.snippetEndSeconds.toFloat() / duration * size.width
        drawRoundRect(window, Offset(left, 0f), Size(right - left, size.height), CornerRadius(12.dp.toPx()))
        val step = 5.dp.toPx()
        val thickness = 3.dp.toPx()
        val bars = (size.width / step).toInt().coerceAtLeast(1)
        for (i in 0 until bars) {
            val level = samples?.let { all ->
                val from = i * all.size / bars
                (from until ((i + 1) * all.size / bars).coerceIn(from + 1, all.size.coerceAtLeast(from + 1))).maxOf { all.getOrElse(it) { 0f } }
            } ?: (0.35f + 0.2f * sin(i * 0.45f) * sin(i * 0.11f * PI.toFloat()))
            val height = (level.coerceIn(0.05f, 1f)) * (size.height - 20.dp.toPx())
            val x = i * step + (step - thickness) / 2f
            drawRoundRect(if (x + thickness >= left && x <= right) on else off, Offset(x, (size.height - height) / 2f), Size(thickness, height), CornerRadius(thickness / 2f))
        }
        drawRoundRect(on, Offset(left, 0f), Size(right - left, size.height), CornerRadius(12.dp.toPx()), style = Stroke(2.5.dp.toPx()))
    }
}

private suspend fun loadWaveform(url: String): FloatArray? = withContext(Dispatchers.IO) {
    runCatching {
        val body = com.alananasss.kittytune.data.network.ProxyManager.getOkHttpClient().newCall(Request.Builder().url(url).build()).execute().use { it.body?.string() }.orEmpty()
        val json = JsonParser.parseString(body).asJsonObject
        val top = json.get("height")?.asDouble?.takeIf { it > 0 } ?: 140.0
        json.getAsJsonArray("samples")!!.map { (it.asDouble / top).coerceIn(0.0, 1.0).pow(1.5).toFloat() }.toFloatArray().takeIf { it.isNotEmpty() }
    }.getOrNull()
}
