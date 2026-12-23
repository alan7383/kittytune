package android.graphics.drawable

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect

abstract class Drawable {
    var bounds = Rect()
    var colorFilter: android.graphics.ColorFilter? = null
    var alpha = 255
    fun mutate() = this
    fun setTint(color: Int) { colorFilter = android.graphics.PorterDuffColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN) }
    open val intrinsicWidth: Int get() = -1
    open val intrinsicHeight: Int get() = -1
    fun setBounds(l: Int, t: Int, r: Int, b: Int) { bounds = Rect(l, t, r, b) }
    abstract fun draw(canvas: Canvas)
}
class BitmapDrawable(resources: Resources?, val bitmap: Bitmap) : Drawable() {
    override val intrinsicWidth get() = bitmap.width
    override val intrinsicHeight get() = bitmap.height
    override fun draw(canvas: Canvas) = canvas.drawBitmap(bitmap, null, bounds, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).also { it.colorFilter = colorFilter; it.alpha = alpha })
}
class ColorDrawable(val color: Int) : Drawable() { override fun draw(canvas: Canvas) = canvas.drawRect(bounds, android.graphics.Paint().also { it.color = color }) }
