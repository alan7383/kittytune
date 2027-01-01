package com.alananasss.kittytune.ui.player

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import com.alananasss.kittytune.ui.modifiers.blurOf

/** The blurred stack of sleeves, painted a few dozen points wide: the blur hides everything finer. */
@Composable
internal fun FluidPicture(current: Bitmap?, previous: Bitmap?, seconds: () -> Float, fade: () -> Float, appear: () -> Float, seed: Int, extraBlur: Boolean) {
    val painter = remember { FluidPainter() }
    Spacer(Modifier.fillMaxSize().drawBehind {
        val now = current ?: return@drawBehind
        val whole = IntSize(size.width.toInt(), size.height.toInt())
        if (whole.width <= 0 || whole.height <= 0) return@drawBehind
        val picture = painter.at(whole, seconds(), fade(), seed, now, previous ?: now, extraBlur) ?: return@drawBehind
        drawImage(picture, dstSize = whole, alpha = appear(), filterQuality = FilterQuality.Medium)
    })
}

internal class FluidPainter {
    private val renderer = AgslFluidRenderer()
    private data class Moment(val whole: IntSize, val seconds: Float, val fade: Float, val current: Bitmap, val previous: Bitmap, val extraBlur: Boolean)
    private var last: Moment? = null
    private var made: ImageBitmap? = null

    /** Nothing is worked out twice: the screen is painted more often than this picture moves. */
    fun at(whole: IntSize, seconds: Float, fade: Float, seed: Int, current: Bitmap, previous: Bitmap, extraBlur: Boolean): ImageBitmap? {
        val asked = Moment(whole, seconds, fade, current, previous, extraBlur)
        if (asked == last) return made
        last = asked
        val width = whole.width.toFloat(); val height = whole.height.toFloat()
        made = blurOf(whole, fluidBlurSigma(width, height, extraBlur)) { canvas, shrink, room, _, _ ->
            // The picture goes on past the edges, as the blur needs.
            canvas.translate(room, room); canvas.scale(1 / shrink, 1 / shrink)
            renderer.render(android.graphics.Canvas(canvas), width, height, seconds, seed, current, previous, fade, extraBlur, room * shrink)
        }
        return made
    }
}
