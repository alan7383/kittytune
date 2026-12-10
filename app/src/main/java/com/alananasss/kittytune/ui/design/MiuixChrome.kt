package com.alananasss.kittytune.ui.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.theme.MiuixTheme

/*
 * The HyperOS chrome of the app: what floats over the page (dock, mini player) and the controls the
 * MIUIX library has no flexible version of. One surface, one selection colour and one press for all.
 */

/** Corner of the dock and of the mini player beside or above it, as a share of their height. */
internal const val DOCK_CORNER = 0.36f

/** A navigation destination, independent of the bar that draws it. */
data class MiuixNavItem(val key: String, val title: String, val icon: ImageVector)

@Composable
private fun isDarkPage(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/**
 * The surface of everything that floats in HyperOS: a card lifted by a wide, soft shadow. On a dark
 * page a shadow cannot be seen, so a hairline draws the edge instead.
 */
@Composable
fun Modifier.miuixFloatingSurface(shape: Shape, color: Color = MiuixTheme.colorScheme.surfaceContainer): Modifier {
    val dark = isDarkPage()
    return this
        .dropShadow(shape, Shadow(radius = 20.dp, color = Color.Black, offset = DpOffset(0.dp, 4.dp), alpha = if (dark) 0.40f else 0.12f))
        .clip(shape)
        .background(color)
        .then(if (dark) Modifier.border(0.75.dp, Color.White.copy(alpha = 0.08f), shape) else Modifier)
}

/** Where a selection sits, sliding from the previous place with a short HyperOS spring. */
@Composable
private fun slidingOffset(index: Int, step: Dp): Dp {
    val offset by animateDpAsState(
        targetValue = step * index.coerceAtLeast(0),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "miuixSelection"
    )
    return offset
}

@Composable
private fun pressScale(pressed: Boolean): Float {
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, spring(0.7f, 600f), label = "miuixPress")
    return scale
}

/**
 * The floating dock: every destination with its icon and name, the current one in the accent colour
 * on a pale pill that slides to it. Nothing is lit when [selectedKey] is not one of [items].
 */
@Composable
fun MiuixDock(
    items: List<MiuixNavItem>,
    selectedKey: String?,
    onSelect: (MiuixNavItem) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 64.dp,
    showLabels: Boolean = true,
) {
    if (items.isEmpty()) return
    val mx = MiuixTheme.colorScheme
    val selectedIndex = items.indexOfFirst { it.key == selectedKey }
    val inset = 6.dp
    BoxWithConstraints(
        modifier
            .height(height)
            .miuixFloatingSurface(RoundedCornerShape(height * DOCK_CORNER))
            .padding(inset)
            .selectableGroup()
    ) {
        val itemWidth = maxWidth / items.size
        val pillAlpha by animateFloatAsState(if (selectedIndex >= 0) 1f else 0f, tween(180), label = "miuixPill")
        val pillOffset = slidingOffset(selectedIndex, itemWidth)
        Box(
            Modifier
                .offset(x = pillOffset)
                .width(itemWidth)
                .fillMaxHeight()
                .graphicsLayer { alpha = pillAlpha }
                .clip(RoundedCornerShape((height - inset * 2) * DOCK_CORNER))
                .background(mx.primary.copy(alpha = 0.12f))
        )
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val scale = pressScale(pressed)
                val tint by animateColorAsState(
                    if (selected) mx.primary else mx.onSurfaceContainer.copy(alpha = 0.62f),
                    tween(180),
                    label = "miuixDockTint"
                )
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = selected,
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelect(item) }
                        )
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                ) {
                    Icon(
                        item.icon,
                        contentDescription = if (showLabels) null else item.title,
                        tint = tint,
                        modifier = Modifier.size(24.dp)
                    )
                    if (showLabels) {
                        Text(
                            text = item.title,
                            color = tint,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

/** The action beside the dock, a round card of the same height. */
@Composable
fun MiuixDockButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = pressScale(pressed)
    Box(
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .miuixFloatingSurface(CircleShape)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription,
            tint = MiuixTheme.colorScheme.onSurfaceContainer.copy(alpha = 0.8f),
            modifier = Modifier.size(24.dp)
        )
    }
}

/**
 * The HyperOS segmented control: a recessed track and a raised tab that slides under the selection.
 * Takes the place of tab rows and connected button groups.
 */
@Composable
fun MiuixSegmentedControl(
    count: Int,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 42.dp,
    segment: @Composable (Int) -> Unit,
) {
    if (count <= 0) return
    val mx = MiuixTheme.colorScheme
    val dark = isDarkPage()
    BoxWithConstraints(
        modifier
            .height(height)
            .clip(RoundedCornerShape(14.dp))
            .background(mx.onSurface.copy(alpha = if (dark) 0.10f else 0.06f))
            .padding(3.dp)
            .selectableGroup()
    ) {
        val width = maxWidth / count
        val tabShape = RoundedCornerShape(11.dp)
        val tabAlpha by animateFloatAsState(if (selectedIndex in 0 until count) 1f else 0f, tween(180), label = "miuixTab")
        val tabOffset = slidingOffset(selectedIndex, width)
        Box(
            Modifier
                .offset(x = tabOffset)
                .width(width)
                .fillMaxHeight()
                .graphicsLayer { alpha = tabAlpha }
                .then(
                    if (dark) Modifier
                    else Modifier.dropShadow(tabShape, Shadow(radius = 6.dp, color = Color.Black, offset = DpOffset(0.dp, 1.dp), alpha = 0.10f))
                )
                .clip(tabShape)
                .background(if (dark) Color.White.copy(alpha = 0.16f) else Color.White)
        )
        Row(Modifier.fillMaxSize()) {
            repeat(count) { index ->
                val selected = index == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val scale = pressScale(pressed)
                val color by animateColorAsState(
                    if (selected) mx.primary else mx.onSurface.copy(alpha = 0.62f),
                    tween(180),
                    label = "miuixSegment"
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = selected,
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelect(index) }
                        )
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                    contentAlignment = Alignment.Center
                ) {
                    CompositionLocalProvider(
                        LocalContentColor provides color,
                        LocalTextStyle provides MaterialTheme.typography.labelLarge.copy(
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                    ) {
                        segment(index)
                    }
                }
            }
        }
    }
}
