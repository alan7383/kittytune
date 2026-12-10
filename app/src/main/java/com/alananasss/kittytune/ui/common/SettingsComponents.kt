package com.alananasss.kittytune.ui.common

import com.alananasss.kittytune.ui.glass.glass
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import kotlinx.coroutines.delay
import com.alananasss.kittytune.ui.design.FilledTonalIconButton
import com.alananasss.kittytune.ui.design.Switch
import com.alananasss.kittytune.ui.design.Slider
import com.alananasss.kittytune.ui.design.Card
import com.alananasss.kittytune.ui.design.Icon

// Removed getSettingsShape

fun getSettingsShape(groupSize: Int, index: Int): Shape {
    if (groupSize <= 1) return RoundedCornerShape(24.dp)
    val large = 24.dp
    val small = 4.dp
    return when (index) {
        0 -> RoundedCornerShape(topStart = large, topEnd = large, bottomEnd = small, bottomStart = small)
        groupSize - 1 -> RoundedCornerShape(topStart = small, topEnd = small, bottomEnd = large, bottomStart = large)
        else -> RoundedCornerShape(small)
    }
}

@Composable
fun SettingsGroupTitle(title: String) {
    if (com.alananasss.kittytune.ui.design.miuixEnabled(com.alananasss.kittytune.ui.design.MiuixComponent.SETTINGS)) {
        MiuixSettingsTitle(title)
        return
    }
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 8.dp, bottom = 12.dp, top = 24.dp)
    )
}

@Composable
fun SettingsGroup(
    title: String? = null,
    items: List<@Composable (Shape) -> Unit>
) {
    if (com.alananasss.kittytune.ui.design.miuixEnabled(com.alananasss.kittytune.ui.design.MiuixComponent.SETTINGS)) {
        MiuixSettingsGroup(title, items)
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        if (title != null) {
            SettingsGroupTitle(title)
        }

        val glassGroup = com.alananasss.kittytune.ui.glass.glassEnabled(com.alananasss.kittytune.ui.glass.GlassComponent.CARDS)
        val groupShape = if (glassGroup) com.kyant.shapes.RoundedRectangle(24.dp) else RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .then(
                    if (glassGroup) {
                        Modifier.glass(
                            shape = groupShape,
                            level = com.alananasss.kittytune.ui.glass.GlassLevel.Regular,
                            shadow = com.alananasss.kittytune.ui.glass.GlassShadow.Soft
                        )
                    } else {
                        Modifier
                    }
                )
                .clip(groupShape),
            verticalArrangement = Arrangement.spacedBy(if (glassGroup) 1.dp else 2.dp)
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                com.alananasss.kittytune.ui.design.LocalGlassCardGroup provides glassGroup
            ) {
                items.forEachIndexed { index, itemContent ->
                    itemContent(getSettingsShape(items.size, index))
                }
            }
        }
    }
}

