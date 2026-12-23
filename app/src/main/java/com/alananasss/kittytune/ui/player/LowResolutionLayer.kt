package com.alananasss.kittytune.ui.player

import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints

/**
 * How many times smaller than the screen a heavily blurred background is drawn.
 *
 * What a blur this wide leaves has no detail to lose, while its cost follows the pixel count: at full size, on a
 * 2560 x 1600 tablet, the background alone took most of the GPU's frame and the lyrics above it stuttered.
 * Without blur (before Android 12) the picture stays sharp, so it is drawn at full size there.
 */
internal val BLURRED_BACKGROUND_DOWNSCALE: Int =
    blurredBackgroundDownscale(Build.VERSION.SDK_INT)

internal fun blurredBackgroundDownscale(sdk: Int): Int = if (sdk >= Build.VERSION_CODES.S) 8 else 1

/** One side of the small layer: never empty, and never short of covering [full] once scaled back up. */
internal fun downscaledSide(full: Int, downscale: Int): Int = ((full + downscale - 1) / downscale).coerceAtLeast(1)

/**
 * Lays the content out [downscale] times smaller and stretches it back over the same area. Any layer inside
 * (a blur, an offscreen buffer) is then rasterised small; lengths inside must be divided by [downscale].
 */
internal fun Modifier.drawnSmaller(downscale: Int): Modifier =
    if (downscale <= 1) this else layout { measurable, constraints ->
        if (!constraints.hasBoundedWidth || !constraints.hasBoundedHeight) {
            val placeable = measurable.measure(constraints)
            return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val placeable = measurable.measure(
            Constraints.fixed(downscaledSide(width, downscale), downscaledSide(height, downscale))
        )
        layout(width, height) {
            placeable.placeWithLayer(0, 0) {
                scaleX = downscale.toFloat()
                scaleY = downscale.toFloat()
                transformOrigin = TransformOrigin(0f, 0f)
                clip = false
            }
        }
    }
