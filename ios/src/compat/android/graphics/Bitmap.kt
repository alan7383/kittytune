package android.graphics

import java.io.InputStream
import java.io.OutputStream
import okhttp3.toByteArray
import okhttp3.toNSData
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.MipmapMode

/** Android's bitmap over the one Compose draws with. Pixels go in and out as 0xAARRGGBB, not premultiplied. */
class Bitmap internal constructor(val skia: org.jetbrains.skia.Bitmap) {
    enum class Config { ARGB_8888, ALPHA_8, HARDWARE }
    enum class CompressFormat { JPEG, PNG, WEBP }

    val width get() = skia.width
    val height get() = skia.height
    val config: Config? = Config.ARGB_8888
    var isRecycled = false
        private set
    fun hasAlpha() = skia.alphaType != org.jetbrains.skia.ColorAlphaType.OPAQUE
    val byteCount get() = width * height * 4
    fun recycle() { if (!isRecycled) { isRecycled = true; skia.close() } }

    fun getPixel(x: Int, y: Int): Int = skia.getColor(x, y)
    fun getPixels(pixels: IntArray, offset: Int, stride: Int, x: Int, y: Int, width: Int, height: Int) {
        val raw = skia.readPixels(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL), width * 4, x, y) ?: error("Unreadable bitmap")
        for (row in 0 until height) for (column in 0 until width) {
            val at = (row * width + column) * 4
            pixels[offset + row * stride + column] = (raw[at + 3].toInt() shl 24) or (raw[at + 2].toInt() and 0xff shl 16) or (raw[at + 1].toInt() and 0xff shl 8) or (raw[at].toInt() and 0xff)
        }
    }
    fun setPixels(pixels: IntArray, offset: Int, stride: Int, x: Int, y: Int, width: Int, height: Int) {
        val raw = ByteArray(width * height * 4)
        for (row in 0 until height) for (column in 0 until width) { val p = pixels[offset + row * stride + column]; val at = (row * width + column) * 4; for (k in 0..3) raw[at + k] = (p shr (8 * k)).toByte() }
        val part = org.jetbrains.skia.Bitmap().apply { installPixels(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL), raw, width * 4) }
        org.jetbrains.skia.Canvas(skia).drawImage(Image.makeFromBitmap(part), x.toFloat(), y.toFloat(), Paint().apply { blendMode = org.jetbrains.skia.BlendMode.SRC })
    }
    fun eraseColor(color: Int) = skia.erase(color)
    fun copy(config: Config?, mutable: Boolean): Bitmap = Bitmap(blank(width, height)).also { org.jetbrains.skia.Canvas(it.skia).drawImage(image(), 0f, 0f) }

    fun compress(format: CompressFormat, quality: Int, out: OutputStream): Boolean {
        val kind = when (format) { CompressFormat.JPEG -> EncodedImageFormat.JPEG; CompressFormat.PNG -> EncodedImageFormat.PNG; CompressFormat.WEBP -> EncodedImageFormat.WEBP }
        out.write((image().encodeToData(kind, quality) ?: return false).bytes)
        return true
    }
    internal fun image(): Image = Image.makeFromBitmap(skia)

    companion object {
        private fun blank(w: Int, h: Int) = org.jetbrains.skia.Bitmap().apply { check(allocPixels(ImageInfo.makeN32Premul(w, h))) { "No memory for a $w x $h bitmap" }; erase(0) }
        fun createBitmap(width: Int, height: Int, config: Config = Config.ARGB_8888): Bitmap { require(width > 0 && height > 0) { "width and height must be > 0" }; return Bitmap(blank(width, height)) }
        fun createBitmap(pixels: IntArray, width: Int, height: Int, config: Config): Bitmap = createBitmap(width, height, config).also { it.setPixels(pixels, 0, width, 0, 0, width, height) }
        fun createBitmap(source: Bitmap, x: Int, y: Int, width: Int, height: Int): Bitmap = createBitmap(width, height).also { org.jetbrains.skia.Canvas(it.skia).drawImage(source.image(), -x.toFloat(), -y.toFloat()) }
        fun createBitmap(source: Bitmap, x: Int, y: Int, width: Int, height: Int, matrix: Matrix?, filter: Boolean): Bitmap {
            val cut = createBitmap(source, x, y, width, height); val m = matrix ?: return cut
            val area = RectF(0f, 0f, width.toFloat(), height.toFloat()); m.mapRect(area)
            return createBitmap(kotlin.math.round(area.width()).toInt().coerceAtLeast(1), kotlin.math.round(area.height()).toInt().coerceAtLeast(1)).also {
                org.jetbrains.skia.Canvas(it.skia).run { translate(-area.left, -area.top); concat(m.m); drawImageRect(cut.image(), Rect.makeWH(width.toFloat(), height.toFloat()), Rect.makeWH(width.toFloat(), height.toFloat()), if (filter) SamplingMode.LINEAR else SamplingMode.DEFAULT, null, true) }
            }
        }
        fun createScaledBitmap(source: Bitmap, width: Int, height: Int, filter: Boolean): Bitmap = createBitmap(width, height).also {
            org.jetbrains.skia.Canvas(it.skia).drawImageRect(source.image(), Rect.makeWH(source.width.toFloat(), source.height.toFloat()), Rect.makeWH(width.toFloat(), height.toFloat()),
                if (filter) FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR) else SamplingMode.DEFAULT, null, true)
        }
        internal fun of(image: Image) = Bitmap(blank(image.width, image.height)).also { org.jetbrains.skia.Canvas(it.skia).drawImage(image, 0f, 0f) }
    }
}

object BitmapFactory {
    class Options {
        var inJustDecodeBounds = false
        var inSampleSize = 1
        var inPreferredConfig: Bitmap.Config? = null
        var inMutable = false
        var outWidth = -1
        var outHeight = -1
        var outMimeType: String? = null
    }
    fun decodeFile(path: String, options: Options? = null): Bitmap? = java.io.File(path).takeIf { it.isFile }?.let { decode(it.readBytes(), options) }
    fun decodeResource(resources: android.content.res.Resources, id: Int): Bitmap = decode(androidx.compose.ui.res.drawableFile(id).readBytes(), null) ?: throw IllegalArgumentException("Not a picture: $id")
    fun decodeStream(input: InputStream?): Bitmap? = input?.let { decode(it.readBytes(), null) }
    fun decodeStream(input: InputStream?, padding: Any?, options: Options?): Bitmap? = input?.let { decode(it.readBytes(), options) }
    fun decodeByteArray(data: ByteArray, offset: Int, length: Int, options: Options? = null): Bitmap? = decode(data.copyOfRange(offset, offset + length), options)

    private fun decode(data: ByteArray, options: Options?): Bitmap? {
        // Skia has no HEIC reader; the system does.
        val image = runCatching { Image.makeFromEncoded(data) }.getOrNull() ?: runCatching { Image.makeFromEncoded(viaSystem(data) ?: return null) }.getOrNull() ?: return null
        options?.let { it.outWidth = image.width; it.outHeight = image.height; if (it.inJustDecodeBounds) return null }
        val sample = options?.inSampleSize?.coerceAtLeast(1) ?: 1
        val full = Bitmap.of(image)
        return if (sample == 1) full else Bitmap.createScaledBitmap(full, (image.width / sample).coerceAtLeast(1), (image.height / sample).coerceAtLeast(1), true)
    }
    private fun viaSystem(data: ByteArray): ByteArray? = platform.UIKit.UIImage.imageWithData(data.toNSData())?.let { platform.UIKit.UIImagePNGRepresentation(it) }?.toByteArray()
}
