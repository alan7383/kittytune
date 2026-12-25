package com.alananasss.kittytune.ui.customize

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction

/** A theme in three colours: the main one on the upper half, its container and the accent on the lower quarters. */
@Immutable
internal data class SwatchColors(val main: Color, val container: Color, val accent: Color)

internal fun ColorScheme.swatch() = SwatchColors(primary, primaryContainer, tertiary)

/** One theme to pick: a disc of its colours on a plain button, ringed when it is the one in use. No [colors] yet, no disc. */
@Composable
internal fun SchemeSwatch(name: String, colors: SwatchColors?, isSelected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val app = MaterialTheme.colorScheme
    val ring = app.primary
    val edge = app.outline.copy(alpha = 0.3f)
    val chosen = animateFloatAsState(if (isSelected) 1f else 0f, spring(stiffness = 700f), label = "swatchRing")
    val zoom = animateFloatAsState(if (pressed) 0.96f else 1f, spring(stiffness = 900f), label = "swatchZoom")
    Box(
        Modifier.fillMaxWidth().height(64.dp)
            .graphicsLayer { scaleX = zoom.value; scaleY = zoom.value }
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) app.secondaryContainer else app.surfaceContainerHighest)
            .clickable(interaction, ripple(), onClick = hapticAction(HapticKind.UI, onClick))
            .semantics { selected = isSelected; contentDescription = name },
        Alignment.Center,
    ) {
        if (colors != null) Canvas(Modifier.size(44.dp)) {
            drawArc(colors.main, 180f, 180f, useCenter = true)
            drawArc(colors.container, 0f, 90f, useCenter = true)
            drawArc(colors.accent, 90f, 90f, useCenter = true)
            // A pale quarter on a pale ground still has an edge.
            drawCircle(edge, size.width / 2 - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
            if (chosen.value > 0f) {
                drawCircle(ring, size.width / 2 + 3.5.dp.toPx(), alpha = chosen.value.coerceIn(0f, 1f), style = Stroke(2.5.dp.toPx()))
            }
        }
    }
}

/** Swatches in equal columns; how many is up to [columns], given the width there is. */
@Composable
internal fun <T> SwatchGrid(
    items: List<T>,
    selected: T?,
    name: (T) -> String,
    colors: (T) -> SwatchColors?,
    columns: (Dp) -> Int = { 3 },
    onSelect: (T) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count = columns(maxWidth)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.chunked(count).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { item ->
                        Box(Modifier.weight(1f)) {
                            SchemeSwatch(name(item), colors(item), item == selected) { onSelect(item) }
                        }
                    }
                    repeat(count - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** What the swatches do not say themselves: the name of the one in use, and what it is like. */
@Composable
internal fun SwatchCaption(name: String, note: String?, modifier: Modifier = Modifier) {
    Crossfade(name to note, modifier.fillMaxWidth(), label = "swatchCaption") { (title, text) ->
        Row(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
            if (text != null) Text(
                text, Modifier.weight(1f).alignByBaseline(), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
