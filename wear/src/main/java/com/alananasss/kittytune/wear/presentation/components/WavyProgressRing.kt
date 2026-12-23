package com.alananasss.kittytune.wear.presentation.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object WavyProgressRingDefaults {
    val StrokeWidth: Dp = 4.dp
    val Amplitude: Dp = 1.5.dp

    /** Between the glass and the middle of the line. */
    val EdgeInset: Dp = 5.dp

    /** Left open at the top, where the time is written. */
    const val TIME_GAP_DEGREES = 70f

    /** How far the ring reaches into the screen: nothing else may be drawn beyond it. */
    val Depth: Dp = EdgeInset + Amplitude + StrokeWidth / 2
}

/**
 * Material 3 Expressive's wavy progress, bent around the edge of the watch: a wave while [wavy], a plain line
 * once it is not. The wave stands still on purpose, so that a playing song does not redraw the screen forever.
 */
@Composable
fun WavyProgressRing(
    progress: () -> Float,
    wavy: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.22f),
) {
    val waveHeight by animateFloatAsState(
        if (wavy) 1f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "waveHeight"
    )
    val path = remember { Path() }
    Canvas(modifier) {
        val sweep = 360f - WavyProgressRingDefaults.TIME_GAP_DEGREES
        val start = -90f + WavyProgressRingDefaults.TIME_GAP_DEGREES / 2
        val done = sweep * progress().coerceIn(0f, 1f)
        val radius = size.minDimension / 2 - WavyProgressRingDefaults.EdgeInset.toPx()
        // Whole waves only, about 17dp long, so that both ends of a full ring sit on the line.
        val waves = (radius * sweep * PI / 180 / 17.dp.toPx()).roundToInt()
        // Room for the two round ends plus a little air, as in the Material indicators.
        val gap = (WavyProgressRingDefaults.StrokeWidth.toPx() * 2 / radius * 180 / PI).toFloat()

        val trackStart = if (done > 0f) done + gap else 0f
        if (trackStart < sweep) arc(path, radius, 0f, 0, start + trackStart, start + sweep, start, sweep, trackColor)
        if (done > 0f) {
            val amplitude = WavyProgressRingDefaults.Amplitude.toPx() * waveHeight
            arc(path, radius, amplitude, waves, start, start + done, start, sweep, color)
        }
    }
}

private fun DrawScope.arc(
    path: Path, radius: Float, amplitude: Float, waves: Int,
    from: Float, to: Float, ringStart: Float, ringSweep: Float, color: Color,
) {
    path.rewind()
    val steps = ((to - from) / 1.5f).toInt().coerceAtLeast(1)
    for (step in 0..steps) {
        val degrees = from + (to - from) * step / steps
        val wave = sin((degrees - ringStart) / ringSweep * waves * 2 * PI).toFloat()
        val r = radius + amplitude * wave
        val radians = degrees * PI / 180
        val point = center + Offset((r * cos(radians)).toFloat(), (r * sin(radians)).toFloat())
        if (step == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
    }
    val width = WavyProgressRingDefaults.StrokeWidth.toPx()
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
