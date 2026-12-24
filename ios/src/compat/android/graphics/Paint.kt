package android.graphics

import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Data
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.FontVariation
import org.jetbrains.skia.Gradient
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode

object PorterDuff {
    enum class Mode(internal val skia: BlendMode) {
        CLEAR(BlendMode.CLEAR), SRC(BlendMode.SRC), DST(BlendMode.DST), SRC_OVER(BlendMode.SRC_OVER), DST_OVER(BlendMode.DST_OVER), SRC_IN(BlendMode.SRC_IN), DST_IN(BlendMode.DST_IN),
        SRC_OUT(BlendMode.SRC_OUT), DST_OUT(BlendMode.DST_OUT), SRC_ATOP(BlendMode.SRC_ATOP), DST_ATOP(BlendMode.DST_ATOP), XOR(BlendMode.XOR), ADD(BlendMode.PLUS), MULTIPLY(BlendMode.MODULATE), SCREEN(BlendMode.SCREEN), OVERLAY(BlendMode.OVERLAY)
    }
}
class PorterDuffXfermode(internal val mode: PorterDuff.Mode)

open class ColorFilter internal constructor(internal val skia: org.jetbrains.skia.ColorFilter)
class PorterDuffColorFilter(color: Int, mode: PorterDuff.Mode) : ColorFilter(org.jetbrains.skia.ColorFilter.makeBlend(color, mode.skia)!!)
class ColorMatrixColorFilter(matrix: ColorMatrix) : ColorFilter(org.jetbrains.skia.ColorFilter.makeMatrix(matrix.skia))

/** Android counts the last column in 0..255, Skia in 0..1. */
class ColorMatrix(val array: FloatArray = floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)) {
    fun setSaturation(s: Float) {
        val r = 0.213f * (1 - s); val g = 0.715f * (1 - s); val b = 0.072f * (1 - s)
        floatArrayOf(r + s, g, b, 0f, 0f, r, g + s, b, 0f, 0f, r, g, b + s, 0f, 0f, 0f, 0f, 0f, 1f, 0f).copyInto(array)
    }
    fun postConcat(o: ColorMatrix) {
        val a = o.array; val b = array.copyOf()
        for (row in 0..3) for (c in 0..4) array[row * 5 + c] = (0..3).sumOf { (a[row * 5 + it] * b[it * 5 + c]).toDouble() }.toFloat() + if (c == 4) a[row * 5 + 4] else 0f
    }
    internal val skia get() = FloatArray(20) { if (it % 5 == 4) array[it] / 255f else array[it] }.let { v -> org.jetbrains.skia.ColorMatrix(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11], v[12], v[13], v[14], v[15], v[16], v[17], v[18], v[19]) }
}

abstract class Shader {
    enum class TileMode(internal val skia: FilterTileMode) { CLAMP(FilterTileMode.CLAMP), REPEAT(FilterTileMode.REPEAT), MIRROR(FilterTileMode.MIRROR), DECAL(FilterTileMode.DECAL) }
    private var local: Matrix? = null
    fun setLocalMatrix(matrix: Matrix?) { local = matrix?.let { Matrix(it) } }
    internal abstract fun make(): org.jetbrains.skia.Shader
    internal val skia get() = make().let { s -> local?.let { s.makeWithLocalMatrix(it.m) } ?: s }
}
private fun gradient(colors: IntArray, stops: FloatArray?, tile: Shader.TileMode) = Gradient(Gradient.Colors(Array(colors.size) { org.jetbrains.skia.Color4f(colors[it]) }, stops, tile.skia))
class LinearGradient(private val x0: Float, private val y0: Float, private val x1: Float, private val y1: Float, private val colors: IntArray, private val stops: FloatArray?, private val tile: TileMode) : Shader() {
    constructor(x0: Float, y0: Float, x1: Float, y1: Float, from: Int, to: Int, tile: TileMode) : this(x0, y0, x1, y1, intArrayOf(from, to), null, tile)
    override fun make() = org.jetbrains.skia.Shader.makeLinearGradient(x0, y0, x1, y1, gradient(colors, stops, tile))
}
class RadialGradient(private val x: Float, private val y: Float, private val radius: Float, private val colors: IntArray, private val stops: FloatArray?, private val tile: TileMode) : Shader() {
    override fun make() = org.jetbrains.skia.Shader.makeRadialGradient(x, y, radius, gradient(colors, stops, tile))
}
class BitmapShader(private val bitmap: Bitmap, private val x: TileMode, private val y: TileMode) : Shader() {
    companion object { const val FILTER_MODE_DEFAULT = 0; const val FILTER_MODE_NEAREST = 1; const val FILTER_MODE_LINEAR = 2 }
    var filterMode = FILTER_MODE_LINEAR
    private val image by lazy { bitmap.image() }
    override fun make() = image.makeShader(x.skia, y.skia, if (filterMode == FILTER_MODE_NEAREST) SamplingMode.DEFAULT else SamplingMode.LINEAR, null)
}
/** AGSL is Skia's own shading language: the Android sources run as they are. */
/** Compiled effects by source: the app asks for the same few again each time a layer is updated, and compiling holds up the frame. */
private val effects = HashMap<String, RuntimeEffect>()
private fun effect(source: String) = synchronized(effects) { effects.getOrPut(source) { RuntimeEffect.makeForShader(source) } }

