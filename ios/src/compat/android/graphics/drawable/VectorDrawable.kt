package android.graphics.drawable

import androidx.compose.ui.graphics.skiaPaint
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asSkiaPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.*
import org.jetbrains.skia.Matrix33

/** One of Android's vectors drawn on a canvas, outside of any screen. */
class VectorDrawable internal constructor(private val image: ImageVector) : Drawable() {
    override val intrinsicWidth get() = (image.defaultWidth.value * platform.UIKit.UIScreen.mainScreen.scale).toInt()
    override val intrinsicHeight get() = (image.defaultHeight.value * platform.UIKit.UIScreen.mainScreen.scale).toInt()
    override fun draw(canvas: Canvas) {
        val c = canvas.skia
        if (colorFilter != null || alpha < 255) c.saveLayer(null, Paint().also { it.colorFilter = colorFilter; it.alpha = alpha }.skia) else c.save()
        c.translate(bounds.left.toFloat(), bounds.top.toFloat()); c.scale(bounds.width() / image.viewportWidth, bounds.height() / image.viewportHeight)
        group(c, image.root); c.restore()
    }
    private fun group(c: org.jetbrains.skia.Canvas, g: VectorGroup) {
        c.save()
        c.concat(Matrix33.makeTranslate(g.translationX + g.pivotX, g.translationY + g.pivotY).makeConcat(Matrix33.makeRotate(g.rotation)).makeConcat(Matrix33.makeScale(g.scaleX, g.scaleY)).makeConcat(Matrix33.makeTranslate(-g.pivotX, -g.pivotY)))
        if (g.clipPathData.isNotEmpty()) c.clipPath(PathParser().addPathNodes(g.clipPathData).toPath().asSkiaPath())
        for (node in g) when (node) { is VectorGroup -> group(c, node); is VectorPath -> path(c, node) }
        c.restore()
    }
    private fun path(c: org.jetbrains.skia.Canvas, p: VectorPath) {
        val shape = PathParser().addPathNodes(p.pathData).toPath().also { it.fillType = if (p.pathFillType == PathFillType.EvenOdd) PathFillType.EvenOdd else PathFillType.NonZero }.asSkiaPath()
        fun paint(brush: androidx.compose.ui.graphics.Brush?, alpha: Float) = brush?.let { b ->
            val made = org.jetbrains.skia.Paint().also { it.isAntiAlias = true }
            when (b) { is SolidColor -> made.color = b.value.copy(alpha = b.value.alpha * alpha).toArgb()
                is androidx.compose.ui.graphics.ShaderBrush -> { made.shader = androidx.compose.ui.graphics.Paint().also { it.shader = b.createShader(androidx.compose.ui.geometry.Size(image.viewportWidth, image.viewportHeight)) }.skiaPaint.shader; made.setAlphaf(alpha) } }
            made
        }
        paint(p.fill, p.fillAlpha)?.let { c.drawPath(shape, it) }
        paint(p.stroke, p.strokeAlpha)?.takeIf { p.strokeLineWidth > 0 }?.let { it.mode = org.jetbrains.skia.PaintMode.STROKE; it.strokeWidth = p.strokeLineWidth; c.drawPath(shape, it) }
    }
}
class AdaptiveIconDrawable private constructor() : Drawable() { override fun draw(canvas: Canvas) = Unit }

internal fun drawableOf(id: Int): Drawable? = if (id < 0x20000) null else if (androidx.compose.ui.res.drawableFile(id).extension == "xml") VectorDrawable(androidx.compose.ui.res.vector(id))
    else android.graphics.BitmapFactory.decodeFile(androidx.compose.ui.res.drawableFile(id).path)?.let { BitmapDrawable(null, it) }
