package com.alananasss.kittytune.ui.customize

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.data.theme.KittyTheme
import com.alananasss.kittytune.data.theme.ThemeStore
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.Slider
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.theme.animatePaletteColor
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The look in use, kept up to date with the settings. */
@Composable
internal fun currentTheme(): State<KittyTheme> {
    val context = LocalContext.current.applicationContext
    return remember { ThemeStore.changes(context).map { ThemeStore.current(context) }.distinctUntilChanged() }
        .collectAsState(initial = remember { ThemeStore.current(context) })
}

/** Whether two themes look the same here: not counting what only the desktop app has. */
internal fun KittyTheme.looksLike(other: KittyTheme): Boolean = here() == other.here()

private fun KittyTheme.here() =
    copy(name = "", font = null, corners = KittyTheme.DEFAULT_CORNERS, gap = KittyTheme.DEFAULT_GAP, layout = emptyMap())

/** An icon on a Material shape. */
@Composable
internal fun ShapeIcon(
    icon: ImageVector,
    shape: Shape,
    container: Color = MaterialTheme.colorScheme.primary,
    content: Color = MaterialTheme.colorScheme.onPrimary,
    size: Dp = 48.dp,
    turn: Float = 0f,
) {
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.size(size).graphicsLayer { rotationZ = turn }.clip(shape).background(container))
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.46f))
    }
}

/** As many equal columns of at least [minWidth] as fit. Not lazy: these pages already scroll as one. */
@Composable
internal fun <T> AdaptiveGrid(
    items: List<T>,
    minWidth: Dp,
    modifier: Modifier = Modifier,
    spacing: Dp = 12.dp,
    maxColumns: Int = Int.MAX_VALUE,
    /** Makes every item as tall as the tallest of its row. Not for items that measure themselves while composing. */
    evenRows: Boolean = false,
    content: @Composable (T) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = ((maxWidth + spacing) / (minWidth + spacing)).toInt().coerceIn(1, maxColumns)
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            items.chunked(columns).forEach { row ->
                Row(if (evenRows) Modifier.height(IntrinsicSize.Max) else Modifier, Arrangement.spacedBy(spacing)) {
                    row.forEach { Box(if (evenRows) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f), propagateMinConstraints = evenRows) { content(it) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** A theme in a list: its picture fills the card, and the one in use is tinted and checked. */
@Composable
internal fun ThemeCard(
    name: String,
    isActive: Boolean,
    onClick: () -> Unit,
    picture: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    val s = MaterialTheme.colorScheme
    val container = animatePaletteColor(isActive, s.primaryContainer, s.surfaceContainerHigh, label = "themeCard")
    Surface(
        onClick = hapticAction(HapticKind.UI, onClick), shape = RoundedCornerShape(28.dp), color = container,
        contentColor = if (isActive) s.onPrimaryContainer else s.onSurface, modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(8.dp)) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))) {
                picture()
                if (isActive) {
                    Box(Modifier.align(Alignment.TopEnd).padding(10.dp)) {
                        ShapeIcon(Icons.Rounded.Check, MaterialShapes.Cookie9Sided.toShape(), size = 38.dp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                actions()
            }
        }
    }
}

@Composable
internal fun PillButton(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    onClick: () -> Unit,
) {
    Button(
        onClick = hapticAction(HapticKind.UI, onClick), enabled = enabled, shapes = ButtonDefaults.shapes(), colors = colors,
        contentPadding = PaddingValues(start = 16.dp, end = 20.dp), modifier = modifier.height(48.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun tonalButton() = ButtonDefaults.filledTonalButtonColors()

/** Rows that read as one block: large corners outside, small ones between. */
@Composable
internal fun ControlGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)), Arrangement.spacedBy(3.dp), content = content)
}

@Composable
internal fun ControlRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        content = content,
    )
}

/**
 * A setting on a thick slider. [onDrag] follows the pointer, for the preview; [onChange] is the setting itself,
 * written once when it is let go, since each write redraws the whole app.
 */
@Composable
internal fun SliderRow(
    title: String,
    value: Int,
    range: IntRange,
    suffix: String = " %",
    leading: @Composable (Int) -> Unit,
    onDrag: (Int) -> Unit = {},
    onChange: (Int) -> Unit,
) {
    var dragged by remember(value) { mutableFloatStateOf(value.toFloat()) }
    ControlRow {
        leading(dragged.roundToInt())
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    "${dragged.roundToInt()}$suffix", style = MaterialTheme.typography.titleMediumEmphasized,
                    fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = dragged,
                onValueChange = { dragged = it; onDrag(it.roundToInt()) },
                onValueChangeFinished = { onChange(dragged.roundToInt()) },
                valueRange = range.first.toFloat()..range.last.toFloat(),
            )
        }
    }
}

/** A colour track: what each position would give is painted on the track itself. */
@Composable
internal fun GradientSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, colors: List<Color>, onChange: (Float) -> Unit, onDone: () -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val state = remember(range) { SliderState(value, 0, range) }
        state.value = value
        androidx.compose.material3.Slider(
            state = state, onValueChange = onChange, onValueChangeFinished = onDone,
            thumb = { Box(Modifier.width(6.dp).height(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface)) },
            track = { state ->
                val share = ((state.value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
                Box(
                    Modifier.fillMaxWidth().height(28.dp)
                        // A gap around the thumb, as on every expressive slider.
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .clip(RoundedCornerShape(10.dp))
                        .drawTrack(colors, share)
                )
            },
        )
    }
}

private fun Modifier.drawTrack(colors: List<Color>, share: Float) = drawBehind {
    drawRect(Brush.horizontalGradient(colors))
    val gap = 16.dp.toPx()
    drawRect(Color.Black, Offset(size.width * share - gap / 2, 0f), Size(gap, size.height), blendMode = BlendMode.Clear)
}

/** What a page shows while it has nothing: a big shape, a sentence and the way out. */
@Composable
internal fun EmptyState(icon: ImageVector, shape: Shape, text: String, action: @Composable () -> Unit = {}) {
    val s = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(s.surfaceContainerHigh).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        ShapeIcon(icon, shape, s.tertiaryContainer, s.onTertiaryContainer, 112.dp)
        Text(
            text, style = MaterialTheme.typography.bodyLarge, color = s.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.widthIn(max = 460.dp),
        )
        action()
    }
}

/** A small colour that can be picked, with a ring when it is the one being edited. */
@Composable
internal fun ColorBlob(color: Color, label: String, isSelected: Boolean, isCustom: Boolean, onClick: () -> Unit) {
    val s = MaterialTheme.colorScheme
    val ground = animatePaletteColor(isSelected, s.secondaryContainer, s.surfaceContainerHighest.copy(alpha = 0f), label = "blobGround")
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(ground).clickable(onClick = hapticAction(HapticKind.UI, onClick))
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(if (isSelected) s.primary else s.outlineVariant).padding(if (isSelected) 3.dp else 1.dp).clip(CircleShape).background(color))
        Text(
            label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (isCustom) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) s.onSecondaryContainer else if (isCustom) s.primary else s.onSurfaceVariant,
        )
    }
}
