package android.graphics

import org.jetbrains.skia.ClipMode
import org.jetbrains.skia.RRect

class Canvas internal constructor(internal val skia: org.jetbrains.skia.Canvas, val width: Int = 0, val height: Int = 0) {
    constructor(bitmap: Bitmap) : this(org.jetbrains.skia.Canvas(bitmap.skia), bitmap.width, bitmap.height)

    fun save(): Int = skia.save()
    fun saveLayerAlpha(bounds: RectF?, alpha: Int): Int { val p = org.jetbrains.skia.Paint().also { it.color = alpha shl 24 }; return if (bounds == null) skia.saveLayer(null, p) else skia.saveLayer(bounds.skia, p) }
    fun saveLayer(bounds: RectF?, paint: Paint?): Int = skia.saveLayer(bounds?.skia, paint?.skia)
    fun restore() { skia.restore() }
    fun restoreToCount(count: Int) { skia.restoreToCount(count) }
    fun translate(x: Float, y: Float) { skia.translate(x, y) }
    fun scale(x: Float, y: Float) { skia.scale(x, y) }
    fun scale(x: Float, y: Float, px: Float, py: Float) { skia.translate(px, py); skia.scale(x, y); skia.translate(-px, -py) }
    fun rotate(degrees: Float) { skia.rotate(degrees) }
    fun rotate(degrees: Float, x: Float, y: Float) { skia.rotate(degrees, x, y) }
    fun concat(matrix: Matrix) { skia.concat(matrix.m) }
    fun clipPath(path: Path): Boolean { skia.clipPath(path.skia, ClipMode.INTERSECT, true); return true }
    fun clipRect(l: Float, t: Float, r: Float, b: Float): Boolean { skia.clipRect(org.jetbrains.skia.Rect(l, t, r, b)); return true }
    fun clipRect(r: RectF) = clipRect(r.left, r.top, r.right, r.bottom)

    fun drawColor(color: Int) { skia.drawPaint(org.jetbrains.skia.Paint().also { it.color = color }) }
    fun drawColor(color: Int, mode: PorterDuff.Mode) { skia.drawPaint(org.jetbrains.skia.Paint().also { it.color = color; it.blendMode = mode.skia }) }
    fun drawPaint(paint: Paint) { skia.drawPaint(paint.skia) }
    fun drawRect(l: Float, t: Float, r: Float, b: Float, paint: Paint) { skia.drawRect(org.jetbrains.skia.Rect(minOf(l, r), minOf(t, b), maxOf(l, r), maxOf(t, b)), paint.skia) }
    fun drawRect(r: RectF, paint: Paint) = drawRect(r.left, r.top, r.right, r.bottom, paint)
    fun drawRect(r: Rect, paint: Paint) = drawRect(RectF(r), paint)
    fun drawRoundRect(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, paint: Paint) { skia.drawRRect(RRect.makeXYWH(l, t, r - l, b - t, rx, ry), paint.skia) }
    fun drawRoundRect(r: RectF, rx: Float, ry: Float, paint: Paint) = drawRoundRect(r.left, r.top, r.right, r.bottom, rx, ry, paint)
    fun drawOval(l: Float, t: Float, r: Float, b: Float, paint: Paint) { skia.drawOval(org.jetbrains.skia.Rect(l, t, r, b), paint.skia) }
    fun drawOval(r: RectF, paint: Paint) = drawOval(r.left, r.top, r.right, r.bottom, paint)
    fun drawCircle(x: Float, y: Float, radius: Float, paint: Paint) { if (radius > 0) skia.drawCircle(x, y, radius, paint.skia) }
    fun drawArc(r: RectF, start: Float, sweep: Float, center: Boolean, paint: Paint) { skia.drawArc(r.left, r.top, r.right, r.bottom, start, sweep, center, paint.skia) }
    fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, paint: Paint) { skia.drawLine(x0, y0, x1, y1, paint.skia) }
    fun drawPath(path: Path, paint: Paint) { skia.drawPath(path.skia, paint.skia) }

    fun drawBitmap(bitmap: Bitmap, x: Float, y: Float, paint: Paint?) = drawBitmap(bitmap, null, RectF(x, y, x + bitmap.width, y + bitmap.height), paint)
    fun drawBitmap(bitmap: Bitmap, matrix: Matrix, paint: Paint?) { skia.save(); skia.concat(matrix.m); drawBitmap(bitmap, 0f, 0f, paint); skia.restore() }
    fun drawBitmap(bitmap: Bitmap, from: Rect?, to: Rect, paint: Paint?) = drawBitmap(bitmap, from, RectF(to), paint)
    fun drawBitmap(bitmap: Bitmap, from: Rect?, to: RectF, paint: Paint?) {
        val part = from?.let { RectF(it).skia } ?: org.jetbrains.skia.Rect.makeWH(bitmap.width.toFloat(), bitmap.height.toFloat())
        skia.drawImageRect(bitmap.image(), part, to.skia, paint?.sampling ?: org.jetbrains.skia.SamplingMode.DEFAULT, paint?.skia, true)
    }

    fun drawText(text: String, x: Float, y: Float, paint: Paint) {
        val font = paint.font; val p = paint.skia
        var at = when (paint.textAlign) { Paint.Align.LEFT -> x; Paint.Align.CENTER -> x - paint.measureText(text) / 2; Paint.Align.RIGHT -> x - paint.measureText(text) }
        if (paint.letterSpacing == 0f) { skia.drawString(text, at, y, font, p); return }
        val gap = paint.letterSpacing * paint.textSize
        for (piece in pieces(text)) { skia.drawString(piece, at + gap / 2, y, font, p); at += font.measureTextWidth(piece) + gap * piece.length }
    }

    /** One letter at a time, each turned to follow the line. */
    fun drawTextOnPath(text: String, path: Path, along: Float, off: Float, paint: Paint) {
        val font = paint.font; val p = paint.skia; val measure = org.jetbrains.skia.PathMeasure(path.skia, false)
        val gap = paint.letterSpacing * paint.textSize
        var at = along + when (paint.textAlign) { Paint.Align.LEFT -> 0f; Paint.Align.CENTER -> (measure.length - paint.measureText(text)) / 2; Paint.Align.RIGHT -> measure.length - paint.measureText(text) }
        for (piece in pieces(text)) {
            val wide = font.measureTextWidth(piece); val middle = at + (wide + gap) / 2
            val place = measure.getPosition(middle); val way = measure.getTangent(middle)
            if (place != null && way != null) {
                skia.save(); skia.translate(place.x, place.y); skia.rotate((kotlin.math.atan2(way.y, way.x) * 180 / kotlin.math.PI).toFloat())
                skia.drawString(piece, -wide / 2, off, font, p); skia.restore()
            }
            at += wide + gap * piece.length
        }
    }
    private fun pieces(text: String): List<String> { val out = ArrayList<String>(); var i = 0; while (i < text.length) { val n = if (text[i].isHighSurrogate() && i + 1 < text.length) 2 else 1; out += text.substring(i, i + n); i += n }; return out }
}
