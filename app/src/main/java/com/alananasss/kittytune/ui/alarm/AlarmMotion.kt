@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.alarm

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import com.alananasss.kittytune.data.alarm.AlarmSourceKind

/** How the alarms move: shapes that turn into others, digits that roll, parts that come in one after the other. */

/** A shape on its way from one of Material's to another. It clips, so that a cover can morph too. */
internal class AlarmMorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        var first = true
        morph.forEachCubic(progress) { c ->
            if (first) path.moveTo(c.anchor0X, c.anchor0Y)
            first = false
            path.cubicTo(c.control0X, c.control0Y, c.control1X, c.control1Y, c.anchor1X, c.anchor1Y)
        }
        path.close()
        path.transform(Matrix().apply { scale(size.width, size.height) })
        return Outline.Generic(path)
    }
}

/** The shape of each kind of music, and the one it turns into when it is pointed at, chosen or ringing. */
internal val sourceMorphs: Map<AlarmSourceKind, Morph> by lazy {
    with(MaterialShapes) {
        mapOf(
            AlarmSourceKind.WAVE to Morph(Cookie9Sided, SoftBurst),
            AlarmSourceKind.LIKES to Morph(Clover4Leaf, Heart),
            AlarmSourceKind.DOWNLOADS to Morph(Cookie4Sided, Cookie6Sided),
            AlarmSourceKind.PLAYLIST to Morph(Cookie12Sided, Sunny),
            AlarmSourceKind.TRACK to Morph(Cookie6Sided, Cookie9Sided),
            AlarmSourceKind.CHIME to Morph(Sunny, VerySunny),
        )
    }
}

/** Comes up into place a beat after the part before it. Timed by frames, so that a busy first frame skips nothing. */
internal fun Modifier.arrive(order: Int): Modifier = composed {
    val at = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        val from = withFrameNanos { it }
        while (withFrameNanos { it } - from < order * STAGGER_MS * 1_000_000) Unit
        at.animateTo(1f, spring(0.72f, 260f))
    }
    graphicsLayer {
        alpha = (at.value * 1.6f).coerceIn(0f, 1f)
        translationY = (1f - at.value) * 28.dp.toPx()
        val grown = 0.94f + 0.06f * at.value
        scaleX = grown
        scaleY = grown
    }
}

/** [text] in which a digit that changes rolls out of the way of the next one: up when it grows, down when it shrinks. */
@Composable
internal fun RollingDigits(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    // As tall as the line says, not as the font's own metrics do: these digits have nothing above or below them.
    val height = with(LocalDensity.current) { style.lineHeight.toDp() }
    Row(modifier.clearAndSetSemantics { }.height(height), verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { index, digit ->
            androidx.compose.runtime.key(index) {
                AnimatedContent(
                    digit,
                    transitionSpec = {
                        val way = if (targetState > initialState) 1 else -1
                        (slideInVertically(spring(0.7f, Spring.StiffnessMediumLow)) { way * it / 2 } + fadeIn()) togetherWith
                            (slideOutVertically(spring(0.9f, Spring.StiffnessMediumLow)) { -way * it / 2 } + fadeOut()) using SizeTransform(clip = false)
                    },
                    label = "alarmDigit",
                ) { Text(it.toString(), Modifier.wrapContentHeight(unbounded = true), style = style, color = color, maxLines = 1, softWrap = false) }
            }
        }
    }
}

private const val STAGGER_MS = 36L
