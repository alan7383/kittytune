package com.alananasss.kittytune.ui.alarm

import androidx.compose.foundation.Canvas
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.alananasss.kittytune.data.alarm.AlarmSourceKind
import kotlin.math.PI
import kotlin.math.sin

/** The mark of a source where there is only room for a glyph. My Wave is drawn as what it is called. */
@Composable
internal fun SourceGlyph(kind: AlarmSourceKind, tint: Color, modifier: Modifier = Modifier) {
    val icon = sourceIcon(kind)
    if (icon != null) {
        Icon(icon, null, modifier, tint = tint)
        return
    }
    Canvas(modifier) {
        val stroke = Stroke(size.height * 0.11f, cap = StrokeCap.Round)
        for (line in listOf(0.34f, 0.66f)) {
            drawPath(swell(size.width * 0.1f, size.width * 0.9f, size.height * line, size.height * 0.1f, size.width * 0.53f, 0f), tint, style = stroke)
        }
    }
}

/** Two swells rolling past each other, filling the shape they are in from below. */
@Composable
internal fun WaveSwells(color: Color, modifier: Modifier = Modifier) {
    // Read while drawing only: nothing is composed again for it.
    val roll = alarmLoop(5200, 0f, 1f, reverse = false)
    Canvas(modifier) {
        sea(0.46f, 0.075f, -roll.value, color.copy(alpha = color.alpha * 0.4f))
        sea(0.62f, 0.065f, roll.value + 0.35f, color)
    }
}

/** Drawn past the edges, so that turning the shape around it leaves no corner bare. */
private fun DrawScope.sea(level: Float, height: Float, phase: Float, color: Color) {
    val over = size.width * 0.25f
    val path = swell(-over, size.width + over, size.height * level, size.height * height, size.width * 0.8f, phase)
    path.lineTo(size.width + over, size.height + over)
    path.lineTo(-over, size.height + over)
    path.close()
    drawPath(path, color)
}

private fun swell(from: Float, to: Float, y: Float, height: Float, length: Float, phase: Float) = Path().apply {
    for (step in 0..STEPS) {
        val x = from + (to - from) * step / STEPS
        val at = y - height * sin(2 * PI * ((x - from) / length + phase)).toFloat()
        if (step == 0) moveTo(x, at) else lineTo(x, at)
    }
}

private const val STEPS = 48
