@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.customize

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import kotlin.math.PI
import kotlin.math.sin

/** A Material 3 style, shown by what it makes of the app: a small player in its own colours, and its name under it. */
@Composable
internal fun StyleTile(name: String, description: String, scheme: ColorScheme, shapes: TileShapes, isSelected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val isTouched by interaction.collectIsPressedAsState()
    val app = MaterialTheme.colorScheme
    val ground by animateColorAsState(if (isSelected) app.secondaryContainer else app.surfaceContainerHighest, label = "styleGround")
    val text = if (isSelected) app.onSecondaryContainer else app.onSurface
    // Only read while drawing, so that a tile that moves is never composed again.
    val active = animateFloatAsState(if (isSelected || isTouched) 1f else 0f, spring(0.55f, Spring.StiffnessLow), label = "styleShape")

    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(ground)
            .border(2.dp, if (isSelected) app.primary else Color.Transparent, RoundedCornerShape(28.dp))
            .clickable(interaction, ripple(), onClick = hapticAction(HapticKind.UI, onClick))
            .semantics { selected = isSelected }
            .padding(8.dp),
    ) {
        PlayerPreview(scheme, shapes) { active.value }
        Row(Modifier.padding(start = 8.dp, end = 6.dp, top = 10.dp, bottom = 6.dp), Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(name, color = text, style = MaterialTheme.typography.titleMediumEmphasized, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    description, color = if (isSelected) text else app.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
            if (isSelected) Badge(Icons.Rounded.Check, app.primary, app.onPrimary, 24.dp, label = stringResource(R.string.theme_active))
        }
    }
}

@Composable
private fun PlayerPreview(scheme: ColorScheme, shapes: TileShapes, active: () -> Float) {
    val path = remember { Path() }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(scheme.surfaceContainer).padding(12.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(44.dp).drawBehind {
                    drawMorph(shapes.main, active().coerceIn(0f, 1f), path, scheme.primaryContainer, center, size.width, active() * 40f)
                },
                Alignment.Center,
            ) { Icon(Icons.Rounded.MusicNote, null, Modifier.size(22.dp), tint = scheme.onPrimaryContainer) }
            Column(Modifier.weight(1f), Arrangement.spacedBy(7.dp)) {
                Box(Modifier.fillMaxWidth(0.8f).height(9.dp).background(scheme.onSurface, CircleShape))
                Box(Modifier.fillMaxWidth(0.5f).height(7.dp).background(scheme.onSurfaceVariant.copy(alpha = 0.6f), CircleShape))
            }
            Box(Modifier.size(38.dp).background(scheme.primary, MaterialShapes.Cookie9Sided.toShape()), Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp), tint = scheme.onPrimary)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.weight(1f).height(12.dp)) {
                val line = 4.dp.toPx()
                val played = size.width * 0.55f
                val wave = 20.dp.toPx()
                path.rewind()
                path.moveTo(line / 2, center.y)
                var x = line / 2
                while (x < played) {
                    x = minOf(x + 1.5f, played)
                    path.lineTo(x, center.y + sin((x - line / 2) / wave * 2 * PI).toFloat() * 3.dp.toPx())
                }
                drawPath(path, scheme.primary, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawLine(scheme.secondaryContainer, Offset(played + line * 2, center.y), Offset(size.width - line / 2, center.y), line, StrokeCap.Round)
            }
            Spacer(Modifier.width(10.dp))
            Badge(Icons.Rounded.Favorite, scheme.tertiary, scheme.onTertiary, 26.dp)
        }
    }
}

@Composable
private fun Badge(icon: ImageVector, ground: Color, mark: Color, size: Dp, label: String? = null) {
    Box(Modifier.size(size).background(ground, CircleShape), Alignment.Center) {
        Icon(icon, label, Modifier.size(size * 0.6f), tint = mark)
    }
}
