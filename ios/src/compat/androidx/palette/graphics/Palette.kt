package androidx.palette.graphics

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.sqrt

/** AndroidX's palette: colours by median cut, then the best match for each of its six profiles. */
class Palette private constructor(val swatches: List<Swatch>) {
    class Swatch(val rgb: Int, val population: Int) {
        /** Hue in degrees, saturation, lightness. */
        val hsl: FloatArray = hslOf(rgb)
        val titleTextColor: Int get() = if (hsl[2] > 0.55f) -0x34000000 else -1
        val bodyTextColor: Int get() = titleTextColor
    }

    private class Target(val s: Triple<Float, Float, Float>, val l: Triple<Float, Float, Float>)

    val dominantSwatch: Swatch? = swatches.maxByOrNull { it.population }
    private val used = HashSet<Int>()
    val lightVibrantSwatch = pick(LIGHT_VIBRANT)
    val vibrantSwatch = pick(VIBRANT)
    val darkVibrantSwatch = pick(DARK_VIBRANT)
    val lightMutedSwatch = pick(LIGHT_MUTED)
    val mutedSwatch = pick(MUTED)
    val darkMutedSwatch = pick(DARK_MUTED)
    fun getDominantColor(fallback: Int) = dominantSwatch?.rgb ?: fallback
    fun getVibrantColor(fallback: Int) = vibrantSwatch?.rgb ?: fallback
    fun getMutedColor(fallback: Int) = mutedSwatch?.rgb ?: fallback
    fun getDarkVibrantColor(fallback: Int) = darkVibrantSwatch?.rgb ?: fallback
    fun getLightVibrantColor(fallback: Int) = lightVibrantSwatch?.rgb ?: fallback
    fun getDarkMutedColor(fallback: Int) = darkMutedSwatch?.rgb ?: fallback
    fun getLightMutedColor(fallback: Int) = lightMutedSwatch?.rgb ?: fallback

    private fun pick(t: Target): Swatch? {
        val most = dominantSwatch?.population ?: return null
        return swatches.filter { it.hsl[1] in t.s.first..t.s.third && it.hsl[2] in t.l.first..t.l.third && it.rgb !in used }
            .maxByOrNull { 0.24f * (1 - abs(it.hsl[1] - t.s.second)) + 0.52f * (1 - abs(it.hsl[2] - t.l.second)) + 0.24f * it.population / most }?.also { used += it.rgb }
    }

    class Builder(private val bitmap: Bitmap) {
        private var limit = 16
        private var area = 112 * 112
        private var filter = true
        fun maximumColorCount(n: Int) = apply { limit = n }
        fun resizeBitmapArea(n: Int) = apply { area = n }
        fun clearFilters() = apply { filter = false }

        fun generate(): Palette {
            val size = bitmap.width * bitmap.height
            val small = if (area in 1 until size) sqrt(area.toDouble() / size).let { Bitmap.createScaledBitmap(bitmap, (bitmap.width * it).toInt().coerceAtLeast(1), (bitmap.height * it).toInt().coerceAtLeast(1), false) } else bitmap
            val pixels = IntArray(small.width * small.height).also { small.getPixels(it, 0, small.width, 0, 0, small.width, small.height) }
            // Five bits a channel, like AndroidX, so that close shades count together.
            val counts = HashMap<Int, Int>()
            for (p in pixels) { val c = (p shr 19 and 31 shl 10) or (p shr 11 and 31 shl 5) or (p shr 3 and 31); counts[c] = (counts[c] ?: 0) + 1 }
            val colors = counts.keys.filter { !filter || allowed(hslOf(wide(it))) }
            if (colors.size <= limit) return Palette(colors.map { Swatch(wide(it), counts.getValue(it)) })
            val boxes = arrayListOf(colors)
            while (boxes.size < limit) {
                val box = boxes.filter { it.size > 1 }.maxByOrNull { b -> CHANNELS.fold(1) { v, c -> v * (span(b, c) + 1) } } ?: break
                val channel = CHANNELS.maxBy { span(box, it) }
                val sorted = box.sortedBy { it shr channel and 31 }; val half = sorted.sumOf { counts.getValue(it) } / 2
                var sum = 0; var cut = 0
                while (cut < sorted.size - 1) { sum += counts.getValue(sorted[cut]); if (sum >= half) break; cut++ }
                cut = cut.coerceAtMost(sorted.size - 2)
                boxes.remove(box); boxes += sorted.subList(0, cut + 1); boxes += sorted.subList(cut + 1, sorted.size)
            }
            return Palette(boxes.map { b ->
                val n = b.sumOf { counts.getValue(it) }
                fun mean(c: Int) = (b.sumOf { (it shr c and 31) * counts.getValue(it) } + n / 2) / n
                Swatch(wide((mean(10) shl 10) or (mean(5) shl 5) or mean(0)), n)
            }.filter { !filter || allowed(it.hsl) })
        }
        private fun span(box: List<Int>, c: Int) = box.maxOf { it shr c and 31 } - box.minOf { it shr c and 31 }
    }

    companion object {
        private val CHANNELS = listOf(10, 5, 0)
        private val STRONG = Triple(0.35f, 1f, 1f)
        private val SOFT = Triple(0f, 0.3f, 0.4f)
        private val LIGHT = Triple(0.55f, 0.74f, 1f)
        private val NORMAL = Triple(0.3f, 0.5f, 0.7f)
        private val DARK = Triple(0f, 0.26f, 0.45f)
        private val LIGHT_VIBRANT = Target(STRONG, LIGHT)
        private val VIBRANT = Target(STRONG, NORMAL)
        private val DARK_VIBRANT = Target(STRONG, DARK)
        private val LIGHT_MUTED = Target(SOFT, LIGHT)
        private val MUTED = Target(SOFT, NORMAL)
        private val DARK_MUTED = Target(SOFT, DARK)
        fun from(bitmap: Bitmap) = Builder(bitmap)
        /** Near black, near white, and the red of skin and the I line are left out. */
        private fun allowed(hsl: FloatArray) = hsl[2] < 0.95f && hsl[2] > 0.05f && !(hsl[0] in 10f..37f && hsl[1] <= 0.82f)
        private fun wide(c: Int): Int = android.graphics.Color.rgb((c shr 10 and 31) * 255 / 31, (c shr 5 and 31) * 255 / 31, (c and 31) * 255 / 31)
        private fun hslOf(c: Int): FloatArray {
            val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f
            val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = max - min; val l = (max + min) / 2
            if (d == 0f) return floatArrayOf(0f, 0f, l)
            val h = (when (max) { r -> ((g - b) / d) % 6; g -> (b - r) / d + 2; else -> (r - g) / d + 4 }) * 60
            return floatArrayOf(if (h < 0) h + 360 else h, d / (1 - abs(2 * l - 1)), l)
        }
    }
}
