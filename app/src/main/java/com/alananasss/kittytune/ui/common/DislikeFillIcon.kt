package com.alananasss.kittytune.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The dislike of a My Wave track: the thumb starts as an outline, fills from the bottom when pressed, and only then
 * does the wave move on, so the press is seen before the track goes. Held per track: the next one starts empty.
 */
@Stable
class DislikeFill internal constructor(private val scope: CoroutineScope) {
    internal val progress = Animatable(0f)

    /** Fills the thumb, then runs [action]. A second press while it fills is ignored: one dislike per track. */
    fun press(action: () -> Unit) {
        if (progress.isRunning || progress.value > 0f) return
        scope.launch {
            progress.animateTo(1f, tween(DISLIKE_FILL_MS, easing = FastOutSlowInEasing))
            action()
        }
    }
}

/** A [DislikeFill] that starts over for every [trackKey]. */
@Composable
fun rememberDislikeFill(trackKey: Any?): DislikeFill {
    val scope = rememberCoroutineScope()
    return remember(trackKey) { DislikeFill(scope) }
}

/** The thumb of [fill]: an outline in [tint], filled in [fillTint] from the bottom up as it is pressed. */
@Composable
fun DislikeFillIcon(fill: DislikeFill, contentDescription: String, tint: Color, fillTint: Color, size: Dp) {
    Box {
        Icon(Icons.Outlined.ThumbDown, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(size))
        Icon(
            Icons.Rounded.ThumbDown,
            contentDescription = null,
            tint = fillTint,
            modifier = Modifier.size(size).drawWithContent {
                // Read while drawing: the fill redraws the icon without recomposing the bar around it.
                val p = fill.progress.value
                if (p > 0f) clipRect(top = this.size.height * (1f - p)) { this@drawWithContent.drawContent() }
            },
        )
    }
}

private const val DISLIKE_FILL_MS = 320
