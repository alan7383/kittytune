package com.alananasss.kittytune.ui.customize

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.materialkolor.PaletteStyle

/** What a tile is painted with: its ground, and three colours on it. */
@Immutable
internal data class TileColors(val ground: Color, val text: Color, val main: Color, val onMain: Color, val second: Color, val third: Color)

/** The big shape at rest, what it turns into under the finger or when chosen, and the small one beside it. */
internal class TileShapes(rest: RoundedPolygon, active: RoundedPolygon, small: RoundedPolygon) {
    val main = Morph(rest, active)
    val small = Morph(small, small)
}

/** One shape per style, picked for its character: calm ones for the quiet styles, spiky ones for the loud ones. */
internal val styleShapes: Map<PaletteStyle, TileShapes> by lazy {
    with(MaterialShapes) {
        mapOf(
            PaletteStyle.TonalSpot to TileShapes(Cookie9Sided, Cookie12Sided, Circle),
            PaletteStyle.Neutral to TileShapes(Square, Cookie4Sided, Circle),
            PaletteStyle.Vibrant to TileShapes(Sunny, VerySunny, Pill),
            PaletteStyle.Expressive to TileShapes(SoftBurst, Flower, Clover4Leaf),
            PaletteStyle.Rainbow to TileShapes(Arch, SemiCircle, Circle),
            PaletteStyle.FruitSalad to TileShapes(Clover8Leaf, Clover4Leaf, Oval),
            PaletteStyle.Monochrome to TileShapes(Circle, Square, Circle),
            PaletteStyle.Fidelity to TileShapes(Gem, Pentagon, Diamond),
            PaletteStyle.Content to TileShapes(Slanted, Cookie6Sided, Pill),
        )
    }
}

internal val paletteShapes: List<TileShapes> by lazy {
    with(MaterialShapes) {
        listOf(
            TileShapes(Flower, SoftBurst, Circle), TileShapes(Gem, Cookie6Sided, Pill), TileShapes(Ghostish, Cookie4Sided, Circle),
            TileShapes(Sunny, VerySunny, Oval), TileShapes(Cookie7Sided, Cookie12Sided, Diamond), TileShapes(Clover4Leaf, Clover8Leaf, Circle),
            TileShapes(Arch, Fan, Circle), TileShapes(Puffy, Cookie9Sided, Pill), TileShapes(Pentagon, Gem, Circle), TileShapes(Heart, Flower, Oval),
        )
    }
}

/** A theme in its own colours: three shapes tumbling out of the corner, and the name in large under them. */
@Composable
internal fun ThemeTile(
    name: String,
    description: String?,
    colors: TileColors,
    shapes: TileShapes,
    isSelected: Boolean,
    height: Dp,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    // Only read while drawing, so that a tile that moves is never composed again.
    val active = animateFloatAsState(if (isSelected || isPressed) 1f else 0f, spring(0.55f, Spring.StiffnessLow), label = "tileShape")
    val chosen = animateFloatAsState(if (isSelected) 1f else 0f, spring(0.7f, Spring.StiffnessMediumLow), label = "tileChosen")
    val path = remember { Path() }
    val ring = MaterialTheme.colorScheme.primary
    // What is left above the words, so that no shape ever runs under them.
    val shapeSize = height - if (description != null) 98.dp else 48.dp

    Box(
        Modifier.fillMaxWidth().height(height)
            .clip(RoundedCornerShape(28.dp))
            .drawBehind { if (chosen.value > 0f) drawRect(ring) }
            .padding(3.dp)
            .clip(RoundedCornerShape(25.dp))
            .background(colors.ground)
            .drawBehind {
                val big = shapeSize.toPx()
                val turn = active.value
                val center = Offset(size.width - big * 0.5f - 10.dp.toPx(), big * 0.5f + 10.dp.toPx())
                drawMorph(shapes.small, 0f, path, colors.third, Offset(maxOf(center.x - big * 1.04f, big * 0.13f + 12.dp.toPx()), center.y - big * 0.2f), big * 0.26f, turn * 90f)
                drawMorph(shapes.main, 1f - turn.coerceIn(0f, 1f), path, colors.second, Offset(center.x - big * 0.62f, center.y + big * 0.16f), big * 0.52f, turn * -50f)
                drawMorph(shapes.main, turn.coerceIn(0f, 1f), path, colors.main, center, big * (0.98f + 0.05f * turn), turn * 40f)
            }
            .clickable(interaction, ripple(), onClick = hapticAction(HapticKind.UI, onClick))
            .semantics { selected = isSelected },
    ) {
        if (isSelected) {
            Box(Modifier.align(Alignment.TopEnd).offset(x = -shapeSize * 0.5f + 5.dp, y = shapeSize * 0.5f - 5.dp)) {
                Icon(Icons.Rounded.Check, stringResource(R.string.theme_active), Modifier.size(30.dp), tint = colors.onMain)
            }
        }
        CompositionLocalProvider(LocalContentColor provides colors.text) {
            Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                Text(
                    name, style = if (description != null) MaterialTheme.typography.titleLargeEmphasized else MaterialTheme.typography.titleMediumEmphasized,
                    fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    // The longest names shrink a little instead of losing their end.
                    autoSize = TextAutoSize.StepBased(12.sp, (if (description != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium).fontSize),
                )
                if (description != null) {
                    Text(description, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** [morph] at [progress], [side] wide around [center]. Material's shapes are drawn on a 1 x 1 square. */
internal fun DrawScope.drawMorph(morph: Morph, progress: Float, path: Path, color: Color, center: Offset, side: Float, turn: Float) {
    path.rewind()
    var isFirst = true
    morph.forEachCubic(progress) { c ->
        if (isFirst) path.moveTo(c.anchor0X, c.anchor0Y)
        isFirst = false
        path.cubicTo(c.control0X, c.control0Y, c.control1X, c.control1Y, c.anchor1X, c.anchor1Y)
    }
    path.close()
    withTransform({
        translate(center.x - side / 2, center.y - side / 2)
        rotate(turn, Offset(side / 2, side / 2))
        scale(side, side, Offset.Zero)
    }) { drawPath(path, color) }
}