class RuntimeShader(source: String) : Shader() {
    internal val builder = RuntimeShaderBuilder(effect(source))
    fun setFloatUniform(name: String, a: Float) { builder.uniform(name, a) }
    fun setFloatUniform(name: String, a: Float, b: Float) { builder.uniform(name, a, b) }
    fun setFloatUniform(name: String, a: Float, b: Float, c: Float) { builder.uniform(name, a, b, c) }
    fun setFloatUniform(name: String, a: Float, b: Float, c: Float, d: Float) { builder.uniform(name, a, b, c, d) }
    fun setFloatUniform(name: String, values: FloatArray) { builder.uniform(name, values) }
    fun setIntUniform(name: String, a: Int) { builder.uniform(name, a) }
    fun setColorUniform(name: String, color: Int) { builder.uniform(name, Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f, Color.alpha(color) / 255f) }
    fun setInputShader(name: String, shader: Shader) { builder.child(name, shader.skia) }
    override fun make() = builder.makeShader()
}

class RenderEffect private constructor(internal val skia: ImageFilter) {
    companion object {
        fun createRuntimeShaderEffect(shader: RuntimeShader, content: String) = RenderEffect(ImageFilter.makeRuntimeShader(shader.builder, content, null))
        fun createBlurEffect(x: Float, y: Float, edge: Shader.TileMode) = RenderEffect(ImageFilter.makeBlur(x / 2, y / 2, edge.skia, null))
        fun createChainEffect(outer: RenderEffect, inner: RenderEffect) = RenderEffect(ImageFilter.makeCompose(outer.skia, inner.skia))
    }
}

class DashPathEffect(internal val intervals: FloatArray, internal val phase: Float)

class Typeface internal constructor(internal val skia: org.jetbrains.skia.Typeface) {
    companion object {
        const val NORMAL = 0; const val BOLD = 1; const val ITALIC = 2; const val BOLD_ITALIC = 3
        private fun named(name: String?, style: Int = NORMAL) = Typeface(FontMgr.default.legacyMakeTypeface(name.orEmpty(), when (style) { BOLD -> FontStyle.BOLD; ITALIC -> FontStyle.ITALIC; BOLD_ITALIC -> FontStyle.BOLD_ITALIC; else -> FontStyle.NORMAL })!!)
        val DEFAULT by lazy { named(".AppleSystemUIFont") }
        val DEFAULT_BOLD by lazy { named(".AppleSystemUIFont", BOLD) }
        val MONOSPACE by lazy { named("Menlo") }
        fun create(family: String?, style: Int) = when (family) { "cursive" -> named("Snell Roundhand", style); "monospace" -> named("Menlo", style); "serif" -> named("Times New Roman", style); else -> named(".AppleSystemUIFont", style) }
        fun create(from: Typeface?, style: Int) = from ?: DEFAULT
        fun createFromFile(file: java.io.File): Typeface? = FontMgr.default.makeFromData(Data.makeFromBytes(file.readBytes()))?.let { Typeface(it) }
    }
}

class Paint(flags: Int = 0) {
    enum class Style { FILL, STROKE, FILL_AND_STROKE }
    enum class Align { LEFT, CENTER, RIGHT }
    enum class Cap { BUTT, ROUND, SQUARE }
    enum class Join { MITER, ROUND, BEVEL }
    class FontMetrics { var top = 0f; var ascent = 0f; var descent = 0f; var bottom = 0f; var leading = 0f }

