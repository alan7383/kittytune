package com.alananasss.kittytune.ui.common

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Three bars bouncing out of step, the usual "this one is playing" mark; held still at different heights when it
 * is paused. [color] is the bars' colour, since they sit on covers, buttons and plain surfaces alike.
 */
@Composable
fun PlayingBars(isPlaying: Boolean, modifier: Modifier = Modifier, color: Color = Color.White) {
    // Nothing runs while paused, and while playing only the drawing is done again, neither composition nor layout.
    val heights = if (isPlaying) bouncingHeights() else null
    Box(modifier.drawBehind {
        val gap = 2.dp.toPx()
        val width = (size.width - gap * (PAUSED_BAR_HEIGHTS.size - 1)) / PAUSED_BAR_HEIGHTS.size
        PAUSED_BAR_HEIGHTS.forEachIndexed { i, still ->
            val height = size.height * (heights?.get(i)?.value ?: still)
            drawRoundRect(color, Offset(i * (width + gap), size.height - height), Size(width, height), CornerRadius(1.dp.toPx()))
        }
    })
}

@Composable
private fun bouncingHeights(): List<androidx.compose.runtime.State<Float>> {
    val transition = rememberInfiniteTransition(label = "playing_bars")
    return BAR_PERIODS_MS.mapIndexed { i, period ->
        transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(period), RepeatMode.Reverse),
            label = "playing_bar_$i",
        )
    }
}

private val BAR_PERIODS_MS = listOf(420, 560, 360)
private val PAUSED_BAR_HEIGHTS = listOf(0.4f, 0.7f, 0.5f)
