package com.alananasss.kittytune.wear.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** The dial a finger turns to move through the song: open at the bottom, where the play button sits. */
object ScrubRingDefaults {
    const val GAP_DEGREES = 80f
    const val SWEEP = 360f - GAP_DEGREES
    const val START = 90f + GAP_DEGREES / 2

    val StrokeWidth: Dp = 7.dp
    val Amplitude: Dp = 2.dp
    val EdgeInset: Dp = 13.dp
    val HandleLength: Dp = 22.dp
    val HandleWidth: Dp = 5.dp

    /** From this share of the radius outwards, a finger holds the dial; closer in are the time and the buttons. */
    const val TOUCH_FROM = 0.68f

    /** Where on the dial a touch at ([x], [y]) from its centre falls, between 0 and 1. The gap gives its closest end. */
    fun fractionAt(x: Float, y: Float): Float {
        val degrees = (atan2(y, x) * 180 / PI).toFloat()
        val along = ((degrees - START) % 360f + 360f) % 360f
        return when {
            along <= SWEEP -> along / SWEEP
            along < SWEEP + GAP_DEGREES / 2 -> 1f
            else -> 0f
        }
    }

    /** A finger crossing the gap stays at the end it came from: the song must not jump from its end to its start. */
    fun follow(previous: Float, next: Float): Float = if (abs(next - previous) > 0.5f) previous.roundToInt().toFloat() else next
}

@Composable
fun ScrubRing(
    progress: () -> Float,
    onScrub: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onScrubbing: (Boolean) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val currentOnScrub by rememberUpdatedState(onScrub)
    val currentOnScrubbing by rememberUpdatedState(onScrubbing)
    val path = remember { Path() }
    Canvas(
        modifier
            // The left edge of the dial is where the system starts its own "back" swipe.
            .systemGestureExclusion()
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val first = down.position - center
                    if (hypot(first.x, first.y) < center.x * ScrubRingDefaults.TOUCH_FROM) return@awaitEachGesture
                    // In the gap there is nothing to hold.
                    val angle = (atan2(first.y, first.x) * 180 / PI).toFloat()
                    if (abs(angle - 90f) < ScrubRingDefaults.GAP_DEGREES / 2 - 6f) return@awaitEachGesture
                    down.consume()
                    var at = ScrubRingDefaults.fractionAt(first.x, first.y)
                    currentOnScrubbing(true)
                    currentOnScrub(at)
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val position = change.position - center
                            change.consume()
                            val next = ScrubRingDefaults.follow(at, ScrubRingDefaults.fractionAt(position.x, position.y))
                            if (next != at) {
                                at = next
                                currentOnScrub(at)
                            }
                        }
                    } finally {
                        currentOnScrubbing(false)
                    }
                }
            }
    ) {
        val radius = size.minDimension / 2 - ScrubRingDefaults.EdgeInset.toPx()
        val stroke = ScrubRingDefaults.StrokeWidth.toPx()
        val done = ScrubRingDefaults.SWEEP * progress().coerceIn(0f, 1f)
        val waves = (radius * ScrubRingDefaults.SWEEP * PI / 180 / 20.dp.toPx()).roundToInt()
        // Air between the handle and the line on either side of it, as in Expressive's sliders.
        val gap = ((stroke + ScrubRingDefaults.HandleWidth.toPx()) / radius * 180 / PI).toFloat()
        val end = ScrubRingDefaults.SWEEP
        if (done + gap < end) dial(path, radius, 0f, waves, done + gap, end, stroke, colors.primary.copy(alpha = 0.28f))
        if (done - gap > 0f) dial(path, radius, ScrubRingDefaults.Amplitude.toPx(), waves, 0f, done - gap, stroke, colors.primary)
        val half = ScrubRingDefaults.HandleLength.toPx() / 2
        val radians = (ScrubRingDefaults.START + done) * PI / 180
        val direction = Offset(cos(radians).toFloat(), sin(radians).toFloat())
        drawLine(
            colors.primary, center + direction * (radius - half), center + direction * (radius + half),
            ScrubRingDefaults.HandleWidth.toPx(), StrokeCap.Round,
        )
    }
}

private fun DrawScope.dial(
    path: Path, radius: Float, amplitude: Float, waves: Int, from: Float, to: Float, width: Float, color: Color,
) {
    path.rewind()
    val steps = ((to - from) / 1.5f).toInt().coerceAtLeast(1)
    for (step in 0..steps) {
        val along = from + (to - from) * step / steps
        val r = radius + amplitude * sin(along / ScrubRingDefaults.SWEEP * waves * 2 * PI).toFloat()
        val radians = (ScrubRingDefaults.START + along) * PI / 180
        val point = center + Offset((r * cos(radians)).toFloat(), (r * sin(radians)).toFloat())
        if (step == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
    }
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
