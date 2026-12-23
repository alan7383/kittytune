@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.home

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.DashboardCustomize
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.theme.animatePaletteColor

/**
 * The one way into the Home customizer from Home itself: a card that closes the feed.
 *
 * It sits where the feed ends, so it never competes with the music above it, and it is a whole card rather
 * than a button on its own. Pressing it wakes it up: the badge turns and morphs from a 9- to a 12-sided cookie,
 * the two shapes behind it drift, and the arrow nudges forward.
 */
@Composable
internal fun HomeCustomizeCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val active by interaction.collectIsPressedAsState()

    val bg = animatePaletteColor(
        selected = active,
        selectedColor = scheme.secondaryContainer,
        unselectedColor = scheme.surfaceContainerLow,
        animationSpec = tween(160),
        label = "homeCustomizeCardBg",
    )
    val turn by animateFloatAsState(
        targetValue = if (active) 45f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow),
        label = "homeCustomizeTurn",
    )
    val drift by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
        label = "homeCustomizeDrift",
    )
    val badgeShape = rememberMorphingPolygonShape(MaterialShapes.Cookie9Sided, MaterialShapes.Cookie12Sided, active)
    val contentColor = if (active) scheme.onSecondaryContainer else scheme.onSurface
    val subColor = if (active) scheme.onSecondaryContainer.copy(alpha = 0.8f) else scheme.onSurfaceVariant

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(bg)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (2 + 4 * drift).dp, y = (-2 - 4 * drift).dp)
                    .size(14.dp)
                    .graphicsLayer { rotationZ = -turn }
                    .clip(MaterialShapes.Sunny.toShape())
                    .background(scheme.tertiary.copy(alpha = 0.85f)),
            )
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-2 - 3 * drift).dp, y = (2 + 3 * drift).dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(scheme.primary.copy(alpha = 0.7f)),
            )
            Box(
                Modifier
                    .size(46.dp)
                    .graphicsLayer { rotationZ = turn }
                    .clip(badgeShape)
                    .background(if (active) scheme.secondary else scheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.DashboardCustomize,
                    contentDescription = null,
                    tint = if (active) scheme.onSecondary else scheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = -turn },
                )
            }
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.home_customize_card_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.home_customize_card_desc),
                style = MaterialTheme.typography.bodySmall,
                color = subColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Visual pill: the whole card is the tap target.
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (active) scheme.secondary else scheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = stringResource(R.string.home_customize_card_action),
                tint = if (active) scheme.onSecondary else scheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp).offset(x = (3 * drift).dp),
            )
        }
    }
}

/**
 * A quiet way into the Home customizer near the top of Home, just under the header.
 *
 * The card at the end of the feed is the main entry, but the feed is long. This pill sits at the end of the
 * line under the shortcuts, in the page's own surface colours, so it is there when you look for it and
 * stays out of the way when you don't. It only takes the secondary tone while pressed.
 */
@Composable
internal fun HomeCustomizeChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg = animatePaletteColor(
        selected = pressed,
        selectedColor = scheme.secondaryContainer,
        unselectedColor = scheme.surfaceContainer,
        animationSpec = tween(140),
        label = "homeCustomizeChipBg",
    )
    val fg = if (pressed) scheme.onSecondaryContainer else scheme.onSurfaceVariant
    val shape = rememberMorphingPolygonShape(MaterialShapes.Circle, MaterialShapes.Cookie9Sided, pressed)
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
            .padding(start = 5.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier.size(24.dp).clip(shape).background(scheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.DashboardCustomize,
                contentDescription = null,
                tint = scheme.onSecondaryContainer,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = stringResource(R.string.home_customize_card_action),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
        )
    }
}