    constructor(from: Paint) : this() {
        isAntiAlias = from.isAntiAlias; isFilterBitmap = from.isFilterBitmap; color = from.color; style = from.style; strokeWidth = from.strokeWidth; strokeCap = from.strokeCap; strokeJoin = from.strokeJoin
        shader = from.shader; colorFilter = from.colorFilter; xfermode = from.xfermode; pathEffect = from.pathEffect; textSize = from.textSize; textAlign = from.textAlign; typeface = from.typeface; letterSpacing = from.letterSpacing; fontVariationSettings = from.fontVariationSettings
    }

    var isAntiAlias = flags and ANTI_ALIAS_FLAG != 0
    var isFilterBitmap = flags and FILTER_BITMAP_FLAG != 0
    var isDither = false
    var color = Color.BLACK
    var alpha: Int
        get() = Color.alpha(color)
        set(value) { color = (color and 0xffffff) or (value.coerceIn(0, 255) shl 24) }
    var style = Style.FILL
    var strokeWidth = 0f
    var strokeCap = Cap.BUTT
    var strokeJoin = Join.MITER
    var shader: Shader? = null
    var colorFilter: ColorFilter? = null
    var xfermode: PorterDuffXfermode? = null
    var pathEffect: DashPathEffect? = null
    var textSize = 12f
    var textAlign = Align.LEFT
    var typeface: Typeface? = null
    /** In ems, as on Android. */
    var letterSpacing = 0f
    var isFakeBoldText = false
    var isSubpixelText = true
    var fontVariationSettings: String? = null

    private var shadow: ImageFilter? = null
    fun setShadowLayer(radius: Float, dx: Float, dy: Float, color: Int) { shadow = if (radius <= 0) null else ImageFilter.makeDropShadow(dx, dy, radius / 2, radius / 2, color) }
    fun clearShadowLayer() { shadow = null }
    internal val skia get() = org.jetbrains.skia.Paint().also { p ->
        shadow?.let { p.imageFilter = it }
        p.isAntiAlias = isAntiAlias; p.color = color
        p.mode = when (style) { Style.FILL -> PaintMode.FILL; Style.STROKE -> PaintMode.STROKE; Style.FILL_AND_STROKE -> PaintMode.STROKE_AND_FILL }
        p.strokeWidth = strokeWidth
        p.strokeCap = when (strokeCap) { Cap.BUTT -> PaintStrokeCap.BUTT; Cap.ROUND -> PaintStrokeCap.ROUND; Cap.SQUARE -> PaintStrokeCap.SQUARE }
        p.strokeJoin = when (strokeJoin) { Join.MITER -> PaintStrokeJoin.MITER; Join.ROUND -> PaintStrokeJoin.ROUND; Join.BEVEL -> PaintStrokeJoin.BEVEL }
        shader?.let { p.shader = it.skia }; colorFilter?.let { p.colorFilter = it.skia }; xfermode?.let { p.blendMode = it.mode.skia }
        pathEffect?.let { p.pathEffect = org.jetbrains.skia.PathEffect.makeDash(it.intervals, it.phase) }
    }
    internal val sampling: SamplingMode get() = if (isFilterBitmap) SamplingMode.LINEAR else SamplingMode.DEFAULT

    internal val font: Font get() {
        val face = (typeface ?: Typeface.DEFAULT).skia
        val varied = fontVariationSettings?.split(',')?.mapNotNull { part -> Regex("'(\\w{4})'\\s+(-?[\\d.]+)").find(part)?.let { FontVariation(it.groupValues[1], it.groupValues[2].toFloat()) } }.orEmpty()
        return Font(if (varied.isEmpty()) face else face.makeClone(varied.toTypedArray()), textSize).also { it.isSubpixel = true; it.isEmboldened = isFakeBoldText }
    }
    fun measureText(text: String): Float = font.measureTextWidth(text) + letterSpacing * textSize * text.length
    val fontMetrics: FontMetrics get() = font.metrics.let { m -> FontMetrics().also { it.top = m.top; it.ascent = m.ascent; it.descent = m.descent; it.bottom = m.bottom; it.leading = m.leading } }
    fun ascent() = font.metrics.ascent
    fun descent() = font.metrics.descent
    fun getTextBounds(text: String, start: Int, end: Int, out: Rect) { val b = font.measureText(text.substring(start, end)); out.set(b.left.toInt(), b.top.toInt(), kotlin.math.ceil(b.right).toInt(), kotlin.math.ceil(b.bottom).toInt()) }

    companion object { const val ANTI_ALIAS_FLAG = 1; const val FILTER_BITMAP_FLAG = 2; const val DITHER_FLAG = 4; const val SUBPIXEL_TEXT_FLAG = 128 }
}
