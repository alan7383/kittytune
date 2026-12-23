package com.google.accompanist.drawablepainter

import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.androidCanvas
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter

private class DrawablePainter(private val drawable: Drawable) : Painter() {
    override val intrinsicSize get() = if (drawable.intrinsicWidth > 0) Size(drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat()) else Size.Unspecified
    override fun DrawScope.onDraw() { drawable.setBounds(0, 0, size.width.toInt(), size.height.toInt()); drawIntoCanvas { drawable.draw(it.androidCanvas) } }
}
@Composable
fun rememberDrawablePainter(drawable: Drawable?): Painter = remember(drawable) { drawable?.let(::DrawablePainter) ?: ColorPainter(androidx.compose.ui.graphics.Color.Transparent) }
