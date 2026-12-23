package android.graphics

import kotlin.math.cos
import kotlin.math.sin
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.PathDirection
import org.jetbrains.skia.PathFillMode
import org.jetbrains.skia.RRect

class PointF(var x: Float = 0f, var y: Float = 0f)
class Point(var x: Int = 0, var y: Int = 0)

data class Rect(var left: Int = 0, var top: Int = 0, var right: Int = 0, var bottom: Int = 0) {
    fun width() = right - left
    fun height() = bottom - top
    fun centerX() = (left + right) / 2
    fun centerY() = (top + bottom) / 2
    fun set(l: Int, t: Int, r: Int, b: Int) { left = l; top = t; right = r; bottom = b }
}

data class RectF(var left: Float = 0f, var top: Float = 0f, var right: Float = 0f, var bottom: Float = 0f) {
    constructor(r: RectF) : this(r.left, r.top, r.right, r.bottom)
    constructor(r: Rect) : this(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat())
    fun width() = right - left
    fun height() = bottom - top
    fun centerX() = (left + right) / 2
    fun centerY() = (top + bottom) / 2
    val isEmpty get() = left >= right || top >= bottom
    fun set(l: Float, t: Float, r: Float, b: Float) { left = l; top = t; right = r; bottom = b }
    fun inset(dx: Float, dy: Float) { left += dx; top += dy; right -= dx; bottom -= dy }
    fun offset(dx: Float, dy: Float) { left += dx; right += dx; top += dy; bottom += dy }
    fun contains(x: Float, y: Float) = x >= left && x < right && y >= top && y < bottom
    internal val skia get() = org.jetbrains.skia.Rect(left, top, right, bottom)
}

class Matrix(from: Matrix? = null) {
    enum class ScaleToFit { FILL, START, CENTER, END }
    internal var m: Matrix33 = from?.m ?: Matrix33.IDENTITY

    fun reset() { m = Matrix33.IDENTITY }
    fun set(other: Matrix?) { m = other?.m ?: Matrix33.IDENTITY }
    private fun pre(o: Matrix33): Boolean { m = m.makeConcat(o); return true }
    private fun post(o: Matrix33): Boolean { m = o.makeConcat(m); return true }
    private fun turn(degrees: Float, x: Float, y: Float) = Matrix33.makeTranslate(x, y).makeConcat(Matrix33.makeRotate(degrees)).makeConcat(Matrix33.makeTranslate(-x, -y))
    private fun size(sx: Float, sy: Float, x: Float, y: Float) = Matrix33(sx, 0f, x - sx * x, 0f, sy, y - sy * y, 0f, 0f, 1f)
    fun setTranslate(x: Float, y: Float) { m = Matrix33.makeTranslate(x, y) }
    fun setScale(sx: Float, sy: Float, x: Float = 0f, y: Float = 0f) { m = size(sx, sy, x, y) }
    fun setRotate(degrees: Float, x: Float = 0f, y: Float = 0f) { m = turn(degrees, x, y) }
    fun preTranslate(x: Float, y: Float) = pre(Matrix33.makeTranslate(x, y))
    fun postTranslate(x: Float, y: Float) = post(Matrix33.makeTranslate(x, y))
    fun preScale(sx: Float, sy: Float, x: Float = 0f, y: Float = 0f) = pre(size(sx, sy, x, y))
    fun postScale(sx: Float, sy: Float, x: Float = 0f, y: Float = 0f) = post(size(sx, sy, x, y))
    fun preRotate(degrees: Float, x: Float = 0f, y: Float = 0f) = pre(turn(degrees, x, y))
    fun postRotate(degrees: Float, x: Float = 0f, y: Float = 0f) = post(turn(degrees, x, y))
    fun preConcat(other: Matrix?) = other?.let { pre(it.m) } ?: true
    fun postConcat(other: Matrix?) = other?.let { post(it.m) } ?: true
    fun setValues(v: FloatArray) { m = v.let { Matrix33(it[0], it[1], it[2], it[3], it[4], it[5], it[6], it[7], it[8]) } }
    fun getValues(v: FloatArray) { m.mat.copyInto(v) }