@Composable
fun SettingsItem(
    shape: Shape,
    title: String,
    subtitle: String? = null,
    trailingText: String? = null,
    icon: ImageVector? = null,
    iconRes: Int? = null,
    iconTint: Color? = null,
    iconContainerColor: Color? = null,
    iconShape: Shape = CircleShape,
    onClick: (() -> Unit)? = null,
    hasSwitch: Boolean = false,
    switchState: Boolean = false,
    onSwitchChange: ((Boolean) -> Unit)? = null,
    hasSlider: Boolean = false,
    sliderValue: Float = 0f,
    sliderRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onSliderChange: ((Float) -> Unit)? = null,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
    /** Sits after the switch, for anything a row needs on its right that is not a value. */
    trailingContent: (@Composable () -> Unit)? = null,
    highlightKey: String? = null,
    /** False greys the row out and ignores clicks, keeping the switch showing its stored state. */
    enabled: Boolean = true
) {
    if (LocalMiuixSettingsGroup.current || com.alananasss.kittytune.ui.design.miuixEnabled(com.alananasss.kittytune.ui.design.MiuixComponent.SETTINGS)) {
        MiuixSettingsItem(
            title, subtitle, trailingText, icon, iconRes, iconTint, iconContainerColor, onClick,
            hasSwitch, switchState, onSwitchChange, hasSlider, sliderValue, sliderRange, onSliderChange,
            titleColor, modifier, trailingContent, highlightKey,
        )
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = rememberAppHaptics()

    val isHighlighted = SettingsHighlightManager.isHighlighted(highlightKey)
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val highlightAlpha = remember { Animatable(0f) }
    var itemCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlightOverlay = remember(primaryColor) { primaryColor.copy(alpha = 0.26f) }
    val highlightedBaseColor = remember(highlightOverlay, baseColor) { highlightOverlay.compositeOver(baseColor) }

    val isScrolling = SettingsHighlightManager.isScrollingToTarget

    LaunchedEffect(isHighlighted, isScrolling) {
        if (isHighlighted) {
            if (isScrolling) {
                delay(900)
                SettingsHighlightManager.isScrollingToTarget = false
            }
            delay(150)
            try {
                bringIntoViewRequester.bringIntoViewCentered(itemCoordinates)
            } catch (_: Exception) {}

            highlightAlpha.animateTo(1f, tween(200, easing = LinearEasing))
            highlightAlpha.animateTo(0f, tween(200, easing = LinearEasing))
            highlightAlpha.animateTo(1f, tween(200, easing = LinearEasing))
            highlightAlpha.animateTo(0f, tween(200, easing = LinearEasing))
            highlightAlpha.animateTo(1f, tween(200, easing = LinearEasing))
            delay(1200)
            highlightAlpha.animateTo(0f, tween(500, easing = FastOutSlowInEasing))
            SettingsHighlightManager.clearHighlight(highlightKey)
        }
    }

    val animatedContainerColor = if (highlightAlpha.value > 0f) {
        lerp(baseColor, highlightedBaseColor, highlightAlpha.value)
    } else {
        baseColor
    }

    val onToggleOrClick: () -> Unit = {
        haptics.perform(if (hasSwitch && onClick == null) HapticKind.UI else HapticKind.MEDIUM)
        if (hasSwitch && onSwitchChange != null && onClick == null) {
            onSwitchChange(!switchState)
        } else if (onClick != null) {
            onClick()
        }
    }

    Card(
        onClick = { onToggleOrClick() },
        enabled = enabled && (onClick != null || hasSwitch),
        colors = CardDefaults.cardColors(
            containerColor = animatedContainerColor,
            disabledContainerColor = animatedContainerColor,
            disabledContentColor = MaterialTheme.colorScheme.onSurface
        ),
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .bringIntoViewRequester(bringIntoViewRequester)
            .onGloballyPositioned { itemCoordinates = it },
        interactionSource = interactionSource
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null || iconRes != null) {
                Surface(
                    modifier = Modifier.size(42.dp),
                    shape = iconShape,
                    color = iconContainerColor ?: MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (iconRes != null) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(iconRes),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = iconTint ?: MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        } else if (icon != null) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = iconTint ?: MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(16.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = titleColor
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (hasSlider && onSliderChange != null) {
                    Spacer(Modifier.height(8.dp))
                    Slider(
                        value = sliderValue,
                        onValueChange = onSliderChange,
                        valueRange = sliderRange,
                        modifier = Modifier.fillMaxWidth().padding(end = 16.dp)
                    )
                }
            }

            if (trailingText != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = trailingText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(0.4f, fill = false)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            if (trailingContent != null) {
                Spacer(modifier = Modifier.width(8.dp))
                trailingContent()
            }

            if (hasSwitch && onSwitchChange != null) {
                SettingsSwitch(
                    checked = switchState,
                    onCheckedChange = if (enabled) { { onSwitchChange(it) } } else null,
                    enabled = enabled,
                    interactionSource = interactionSource
                )
            } else if (onClick != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
            }
        }
    }
}

/**
 * The settings' switch: a check or a cross in the thumb, so its state reads without relying on colour.
 *
 * [enabled] is separate from [onCheckedChange] on purpose. A Material `Switch` derives its enabled
 * state from whether it has a callback, so a switch that is *shown* but whose row owns the click
 * would render greyed out. Passing `enabled = true` alongside a null callback is how a row keeps a
 * live-looking switch while the row stays the single click target — which is the Material pattern
 * for a list item that toggles, and the only arrangement in which a click cannot fire twice.
 */
@Composable
fun SettingsSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    colors: SwitchColors? = null,
    checkedIconTint: Color = MaterialTheme.colorScheme.primary,
) {
    val haptics = rememberAppHaptics()
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange?.let { callback ->
            { checkedNow ->
                haptics.perform(HapticKind.UI)
                callback(checkedNow)
            }
        },
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier,
        thumbContent = {
            if (checked) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                    tint = checkedIconTint
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                    tint = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            }
        },
        colors = colors ?: SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
            checkedTrackColor = MaterialTheme.colorScheme.primary,
            uncheckedThumbColor = MaterialTheme.colorScheme.outline,
            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant
        )
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScaffold(
    title: String,
    onBackClick: () -> Unit,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    if (com.alananasss.kittytune.ui.design.miuixEnabled(com.alananasss.kittytune.ui.design.MiuixComponent.SETTINGS)) {
        MiuixSettingsScaffold(title, onBackClick, subtitle, actions, content)
        return
    }
    val windowSizeInfo = rememberWindowSizeInfo()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val haptics = rememberAppHaptics()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            SettingsTopAppBar(
                title = title,
                subtitle = subtitle,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = {
                            haptics.perform(HapticKind.LIGHT)
                            onBackClick()
                        },
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.btn_back))
                    }
                },
                actions = actions,
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (windowSizeInfo.isTablet) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                ) {
                    content(padding)
                }
            }
        } else {
            content(padding)
        }
    }
}

