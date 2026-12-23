package racra.compose.smooth_corner_rect_library

import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Figma's corner smoothing: a shorter arc eased into the sides by two curves. */
data class AbsoluteSmoothCornerShape(
    private val cornerRadiusTL: Dp = 0.dp, private val smoothnessAsPercentTL: Int = 60,
    private val cornerRadiusTR: Dp = 0.dp, private val smoothnessAsPercentTR: Int = 60,
    private val cornerRadiusBR: Dp = 0.dp, private val smoothnessAsPercentBR: Int = 60,
    private val cornerRadiusBL: Dp = 0.dp, private val smoothnessAsPercentBL: Int = 60,
) : CornerBasedShape(CornerSize(cornerRadiusTL), CornerSize(cornerRadiusTR), CornerSize(cornerRadiusBR), CornerSize(cornerRadiusBL)) {
    constructor(cornerRadius: Dp, smoothnessAsPercent: Int) : this(cornerRadius, smoothnessAsPercent, cornerRadius, smoothnessAsPercent, cornerRadius, smoothnessAsPercent, cornerRadius, smoothnessAsPercent)

    override fun copy(topStart: CornerSize, topEnd: CornerSize, bottomEnd: CornerSize, bottomStart: CornerSize): CornerBasedShape = AbsoluteRoundedCornerShape(topStart, topEnd, bottomEnd, bottomStart)

    override fun createOutline(size: Size, topStart: Float, topEnd: Float, bottomEnd: Float, bottomStart: Float, layoutDirection: LayoutDirection): Outline {
        if (topStart + topEnd + bottomEnd + bottomStart == 0f) return Outline.Rectangle(Rect(0f, 0f, size.width, size.height))
        val path = Path(); val half = min(size.width, size.height) / 2; val w = size.width; val h = size.height
        // Each corner is drawn in its own frame: u runs along the side we arrive by, v along the one we leave by.
        fun corner(radius: Float, percent: Int, x: Float, y: Float, ux: Float, uy: Float, vx: Float, vy: Float, first: Boolean) {
            val r = min(radius, half)
            val s = if (r <= 0f) 0f else min(percent / 100f, half / r - 1f).coerceAtLeast(0f)
            val p = (1 + s) * r
            val beta = 90 * (1 - s); val alpha = 45 * s
            val rad = PI.toFloat() / 180
            val chord = sin(beta / 2 * rad) * r * sqrt(2f)
            val c = r * tan(alpha / 2 * rad) * cos(alpha * rad)
            val d = c * tan(alpha * rad)
            val b = (p - chord - c - d) / 3; val a = 2 * b
            fun at(u: Float, v: Float) = (x + ux * u + vx * v) to (y + uy * u + vy * v)
            fun cubic(a1: Pair<Float, Float>, a2: Pair<Float, Float>, a3: Pair<Float, Float>) = path.cubicTo(a1.first, a1.second, a2.first, a2.second, a3.first, a3.second)
            at(p, 0f).let { if (first) path.moveTo(it.first, it.second) else path.lineTo(it.first, it.second) }
            if (r <= 0f) return
            cubic(at(p - a, 0f), at(p - a - b, 0f), at(p - a - b - c, d))
            // The arc itself, as one curve: it never spans more than a quarter turn.
            val from = alpha * rad; val to = (90 - alpha) * rad; val k = 4f / 3 * tan((to - from) / 4) * r
            fun on(t: Float) = (r - r * sin(t)) to (r - r * cos(t))
            val (u0, v0) = on(from); val (u1, v1) = on(to)
            cubic(at(u0 - k * cos(from), v0 + k * sin(from)), at(u1 + k * cos(to), v1 - k * sin(to)), at(u1, v1))
            cubic(at(0f, p - a - b), at(0f, p - a), at(0f, p))
        }
        corner(topStart, smoothnessAsPercentTL, 0f, 0f, 0f, 1f, 1f, 0f, true)
        corner(topEnd, smoothnessAsPercentTR, w, 0f, -1f, 0f, 0f, 1f, false)
        corner(bottomEnd, smoothnessAsPercentBR, w, h, 0f, -1f, -1f, 0f, false)
        corner(bottomStart, smoothnessAsPercentBL, 0f, h, 1f, 0f, 0f, -1f, false)
        path.close()
        return Outline.Generic(path)
    }
}
