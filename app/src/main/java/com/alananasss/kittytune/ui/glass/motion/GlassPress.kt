package com.alananasss.kittytune.ui.glass.motion

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** How a pressed piece of glass is drawn relative to its resting place. */
internal data class GlassPressTransform(
    val scaleX: Float,
    val scaleY: Float,
    val translationX: Float,
    val translationY: Float,
)

/** The furthest a pressed control may grow on either axis, whatever its size or the finger does. */
internal const val MAX_PRESS_SCALE = 1.18f

/**
 * The press shape of a glass control: it swells by [swellPx], leans toward the finger and stretches
 * a little along the drag.
 *
 * Everything saturates. The reference implementation adds `drag distance / size` to the scale, which
 * is fine on a wide 48 dp button and doubles a 36 dp one as soon as the finger leaves it. Here the
 * swell is proportional to the control and the drag only ever approaches a small limit.
 */
internal fun glassPressTransform(
    width: Float,
    height: Float,
    progress: Float,
    drag: Offset,
    swellPx: Float,
    maxLeanPx: Float,
): GlassPressTransform {
    if (width <= 0f || height <= 0f) return GlassPressTransform(1f, 1f, 0f, 0f)
    val p = progress.coerceIn(0f, 1.1f)
    val minSide = min(width, height)
    val maxSide = max(width, height)

    // The same number of pixels on every side of a round button; on a wide panel the long side sets
    // the limit, so a mini player does not grow past the edges of the screen.
    val swell = min(swellPx, minSide * 0.10f)
    val scale = 1f + p * min(swell / minSide, 2f * swell / maxSide)

    val distance = hypot(drag.x, drag.y)
    if (distance < 0.5f) return GlassPressTransform(scale, scale, 0f, 0f)
    val reach = (1f - exp(-distance / (minSide * 1.5f))) * p
    val dirX = drag.x / distance
    val dirY = drag.y / distance
    val lean = min(maxLeanPx, minSide * 0.08f) * reach
    val stretch = 0.05f * reach
    val stretchX = stretch * (minSide / width)
    val stretchY = stretch * (minSide / height)
    return GlassPressTransform(
        scaleX = (scale + stretchX * (abs(dirX) - 0.5f * abs(dirY))).coerceIn(1f / MAX_PRESS_SCALE, MAX_PRESS_SCALE),
        scaleY = (scale + stretchY * (abs(dirY) - 0.5f * abs(dirX))).coerceIn(1f / MAX_PRESS_SCALE, MAX_PRESS_SCALE),
        translationX = dirX * lean,
        translationY = dirY * lean,
    )
}