@Composable
fun SplitSettingsItem(
    shape: Shape,
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    switchState: Boolean,
    onSwitchChange: (Boolean) -> Unit,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    highlightKey: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = rememberAppHaptics()

    val isHighlighted = SettingsHighlightManager.isHighlighted(highlightKey)
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val highlightAlpha = remember { Animatable(0f) }
    var itemCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlightOverlay = remember(primaryColor) { primaryColor.copy(alpha = 0.26f) }
    val highlightedBaseColor = remember(highlightOverlay, baseColor) { highlightOverlay.compositeOver(baseColor) }

    val isScrolling = SettingsHighlightManager.isScrollingToTarget

    LaunchedEffect(isHighlighted, isScrolling) {
        if (isHighlighted) {
            if (isScrolling) {
                delay(900)
                SettingsHighlightManager.isScrollingToTarget = false
            }
            delay(150)
            try {
                bringIntoViewRequester.bringIntoViewCentered(itemCoordinates)
            } catch (_: Exception) {}

            highlightAlpha.animateTo(1f, tween(200, easing = LinearEasing))
            highlightAlpha.animateTo(0f, tween(200, easing = LinearEasing))
            highlightAlpha.animateTo(1f, tween(200, easing = LinearEasing))
            highlightAlpha.animateTo(0f, tween(200, easing = LinearEasing))
            highlightAlpha.animateTo(1f, tween(200, easing = LinearEasing))
            delay(1200)
            highlightAlpha.animateTo(0f, tween(500, easing = FastOutSlowInEasing))
            SettingsHighlightManager.clearHighlight(highlightKey)
        }
    }

    val animatedContainerColor = if (highlightAlpha.value > 0f) {
        lerp(baseColor, highlightedBaseColor, highlightAlpha.value)
    } else {
        baseColor
    }

    Card(
        onClick = {
            haptics.perform(HapticKind.MEDIUM)
            onClick()
        },
        colors = CardDefaults.cardColors(containerColor = animatedContainerColor),
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester)
            .onGloballyPositioned { itemCoordinates = it }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null) {
                    Surface(
                        modifier = Modifier.size(42.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = titleColor
                    )
                    if (subtitle != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
                Spacer(Modifier.width(8.dp))
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(32.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f))
            )

            Box(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                SettingsSwitch(
                    checked = switchState,
                    onCheckedChange = onSwitchChange
                )
            }
        }
    }
}
