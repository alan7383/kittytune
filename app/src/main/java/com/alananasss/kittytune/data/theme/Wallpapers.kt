package com.alananasss.kittytune.data.theme

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.scale
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.roundToInt

/** A wallpaper ready to draw, with the brightness of its extremes, which decide how see-through pages may get. */
class Wallpaper(val image: ImageBitmap, val darkest: Color, val brightest: Color)

/** The images behind the app: imported once, shrunk and re-encoded, then named after their content. */
object Wallpapers {
    private fun dir(context: Context): File = File(context.filesDir, "wallpapers").apply { mkdirs() }

    /** Wider than this is only memory: the image sits behind the pages. */
    private const val MAX_SIDE = 2048

    /** A blurred image has no detail left to lose, so it is kept much smaller. */
    private const val MAX_BLURRED_SIDE = 720

    fun file(context: Context, name: String?): File? {
        if (name == null || name != File(name).name) return null
        return File(dir(context), name).takeIf { it.isFile }
    }

    /** Stores [source], a `Uri` or the bytes of an image, as a wallpaper. Null when it is not an image. */
    suspend fun import(context: Context, source: Any): String? {
        // Through Coil, which turns a photo the way it was taken and opens whatever the device can.
        val bitmap = decode(context, source, MAX_SIDE) ?: return null
        val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(jpeg).take(10).joinToString("") { b -> "%02x".format(b) }
        val target = File(dir(context), "$hash.jpg")
        if (!target.isFile) target.writeBytes(jpeg)
        return target.name
    }

    /** Removes the images no longer in use. Saved themes carry their own copy, so only those in [keep] matter. */
    fun prune(context: Context, vararg keep: String?) {
        dir(context).listFiles()?.forEach { if (it.isFile && it.name !in keep) it.delete() }
    }

    /** [source] decoded, shrunk to [maxSide] and blurred by [blur] percent. */
    suspend fun load(context: Context, source: Any, blur: Int, maxSide: Int = MAX_SIDE): Wallpaper? {
        val decoded = decode(context, source, if (blur > 0) minOf(maxSide, MAX_BLURRED_SIDE) else maxSide) ?: return null
        val small = decoded.scale(maxOf(1, decoded.width * 48 / maxOf(decoded.width, decoded.height)), maxOf(1, decoded.height * 48 / maxOf(decoded.width, decoded.height)))
        val (darkest, brightest) = extremes(small.pixels())
        val ready = if (blur > 0) decoded.blurred(blur) else decoded
        // Kept by the graphics chip alone rather than once there and once in memory.
        return Wallpaper((ready.copy(Bitmap.Config.HARDWARE, false) ?: ready).asImageBitmap(), darkest, brightest)
    }

    /** The colour to build a palette from so that the app matches the image. */
    suspend fun seedOf(context: Context, file: File): Int? {
        val palette = Palette.from(decode(context, file, 256) ?: return null).generate()
        return (palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.darkVibrantSwatch ?: palette.mutedSwatch ?: palette.dominantSwatch)?.rgb
    }

    private suspend fun decode(context: Context, source: Any, maxSide: Int): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(source)
            .size(maxSide)
            .scale(Scale.FIT)
            // Inexact only means that a small image is not blown up.
            .precision(Precision.INEXACT)
            .allowHardware(false)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            .build()
        return context.imageLoader.execute(request).drawable?.toBitmap()
    }

    private fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    private fun Bitmap.blurred(percent: Int): Bitmap {
        // Proportional to the image, so the same setting looks the same whatever its size.
        val radius = (minOf(width, height) * 0.05f * percent / 100f).roundToInt().coerceAtLeast(1)
        val pixels = boxBlur(pixels(), width, height, radius)
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    /** The 5th and 95th percentile by brightness: a lone white pixel should not decide for the whole screen. */
    internal fun extremes(pixels: IntArray): Pair<Color, Color> {
        fun brightness(argb: Int) = ((argb shr 16) and 0xFF) * 299 + ((argb shr 8) and 0xFF) * 587 + (argb and 0xFF) * 114
        val sorted = pixels.sortedBy(::brightness)
        fun at(share: Float) = Color(sorted[((sorted.size - 1) * share).toInt()] or 0xFF000000.toInt())
        return at(0.05f) to at(0.95f)
    }

    /** Three box blurs in each direction, which the eye cannot tell from a Gaussian one. Opaque images only. */
    internal fun boxBlur(source: IntArray, width: Int, height: Int, radius: Int): IntArray {
        var from = source.copyOf()
        var to = IntArray(source.size)
        repeat(3) {
            blurLines(from, to, lines = height, length = width, lineStep = width, step = 1, radius = radius)
            blurLines(to, from, lines = width, length = height, lineStep = 1, step = width, radius = radius)
        }
        return from
    }

    private fun blurLines(from: IntArray, to: IntArray, lines: Int, length: Int, lineStep: Int, step: Int, radius: Int) {
        val window = radius * 2 + 1
        for (line in 0 until lines) {
            val start = line * lineStep
            fun at(i: Int) = from[start + i.coerceIn(0, length - 1) * step]
            var r = 0; var g = 0; var b = 0
            for (i in -radius..radius) { val p = at(i); r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF }
            for (i in 0 until length) {
                to[start + i * step] = (0xFF shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
                val gone = at(i - radius)
                val next = at(i + radius + 1)
                r += ((next shr 16) and 0xFF) - ((gone shr 16) and 0xFF)
                g += ((next shr 8) and 0xFF) - ((gone shr 8) and 0xFF)
                b += (next and 0xFF) - (gone and 0xFF)
            }
        }
    }
}
