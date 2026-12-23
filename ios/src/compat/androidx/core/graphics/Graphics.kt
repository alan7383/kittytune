package androidx.core.graphics

import android.graphics.Bitmap
import android.graphics.Color

fun Bitmap.scale(width: Int, height: Int, filter: Boolean = true): Bitmap = Bitmap.createScaledBitmap(this, width, height, filter)

object ColorUtils {
    fun setAlphaComponent(color: Int, alpha: Int) = (color and 0xffffff) or (alpha shl 24)
    fun blendARGB(a: Int, b: Int, ratio: Float): Int {
        fun mix(x: Int, y: Int) = (x * (1 - ratio) + y * ratio).toInt()
        return Color.argb(mix(Color.alpha(a), Color.alpha(b)), mix(Color.red(a), Color.red(b)), mix(Color.green(a), Color.green(b)), mix(Color.blue(a), Color.blue(b)))
    }
    fun colorToHSL(color: Int, hsl: FloatArray) {
        val r = Color.red(color) / 255f; val g = Color.green(color) / 255f; val b = Color.blue(color) / 255f
        val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = max - min
        hsl[2] = (max + min) / 2
        hsl[1] = if (d == 0f) 0f else d / (1 - kotlin.math.abs(2 * hsl[2] - 1))
        val h = if (d == 0f) 0f else when (max) { r -> ((g - b) / d) % 6; g -> (b - r) / d + 2; else -> (r - g) / d + 4 } * 60
        hsl[0] = if (h < 0) h + 360 else h
    }
    fun HSLToColor(hsl: FloatArray): Int { val l = hsl[2]; val v = l + hsl[1] * minOf(l, 1 - l); return Color.HSVToColor(floatArrayOf(hsl[0], if (v == 0f) 0f else 2 * (1 - l / v), v)) }
    fun calculateLuminance(color: Int): Double {
        fun line(c: Int) = (c / 255.0).let { if (it <= 0.04045) it / 12.92 else kotlin.math.exp(2.4 * kotlin.math.ln((it + 0.055) / 1.055)) }
        return 0.2126 * line(Color.red(color)) + 0.7152 * line(Color.green(color)) + 0.0722 * line(Color.blue(color))
    }
    fun calculateContrast(a: Int, b: Int): Double { val x = calculateLuminance(a) + 0.05; val y = calculateLuminance(b) + 0.05; return maxOf(x, y) / minOf(x, y) }
}
