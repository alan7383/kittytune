@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.alananasss.kittytune.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ViewWeek
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.HomeHeroAccent
import com.alananasss.kittytune.data.local.HomeHeroConfig
import com.alananasss.kittytune.data.local.HomeHeroShape
import com.alananasss.kittytune.data.local.HomeHeroShortcutStyle
import com.alananasss.kittytune.data.local.HomeHeroStyle
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.KittyModalBottomSheet
import com.alananasss.kittytune.ui.common.rememberAppHaptics
import com.alananasss.kittytune.ui.theme.ExpressiveFlexFonts
import com.alananasss.kittytune.ui.theme.animatePaletteColor
import java.time.LocalTime

/**
 * The Header tab of [HomeCustomizerScreen]: the live preview of the real hero, then style, avatar shape, accent,
 * shortcuts, the header's elements and the custom greeting. The preview only follows what is chosen, and its
 * height change is a plain tween, so the page under the finger never bounces.
 */
@Composable
internal fun HomeHeroCustomizerFields(
    config: HomeHeroConfig,
    greetingDraft: String,
    previewData: HomeHeroData,
    onConfigChange: (HomeHeroConfig) -> Unit,
    onGreetingDraftChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberAppHaptics()
    val scheme = MaterialTheme.colorScheme
    val palette = remember(config.accent, scheme) { resolveHeroPalette(config.accent, scheme) }
    val effectivePreview = remember(config, greetingDraft) {
        config.copy(customGreeting = greetingDraft)
    }
    fun update(transform: HomeHeroConfig.() -> HomeHeroConfig) {
        onConfigChange(config.transform())
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
            // Live preview hero slab
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(scheme.surfaceContainerLowest)
                    .padding(vertical = 8.dp),
            ) {
                HeroPreviewStage(data = previewData, config = effectivePreview)
            }

            // Style gallery (2×3 on phone, 3×2 on tablet)
            CustomizerSection(title = stringResource(R.string.home_hero_section_style)) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val cols = if (maxWidth >= 520.dp) 3 else 2
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HomeHeroStyle.entries.chunked(cols).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { style ->
                                    HeroStylePresetCard(
                                        style = style,
                                        selected = config.style == style,
                                        palette = palette,
                                        avatarShape = config.avatarShape,
                                        onClick = {
                                            haptics.perform(HapticKind.LIGHT)
                                            update { copy(style = style) }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }

            // Avatar shape (4×3 or 6×2 balanced)
            CustomizerSection(title = stringResource(R.string.home_hero_section_shape)) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val cols = if (maxWidth >= 420.dp) 6 else 4
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(scheme.surfaceContainer)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HomeHeroShape.entries.chunked(cols).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { shape ->
                                    ShapeSwatchCell(
                                        heroShape = shape,
                                        selected = config.avatarShape == shape,
                                        palette = palette,
                                        onClick = {
                                            haptics.perform(HapticKind.LIGHT)
                                            update { copy(avatarShape = shape) }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }

            // Accent family
            CustomizerSection(title = stringResource(R.string.home_hero_section_accent)) {
                ExpressiveConnectedButtonGroup(
                    options = HomeHeroAccent.entries,
                    selectedOption = config.accent,
                    onOptionSelected = { accent -> update { copy(accent = accent) } },
                    fillMaxWidth = true,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                    uncheckedContainerColor = scheme.surfaceContainer,
                    checkedContainerColor = scheme.secondaryContainer,
                    checkedContentColor = scheme.onSecondaryContainer,
                    iconProvider = { accent ->
                        Box(Modifier.size(9.dp).clip(CircleShape).background(resolveHeroPalette(accent, scheme).accent))
                    },
                    labelProvider = { accent ->
                        Text(
                            text = stringResource(accent.titleRes()),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }

            // Shortcuts layout
            CustomizerSection(title = stringResource(R.string.home_hero_section_shortcuts)) {
                ExpressiveConnectedButtonGroup(
                    options = HomeHeroShortcutStyle.entries,
                    selectedOption = config.shortcutStyle,
                    onOptionSelected = { s -> update { copy(shortcutStyle = s) } },
                    fillMaxWidth = true,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                    uncheckedContainerColor = scheme.surfaceContainer,
                    checkedContainerColor = scheme.secondaryContainer,
                    checkedContentColor = scheme.onSecondaryContainer,
                    labelProvider = { s ->
                        Text(
                            text = stringResource(s.titleRes()),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }

            // Feature toggle tiles (2×3)
            CustomizerSection(title = stringResource(R.string.home_hero_section_elements)) {
                val toggles = listOf(
                    HeroToggleSpec(stringResource(R.string.home_hero_toggle_avatar), Icons.Rounded.AccountCircle, MaterialShapes.Cookie9Sided, config.showAvatar) {
                        haptics.perform(HapticKind.LIGHT); update { copy(showAvatar = it) }
                    },
                    HeroToggleSpec(stringResource(R.string.home_hero_toggle_date), Icons.Rounded.CalendarMonth, MaterialShapes.Clover4Leaf, config.showDate) {
                        haptics.perform(HapticKind.LIGHT); update { copy(showDate = it) }
                    },
                    HeroToggleSpec(stringResource(R.string.home_hero_toggle_clock), Icons.Rounded.Schedule, MaterialShapes.Sunny, config.showClock) {
                        haptics.perform(HapticKind.LIGHT); update { copy(showClock = it) }
                    },
                    HeroToggleSpec(stringResource(R.string.home_hero_toggle_greeting), Icons.Rounded.WavingHand, MaterialShapes.Flower, config.showGreeting) {
                        haptics.perform(HapticKind.LIGHT); update { copy(showGreeting = it) }
                    },
                    HeroToggleSpec(stringResource(R.string.home_hero_toggle_week), Icons.Rounded.ViewWeek, MaterialShapes.Cookie12Sided, config.showWeekStrip) {
                        haptics.perform(HapticKind.LIGHT); update { copy(showWeekStrip = it) }
                    },
                    HeroToggleSpec(stringResource(R.string.home_hero_toggle_ornament), Icons.Rounded.AutoAwesome, MaterialShapes.SoftBurst, config.showOrnament) {
                        haptics.perform(HapticKind.LIGHT); update { copy(showOrnament = it) }
                    },
                )
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val cols = if (maxWidth >= 560.dp) 3 else 2
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        toggles.chunked(cols).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { spec -> HeroFeatureToggleTile(spec, Modifier.weight(1f)) }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }

            // Custom greeting input
            if (config.showGreeting) {
                val autoPlaceholder = resolveGreetingLine(
                    customGreeting = "",
                    hourOfDay = (previewData.nowTime ?: LocalTime.now()).hour,
                    morning = stringResource(R.string.home_greeting_morning),
                    afternoon = stringResource(R.string.home_greeting_afternoon),
                    evening = stringResource(R.string.home_greeting_evening),
                    appendComma = false,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(scheme.surfaceContainerHigh)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.size(36.dp).clip(MaterialShapes.Gem.toShape()).background(scheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Edit, null, tint = scheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.home_hero_custom_greeting_label),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurfaceVariant,
                        )
                        BasicTextField(
                            value = greetingDraft,
                            onValueChange = { raw ->
                                val clipped = raw.replace('\n', ' ').take(HomeHeroConfig.MAX_CUSTOM_GREETING_LENGTH)
                                onGreetingDraftChange(clipped)
                                update { copy(customGreeting = clipped) }
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = scheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            cursorBrush = SolidColor(scheme.secondary),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (greetingDraft.isEmpty()) {
                                    Text(
                                        text = autoPlaceholder,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                inner()
                            },
                        )
                    }
                    if (greetingDraft.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                onGreetingDraftChange("")
                                update { copy(customGreeting = "") }
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

@Composable
internal fun CustomizerSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp),
        )
        content()
    }
}

private data class HeroToggleSpec(
    val title: String,
    val icon: ImageVector,
    val activePolygon: RoundedPolygon,
    val checked: Boolean,
    val onToggle: (Boolean) -> Unit,
)

@Composable
private fun HeroFeatureToggleTile(
    spec: HeroToggleSpec,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = animatePaletteColor(
        selected = spec.checked,
        selectedColor = scheme.secondaryContainer,
        unselectedColor = scheme.surfaceContainer,
        animationSpec = tween(160),
        label = "heroToggleBg",
    )
    val fg by animateColorAsState(if (spec.checked) scheme.onSecondaryContainer else scheme.onSurface, tween(160), label = "heroToggleFg")
    val iconBg by animateColorAsState(if (spec.checked) scheme.secondary else scheme.surfaceContainerHighest, tween(160), label = "heroToggleIconBg")
    val iconFg by animateColorAsState(if (spec.checked) scheme.onSecondary else scheme.onSurfaceVariant, tween(160), label = "heroToggleIconFg")
    val iconShape = rememberMorphingPolygonShape(MaterialShapes.Circle, spec.activePolygon, spec.checked)

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = ripple()) {
                spec.onToggle(!spec.checked)
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(Modifier.size(34.dp).clip(iconShape).background(iconBg), contentAlignment = Alignment.Center) {
                Icon(spec.icon, contentDescription = null, tint = iconFg, modifier = Modifier.size(18.dp))
            }
            // The tile owns the click; the switch only shows the state, so a tap never fires twice.
            HomeCustomizerSwitch(checked = spec.checked, onCheckedChange = null)
        }
        Text(
            text = spec.title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ShapeSwatchCell(
    heroShape: HomeHeroShape,
    selected: Boolean,
    palette: HomeHeroPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = animatePaletteColor(
        selected = selected,
        selectedColor = scheme.secondaryContainer,
        unselectedColor = scheme.surfaceContainerHigh,
        animationSpec = tween(130),
        label = "shapeSwatchBg",
    )
    val glyphColor by animateColorAsState(
        if (selected) palette.accent else scheme.onSurfaceVariant.copy(alpha = 0.72f),
        tween(130),
        label = "shapeGlyphColor",
    )
    Box(modifier.height(50.dp).padding(1.dp), contentAlignment = Alignment.Center) {
        if (selected) {
            HeroSelectionRing(
                color = scheme.secondary,
                cornerRadius = 16.dp,
                strokeWidth = 2.dp,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(bg)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = ripple(), onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(26.dp).clip(heroShape.toPolygon().toShape()).background(glyphColor))
        }
    }
}

@Composable
private fun HeroStylePresetCard(
    style: HomeHeroStyle,
    selected: Boolean,
    palette: HomeHeroPalette,
    avatarShape: HomeHeroShape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val pillBg = animatePaletteColor(
        selected = selected,
        selectedColor = scheme.secondaryContainer,
        unselectedColor = scheme.surfaceContainerHigh,
        animationSpec = tween(140),
        label = "presetPillBg",
    )
    val pillFg = if (selected) scheme.onSecondaryContainer else scheme.onSurface

    Box(modifier.height(102.dp)) {
        if (selected) {
            HeroSelectionRing(
                color = scheme.secondary,
                cornerRadius = 22.dp,
                strokeWidth = 2.5.dp,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(scheme.surfaceContainer)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = ripple(), onClick = onClick),
        ) {
            HeroStyleMiniature(
                style = style,
                palette = palette,
                avatarShape = avatarShape,
                modifier = Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 28.dp),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp)
                    .height(22.dp)
                    .clip(CircleShape)
                    .background(pillBg)
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (selected) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = pillFg, modifier = Modifier.size(12.dp))
                }
                Text(
                    text = stringResource(style.titleRes()),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = pillFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun HeroStyleMiniature(
    style: HomeHeroStyle,
    palette: HomeHeroPalette,
    avatarShape: HomeHeroShape,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val lineStrong = scheme.onSurface.copy(alpha = 0.78f)
    val lineSoft = scheme.onSurfaceVariant.copy(alpha = 0.36f)
    val tile = scheme.surfaceContainerHighest
    val shape = avatarShape.toPolygon().toShape()

    when (style) {
        HomeHeroStyle.CLASSIC -> Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(26.dp).clip(shape).background(palette.accent))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.width(24.dp).height(4.dp).clip(CircleShape).background(palette.accent))
                    Box(Modifier.width(36.dp).height(5.dp).clip(CircleShape).background(lineSoft))
                    Box(Modifier.width(30.dp).height(7.dp).clip(CircleShape).background(lineStrong))
                }
            }
            Column(Modifier.weight(0.9f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(topStart = 6.dp, topEnd = 2.dp, bottomStart = 2.dp, bottomEnd = 2.dp)).background(tile))
                    Box(Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(topStart = 2.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp)).background(tile))
                }
                Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp, bottomStart = 6.dp, bottomEnd = 6.dp)).background(palette.container))
            }
        }
        HomeHeroStyle.SHAPES -> Box(modifier.clip(RoundedCornerShape(12.dp)).background(tile)) {
            Box(
                Modifier.align(Alignment.BottomEnd).offset(x = 10.dp, y = 10.dp).size(48.dp)
                    .clip(MaterialShapes.Clover4Leaf.toShape()).background(palette.accent),
            )
            Column(Modifier.padding(7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.width(48.dp).height(7.dp).clip(CircleShape).background(lineStrong))
                Box(Modifier.width(34.dp).height(6.dp).clip(CircleShape).background(palette.pill))
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(7) { i ->
                        Box(
                            Modifier.size(if (i == 4) 7.dp else 4.dp)
                                .clip(if (i == 4) MaterialShapes.Sunny.toShape() else CircleShape)
                                .background(if (i == 4) palette.accent else if (i < 4) lineStrong.copy(alpha = 0.5f) else lineSoft),
                        )
                    }
                }
            }
        }
        HomeHeroStyle.EDITORIAL -> Column(
            modifier.clip(RoundedCornerShape(12.dp)).background(tile).padding(7.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(28.dp).height(3.dp).clip(CircleShape).background(lineSoft))
                Box(Modifier.size(11.dp).clip(shape).background(palette.container))
            }
            Text("KITTY", fontFamily = ExpressiveFlexFonts.editorialItalic, fontSize = 15.sp, fontWeight = FontWeight.Black, color = palette.accent, maxLines = 1)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.weight(1f).height(3.5.dp).clip(CircleShape).background(lineSoft))
                Box(Modifier.weight(1f).height(3.5.dp).clip(CircleShape).background(lineSoft))
            }
        }
        HomeHeroStyle.BENTO -> Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.weight(1.35f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(tile).padding(7.dp), contentAlignment = Alignment.CenterStart) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(20.dp).clip(shape).background(palette.accent))
                    Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                        Box(Modifier.width(22.dp).height(3.5.dp).clip(CircleShape).background(lineSoft))
                        Box(Modifier.width(30.dp).height(6.dp).clip(CircleShape).background(lineStrong))
                    }
                }
            }
            Box(Modifier.weight(0.8f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(palette.container), contentAlignment = Alignment.Center) {
                Box(Modifier.size(26.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(palette.accent))
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).width(22.dp).height(5.dp).clip(CircleShape).background(palette.pill))
            }
        }
        HomeHeroStyle.COMPACT -> Column(modifier, verticalArrangement = Arrangement.Center) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(14.dp).clip(shape).background(palette.accent))
                Box(Modifier.width(38.dp).height(5.dp).clip(CircleShape).background(lineStrong))
                Spacer(Modifier.weight(1f))
                Box(Modifier.width(20.dp).height(8.dp).clip(CircleShape).background(palette.container))
            }
            Spacer(Modifier.height(5.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.width(28.dp).height(10.dp).clip(CircleShape).background(tile))
                Box(Modifier.width(24.dp).height(10.dp).clip(CircleShape).background(tile))
                Box(Modifier.width(26.dp).height(10.dp).clip(CircleShape).background(palette.container))
            }
        }
    }
}

