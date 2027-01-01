package com.alananasss.kittytune.ui.modifiers

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import com.alananasss.kittytune.ui.player.coversEverything
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Rect

enum class BlurDirection { TOP, BOTTOM }

/**
 * The same look as on Android at a fraction of the price. There a shader reads the picture eighty times for every
 * point of the whole screen; here only the strip itself is blurred, once, and fades out over what is under it.
 */
fun Modifier.progressiveBlur(blurRadius: Float, height: Float, direction: BlurDirection = BlurDirection.TOP, showGradientOverlay: Boolean = true): Modifier = composed {
    val tint = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f)
    val blur = remember(blurRadius) { if (blurRadius > 0f) ImageFilter.makeBlur(blurRadius * SIGMA, blurRadius * SIGMA, FilterTileMode.CLAMP) else null }
    val cover = remember { coversEverything() }
    Modifier.drawWithContent {
        // Nobody sees the screen under the open player.
        if (cover.value) return@drawWithContent
        drawContent()
        val strip = minOf(height, size.height)
        if (strip <= 0f) return@drawWithContent
        val top = if (direction == BlurDirection.TOP) 0f else size.height - strip
        fun fade(vararg steps: Pair<Float, Color>) = Brush.verticalGradient(*(if (direction == BlurDirection.TOP) steps.toList() else steps.map { (at, c) -> 1 - at to c }.reversed()).toTypedArray(), startY = top, endY = top + strip)
        val area = Size(size.width, strip)
        if (blur != null) {
            val canvas = drawContext.canvas.nativeCanvas
            val bounds = Rect.makeXYWH(0f, top, size.width, strip)
            canvas.save(); canvas.clipRect(bounds)
            canvas.saveLayer(Canvas.SaveLayerRec(bounds = bounds, backdrop = blur))
            drawRect(fade(0f to Color.Black, 0.45f to Color.Black.copy(alpha = 0.75f), 1f to Color.Transparent), Offset(0f, top), area, blendMode = BlendMode.DstIn)
            canvas.restore(); canvas.restore()
        }
        if (showGradientOverlay) drawRect(fade(0f to tint, 1f to tint.copy(alpha = 0f)), Offset(0f, top), area)
    }
}

/** The shader's weights, as the deviation of a blur. */
private const val SIGMA = 0.35f
