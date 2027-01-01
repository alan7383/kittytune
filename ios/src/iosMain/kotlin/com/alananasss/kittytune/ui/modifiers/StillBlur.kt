package com.alananasss.kittytune.ui.modifiers

import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.IRect
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Compose's blur, which adapt() has the shared sources call. Android works a blur out once and keeps it in a layer;
 * here the whole screen is painted again for every frame, and a blur would be too. A picture that stays the same
 * is therefore blurred once, small, by [BlurredPainter]: AsyncImage looks for this element among its modifiers.
 */
fun Modifier.blur(radius: Dp, edgeTreatment: BlurredEdgeTreatment = BlurredEdgeTreatment.Rectangle): Modifier =
    if (radius <= 0.dp) this else then(Blurred(radius))

internal data class Blurred(val radius: Dp) : ModifierNodeElement<LiveBlur>() {
    override fun create() = LiveBlur(radius)
    override fun update(node: LiveBlur) { node.radius = radius }
    override fun InspectorInfo.inspectableProperties() { name = "blur" }
}

/** For content of any other kind: blurred as it is drawn. */
internal class LiveBlur(var radius: Dp) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) { clip = true; radius.toPx().let { renderEffect = BlurEffect(it, it, TileMode.Clamp) } }
        }
    }
}

/** The blur asked for, the other modifiers, and whether some of them turn or move the picture inside the blur. */
internal class BlurAsked(val radius: Dp, val others: Modifier, val moves: Boolean)
internal fun Modifier.blurAsked(): BlurAsked? {
    val all = foldIn(ArrayList<Modifier.Element>()) { list, e -> list.also { it += e } }
    val at = all.indexOfFirst { it is Blurred }
    if (at < 0) return null
    return BlurAsked((all[at] as Blurred).radius, all.filterIndexed { i, _ -> i != at }.fold(Modifier as Modifier) { m, e -> m.then(e) }, all.drop(at + 1).any { "GraphicsLayer" in it::class.simpleName.orEmpty() && !all.drop(at + 1).onlyAlpha() })
}
private fun List<Modifier.Element>.onlyAlpha() = all { "rotation" !in it.toString() || "rotationZ=0.0" in it.toString() } && none { "Block" in it::class.simpleName.orEmpty() }

/** [picture] cut as [scale] says and blurred, worked out when it is first drawn at a size. [soft]: its own edges are blurred too. */
internal class BlurredPainter(private val picture: Bitmap, private val radiusPx: Float, private val scale: ContentScale, private val alignment: Alignment, private val soft: Boolean) : Painter() {
    private var made: ImageBitmap? = null
    private var madeFor = IntSize.Zero
    private var alpha = 1f
    private var filter: ColorFilter? = null
    override val intrinsicSize get() = Size.Unspecified
    override fun applyAlpha(alpha: Float): Boolean { this.alpha = alpha; return true }
    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean { filter = colorFilter; return true }

    override fun DrawScope.onDraw() {
        val whole = IntSize(size.width.roundToInt(), size.height.roundToInt())
        if (whole.width <= 0 || whole.height <= 0) return
        // A view that grows, as the small player does, stretches what it has until the difference would show.
        if (made == null || differs(whole, madeFor)) { made = blurred(whole); madeFor = whole }
        drawImage(made ?: return, dstSize = whole, alpha = alpha, colorFilter = filter, filterQuality = FilterQuality.Medium)
    }
    private fun differs(a: IntSize, b: IntSize) = a.width * 8 !in b.width * 7..b.width * 9 || a.height * 8 !in b.height * 7..b.height * 9

    private fun blurred(whole: IntSize): ImageBitmap? = blurOf(whole, radiusPx * 0.57735f + 0.5f) { canvas, shrink, room, width, height ->
        val source = Size(picture.width.toFloat(), picture.height.toFloat())
        val by = scale.computeScaleFactor(source, Size(whole.width.toFloat(), whole.height.toFloat()))
        val at = alignment.align(IntSize((source.width * by.scaleX).roundToInt(), (source.height * by.scaleY).roundToInt()), whole, LayoutDirection.Ltr)
        val place = Matrix33(by.scaleX / shrink, 0f, room + at.x / shrink, 0f, by.scaleY / shrink, room + at.y / shrink, 0f, 0f, 1f)
        val paint = Paint().apply { shader = picture.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, org.jetbrains.skia.FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE), place) }
        if (soft) canvas.drawRect(Rect.makeXYWH(room + SOFT, room + SOFT, (width - 2 * SOFT).coerceAtLeast(1f), (height - 2 * SOFT).coerceAtLeast(1f)), paint) else canvas.drawPaint(paint)
    }
    private companion object { const val SOFT = BLUR_SIGMA }
}

/** What [draw] paints, blurred by [sigma] of the real size but worked out as small as that blur allows, on the processor. */
internal fun blurOf(whole: IntSize, sigma: Float, draw: (canvas: org.jetbrains.skia.Canvas, shrink: Float, room: Float, width: Float, height: Float) -> Unit): ImageBitmap? {
    val shrink = maxOf(1f, sigma / BLUR_SIGMA)
    val small = sigma / shrink; val room = ceil(small * 3).toInt()
    val width = ceil(whole.width / shrink).toInt().coerceAtLeast(1); val height = ceil(whole.height / shrink).toInt().coerceAtLeast(1)
    val sharp = Surface.makeRasterN32Premul(width + 2 * room, height + 2 * room)
    draw(sharp.canvas, shrink, room.toFloat(), width.toFloat(), height.toFloat())
    val soft = Surface.makeRasterN32Premul(width + 2 * room, height + 2 * room)
    val picture = sharp.makeImageSnapshot()
    soft.canvas.drawImage(picture, 0f, 0f, Paint().apply { imageFilter = ImageFilter.makeBlur(small, small, FilterTileMode.DECAL) })
    val cut = soft.makeImageSnapshot(IRect.makeXYWH(room, room, width, height))
    picture.close(); sharp.close(); soft.close()
    return cut?.toComposeImageBitmap()
}
/** The blur left to do once the picture is small enough: stretched back, its pixels do not show. */
internal const val BLUR_SIGMA = 5f