/**
 * The app's settings switch, with its check and cross, in the secondary tone the customizer uses for every
 * "on" state so it reads against secondary containers.
 */
@Composable
internal fun HomeCustomizerSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    com.alananasss.kittytune.ui.common.SettingsSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        checkedIconTint = scheme.secondary,
        colors = SwitchDefaults.colors(
            checkedThumbColor = scheme.onSecondary,
            checkedTrackColor = scheme.secondary,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = scheme.outline,
            uncheckedTrackColor = scheme.surfaceContainerHighest,
        ),
    )
}

/**
 * The live preview, on a stage as tall as the tallest header style.
 *
 * Each style has its own height (Compact is a third of Shapes), and the preview sits above everything else
 * on the tab. Sized to the style alone, picking a shorter one pulled the whole page up under the finger and
 * a taller one pushed it down: the gallery you had just tapped jumped away. The stage measures every style
 * with the current settings and keeps the tallest height, so a style change only animates inside it.
 */
@Composable
internal fun HeroPreviewStage(
    data: HomeHeroData,
    config: HomeHeroConfig,
    modifier: Modifier = Modifier,
) {
    SubcomposeLayout(modifier.fillMaxWidth()) { constraints ->
        val loose = constraints.copy(minHeight = 0)
        var tallest = 0
        for (style in HomeHeroStyle.entries) {
            val probe = config.copy(style = style)
            subcompose("measure_${style.name}") {
                HomeHeroBannerContent(data = data, config = probe, isPreview = true)
            }.forEach { tallest = maxOf(tallest, it.measure(loose).height) }
        }
        val live = subcompose("live") {
            HomeHeroBannerContent(data = data, config = config, isPreview = true)
        }.map { it.measure(loose) }
        val height = maxOf(tallest, live.maxOfOrNull { it.height } ?: 0)
        layout(constraints.maxWidth, height) {
            live.forEach { it.place(0, (height - it.height) / 2) }
        }
    }
}