    fun setRectToRect(from: RectF, to: RectF, fit: ScaleToFit): Boolean {
        if (from.isEmpty) { reset(); return false }
        var sx = to.width() / from.width(); var sy = to.height() / from.height()
        var x = to.left - from.left * sx; var y = to.top - from.top * sy
        if (fit != ScaleToFit.FILL) {
            val s = minOf(sx, sy); val share = when (fit) { ScaleToFit.CENTER -> 0.5f; ScaleToFit.END -> 1f; else -> 0f }
            sx = s; sy = s
            x = to.left - from.left * s + (to.width() - from.width() * s) * share
            y = to.top - from.top * s + (to.height() - from.height() * s) * share
        }
        m = Matrix33(sx, 0f, x, 0f, sy, y, 0f, 0f, 1f)
        return true
    }
    fun mapRect(to: RectF, from: RectF = to): Boolean {
        val points = listOf(from.left to from.top, from.right to from.top, from.right to from.bottom, from.left to from.bottom).map { (x, y) -> map(x, y) }
        to.set(points.minOf { it.first }, points.minOf { it.second }, points.maxOf { it.first }, points.maxOf { it.second })
        return true
    }
    fun mapPoints(points: FloatArray) { for (i in 0 until points.size / 2) map(points[i * 2], points[i * 2 + 1]).let { points[i * 2] = it.first; points[i * 2 + 1] = it.second } }
    private fun map(x: Float, y: Float): Pair<Float, Float> = m.mat.let { v -> (v[0] * x + v[1] * y + v[2]) to (v[3] * x + v[4] * y + v[5]) }
}

class Path(from: Path? = null) {
    enum class Direction { CW, CCW }
    enum class FillType { WINDING, EVEN_ODD }
    private var b = org.jetbrains.skia.PathBuilder().also { p -> from?.let { p.addPath(it.skia) } }
    internal val skia: org.jetbrains.skia.Path get() = b.snapshot().also { it.fillMode = if (fillType == FillType.EVEN_ODD) PathFillMode.EVEN_ODD else PathFillMode.WINDING }
    var fillType = FillType.WINDING
    private fun turn(d: Direction) = if (d == Direction.CW) PathDirection.CLOCKWISE else PathDirection.COUNTER_CLOCKWISE

    fun reset() { b.reset() }
    fun rewind() { b.reset() }
    val isEmpty get() = skia.isEmpty
    fun moveTo(x: Float, y: Float) { b.moveTo(x, y) }
    fun lineTo(x: Float, y: Float) { b.lineTo(x, y) }
    fun quadTo(a: Float, c: Float, x: Float, y: Float) { b.quadTo(a, c, x, y) }
    fun cubicTo(a: Float, e: Float, c: Float, d: Float, x: Float, y: Float) { b.cubicTo(a, e, c, d, x, y) }
    fun close() { b.closePath() }
    fun addRect(r: RectF, d: Direction) { b.addRect(r.skia, turn(d)) }
    fun addOval(r: RectF, d: Direction) { b.addOval(r.skia, turn(d)) }
    fun addCircle(x: Float, y: Float, radius: Float, d: Direction) { b.addCircle(x, y, radius, turn(d)) }
    fun addRoundRect(r: RectF, rx: Float, ry: Float, d: Direction) { b.addRRect(RRect.makeXYWH(r.left, r.top, r.width(), r.height(), rx, ry), turn(d)) }
    fun addRoundRect(r: RectF, radii: FloatArray, d: Direction) { b.addRRect(RRect.makeComplexLTRB(r.left, r.top, r.right, r.bottom, radii), turn(d)) }
    fun addArc(r: RectF, start: Float, sweep: Float) { b.addArc(r.skia, start, sweep) }
    fun arcTo(r: RectF, start: Float, sweep: Float, forceMoveTo: Boolean = false) { b.arcTo(r.skia, start, sweep, forceMoveTo) }
    fun transform(matrix: Matrix) { b.transform(matrix.m) }
    fun computeBounds(out: RectF, exact: Boolean) { val r = skia.computeTightBounds(); out.set(r.left, r.top, r.right, r.bottom) }
}

class PathMeasure(path: Path, forceClosed: Boolean) {
    internal val skia = org.jetbrains.skia.PathMeasure(path.skia, forceClosed)
    val length: Float get() = skia.length
    fun getPosTan(distance: Float, position: FloatArray?, tangent: FloatArray?): Boolean {
        val at = skia.getPosition(distance.coerceIn(0f, length)) ?: return false; position?.let { it[0] = at.x; it[1] = at.y }
        tangent?.let { t -> skia.getTangent(distance.coerceIn(0f, length))?.let { t[0] = it.x; t[1] = it.y } }
        return true
    }
}
