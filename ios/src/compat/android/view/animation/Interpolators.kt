package android.view.animation

import android.graphics.Path
import androidx.compose.animation.core.CubicBezierEasing
import kotlin.math.pow

fun interface Interpolator { fun getInterpolation(input: Float): Float }
class LinearInterpolator : Interpolator { override fun getInterpolation(input: Float) = input }
class DecelerateInterpolator(private val factor: Float = 1f) : Interpolator { override fun getInterpolation(input: Float) = 1f - (1f - input).pow(2 * factor) }
class PathInterpolator private constructor(private val at: (Float) -> Float) : Interpolator {
    constructor(x1: Float, y1: Float, x2: Float, y2: Float) : this(CubicBezierEasing(x1, y1, x2, y2)::transform)
    constructor(path: Path) : this(sampled(path))
    override fun getInterpolation(input: Float) = if (input <= 0f) 0f else if (input >= 1f) 1f else at(input)
}
private fun sampled(path: Path): (Float) -> Float {
    val measure = android.graphics.PathMeasure(path, false); val place = FloatArray(2)
    val points = List(401) { measure.getPosTan(measure.length * it / 400, place, null); place[0] to place[1] }
    return { x ->
        val i = points.indexOfFirst { it.first >= x }.coerceAtLeast(1); val (x0, y0) = points[i - 1]; val (x1, y1) = points[i]
        if (x1 <= x0) y1 else y0 + (y1 - y0) * (x - x0) / (x1 - x0)
    }
}
