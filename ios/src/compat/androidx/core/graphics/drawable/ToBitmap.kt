package androidx.core.graphics.drawable

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

fun Drawable.toBitmap(width: Int = intrinsicWidth, height: Int = intrinsicHeight, config: Bitmap.Config? = null): Bitmap {
    if (this is BitmapDrawable) return if (width == bitmap.width && height == bitmap.height) bitmap else Bitmap.createScaledBitmap(bitmap, width, height, true)
    return Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1)).also { setBounds(0, 0, it.width, it.height); draw(Canvas(it)) }
}
