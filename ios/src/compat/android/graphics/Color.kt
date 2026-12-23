package android.graphics

import kotlin.math.abs
import kotlin.math.roundToInt

object Color {
    const val BLACK = -0x1000000
    const val WHITE = -1
    const val DKGRAY = 0xFF444444.toInt()
    const val TRANSPARENT = 0
    fun alpha(c: Int) = c ushr 24
    fun red(c: Int) = c shr 16 and 0xff
    fun green(c: Int) = c shr 8 and 0xff
    fun blue(c: Int) = c and 0xff
    fun rgb(r: Int, g: Int, b: Int) = argb(255, r, g, b)
    fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
    fun parseColor(text: String): Int {
        require(text.startsWith("#") && (text.length == 7 || text.length == 9)) { "Unknown color" }
        val n = text.drop(1).toLongOrNull(16) ?: throw IllegalArgumentException("Unknown color")
        return (if (text.length == 7) n or 0xff000000 else n).toInt()
    }
    fun colorToHSV(c: Int, hsv: FloatArray) = RGBToHSV(red(c), green(c), blue(c), hsv)
    fun RGBToHSV(r: Int, g: Int, b: Int, hsv: FloatArray) {
        val max = maxOf(r, g, b); val d = (max - minOf(r, g, b)).toFloat()
        hsv[2] = max / 255f; hsv[1] = if (max == 0) 0f else d / max
        val h = if (d == 0f) 0f else when (max) { r -> (g - b) / d; g -> 2 + (b - r) / d; else -> 4 + (r - g) / d } * 60
        hsv[0] = if (h < 0) h + 360 else h
    }
    fun HSVToColor(hsv: FloatArray) = HSVToColor(255, hsv)
    fun HSVToColor(alpha: Int, hsv: FloatArray): Int {
        val h = (if (hsv[0] < 0 || hsv[0] >= 360) 0f else hsv[0]) / 60; val s = hsv[1].coerceIn(0f, 1f); val v = hsv[2].coerceIn(0f, 1f)
        val c = v * s; val x = c * (1 - abs(h % 2 - 1)); val m = v - c
        val (r, g, b) = when (h.toInt()) { 0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x); 3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x) }
        return argb(alpha, ((r + m) * 255).roundToInt(), ((g + m) * 255).roundToInt(), ((b + m) * 255).roundToInt())
    }
}
