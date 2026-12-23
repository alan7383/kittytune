@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.alananasss.kittytune.ui.home

import androidx.annotation.StringRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.HomeHeroAccent
import com.alananasss.kittytune.data.local.HomeHeroShape
import com.alananasss.kittytune.data.local.HomeHeroShortcutStyle
import com.alananasss.kittytune.data.local.HomeHeroStyle
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.pressScale
import com.alananasss.kittytune.ui.theme.animatePaletteColor
import com.alananasss.kittytune.utils.LocaleUtils
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

/** Pure presentation model so the live Home screen and the customizer sheet render one real composable. */
@Immutable
internal data class HomeHeroData(
    val username: String,
    val avatarUrl: String?,
    val bannerUrl: String?,
    val verified: Boolean = false,
    val shortcuts: List<HomeHeroShortcutItem> = emptyList(),
    val shortcutColumns: Int = 2,
    val likedCount: Int = 0,
    val currentTrackTitle: String? = null,
    val currentTrackArtwork: String? = null,
    val isPlaying: Boolean = false,
    val nowDate: LocalDate? = null,
    val nowTime: LocalTime? = null,
)

@Immutable
internal data class HomeHeroShortcutItem(
    val key: String,
    val title: String,
    val artworkUrl: String?,
    val isCircle: Boolean = false,
    val isAction: Boolean = false,
    val placeholderIcon: ImageVector? = null,
    val onClick: (() -> Unit)? = null,
    val onLongClick: (() -> Unit)? = null,
)

/** Strictly paired tonal palette — content always reads the matching `on*` role of its container. */
@Immutable
internal data class HomeHeroPalette(
    val accent: Color,
    val onAccent: Color,
    val container: Color,
    val onContainer: Color,
    val pill: Color,
    val onPill: Color,
    val ring: Color,
    val cardSurface: Color,
    val onCardSurface: Color,
    val onCardSubtle: Color,
)

internal fun resolveHeroPalette(accent: HomeHeroAccent, scheme: ColorScheme): HomeHeroPalette = when (accent) {
    HomeHeroAccent.PRIMARY -> HomeHeroPalette(
        accent = scheme.primary,
        onAccent = scheme.onPrimary,
        container = scheme.primaryContainer,
        onContainer = scheme.onPrimaryContainer,
        pill = scheme.secondaryContainer,
        onPill = scheme.onSecondaryContainer,
        ring = scheme.primaryContainer,
        cardSurface = scheme.surfaceContainer,
        onCardSurface = scheme.onSurface,
        onCardSubtle = scheme.onSurfaceVariant,
    )
    HomeHeroAccent.SECONDARY -> HomeHeroPalette(
        accent = scheme.secondary,
        onAccent = scheme.onSecondary,
        container = scheme.secondaryContainer,
        onContainer = scheme.onSecondaryContainer,
        pill = scheme.tertiaryContainer,
        onPill = scheme.onTertiaryContainer,
        ring = scheme.secondaryContainer,
        cardSurface = scheme.surfaceContainer,
        onCardSurface = scheme.onSurface,
        onCardSubtle = scheme.onSurfaceVariant,
    )
    HomeHeroAccent.TERTIARY -> HomeHeroPalette(
        accent = scheme.tertiary,
        onAccent = scheme.onTertiary,
        container = scheme.tertiaryContainer,
        onContainer = scheme.onTertiaryContainer,
        pill = scheme.secondaryContainer,
        onPill = scheme.onSecondaryContainer,
        ring = scheme.tertiaryContainer,
        cardSurface = scheme.surfaceContainer,
        onCardSurface = scheme.onSurface,
        onCardSubtle = scheme.onSurfaceVariant,
    )
    HomeHeroAccent.NEUTRAL -> HomeHeroPalette(
        accent = scheme.onSurface,
        onAccent = scheme.surface,
        container = scheme.surfaceContainerHighest,
        onContainer = scheme.onSurface,
        pill = scheme.surfaceContainerHigh,
        onPill = scheme.onSurface,
        ring = scheme.surfaceContainerHighest,
        cardSurface = scheme.surfaceContainer,
        onCardSurface = scheme.onSurface,
        onCardSubtle = scheme.onSurfaceVariant,
    )
}

internal fun HomeHeroShape.toPolygon(): RoundedPolygon = when (this) {
    HomeHeroShape.COOKIE_9 -> MaterialShapes.Cookie9Sided
    HomeHeroShape.COOKIE_12 -> MaterialShapes.Cookie12Sided
    HomeHeroShape.COOKIE_7 -> MaterialShapes.Cookie7Sided
    HomeHeroShape.COOKIE_4 -> MaterialShapes.Cookie4Sided
    HomeHeroShape.CLOVER_4 -> MaterialShapes.Clover4Leaf
    HomeHeroShape.SUNNY -> MaterialShapes.Sunny
    HomeHeroShape.FLOWER -> MaterialShapes.Flower
    HomeHeroShape.SOFT_BURST -> MaterialShapes.SoftBurst
    HomeHeroShape.PUFFY -> MaterialShapes.Puffy
    HomeHeroShape.GEM -> MaterialShapes.Gem
    HomeHeroShape.HEART -> MaterialShapes.Heart
    HomeHeroShape.CIRCLE -> MaterialShapes.Circle
}

internal fun HomeHeroShape.activePolygon(): RoundedPolygon = when (this) {
    HomeHeroShape.COOKIE_9 -> MaterialShapes.Cookie12Sided
    HomeHeroShape.COOKIE_12 -> MaterialShapes.Cookie9Sided
    HomeHeroShape.COOKIE_7 -> MaterialShapes.Cookie12Sided
    HomeHeroShape.COOKIE_4 -> MaterialShapes.Clover4Leaf
    HomeHeroShape.CLOVER_4 -> MaterialShapes.Clover8Leaf
    HomeHeroShape.SUNNY -> MaterialShapes.VerySunny
    HomeHeroShape.FLOWER -> MaterialShapes.SoftBurst
    HomeHeroShape.SOFT_BURST -> MaterialShapes.Flower
    HomeHeroShape.PUFFY -> MaterialShapes.PuffyDiamond
    HomeHeroShape.GEM -> MaterialShapes.Pentagon
    HomeHeroShape.HEART -> MaterialShapes.Cookie6Sided
    HomeHeroShape.CIRCLE -> MaterialShapes.Cookie12Sided
}

@StringRes
internal fun HomeHeroStyle.titleRes(): Int = when (this) {
    HomeHeroStyle.CLASSIC -> R.string.home_hero_style_classic
    HomeHeroStyle.SHAPES -> R.string.home_hero_style_shapes
    HomeHeroStyle.EDITORIAL -> R.string.home_hero_style_editorial
    HomeHeroStyle.BENTO -> R.string.home_hero_style_bento
    HomeHeroStyle.COMPACT -> R.string.home_hero_style_compact
}

@StringRes
internal fun HomeHeroStyle.descRes(): Int = when (this) {
    HomeHeroStyle.CLASSIC -> R.string.home_hero_style_classic_desc
    HomeHeroStyle.SHAPES -> R.string.home_hero_style_shapes_desc
    HomeHeroStyle.EDITORIAL -> R.string.home_hero_style_editorial_desc
    HomeHeroStyle.BENTO -> R.string.home_hero_style_bento_desc
    HomeHeroStyle.COMPACT -> R.string.home_hero_style_compact_desc
}

@StringRes
internal fun HomeHeroAccent.titleRes(): Int = when (this) {
    HomeHeroAccent.PRIMARY -> R.string.home_hero_accent_primary
    HomeHeroAccent.SECONDARY -> R.string.home_hero_accent_secondary
    HomeHeroAccent.TERTIARY -> R.string.home_hero_accent_tertiary
    HomeHeroAccent.NEUTRAL -> R.string.home_hero_accent_neutral
}

@StringRes
internal fun HomeHeroShortcutStyle.titleRes(): Int = when (this) {
    HomeHeroShortcutStyle.GROUPED -> R.string.home_hero_shortcuts_grouped
    HomeHeroShortcutStyle.PILLS -> R.string.home_hero_shortcuts_pills
    HomeHeroShortcutStyle.CARDS -> R.string.home_hero_shortcuts_cards
    HomeHeroShortcutStyle.HIDDEN -> R.string.home_hero_shortcuts_hidden
}

internal class HeroMorphShape(
    private val morph: Morph,
    private val progress: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val dim = minOf(size.width, size.height)
        val ox = (size.width - dim) / 2f
        val oy = (size.height - dim) / 2f
        val path = Path()
        var started = false
        for (cubic in morph.asCubics(progress)) {
            if (!started) {
                path.moveTo(ox + cubic.anchor0X * dim, oy + cubic.anchor0Y * dim)
                started = true
            }
            path.cubicTo(
                ox + cubic.control0X * dim, oy + cubic.control0Y * dim,
                ox + cubic.control1X * dim, oy + cubic.control1Y * dim,
                ox + cubic.anchor1X * dim, oy + cubic.anchor1Y * dim,
            )
        }
        path.close()
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean =
        other is HeroMorphShape && other.morph === morph && other.progress == progress

    override fun hashCode(): Int = 31 * System.identityHashCode(morph) + progress.hashCode()
}

/** Smoothly morphs between two normalized [RoundedPolygon]s using a spring curve, delegating directly at rest. */
@Composable
internal fun rememberMorphingPolygonShape(
    from: RoundedPolygon,
    to: RoundedPolygon,
    active: Boolean,
): Shape {
    val progress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "heroShapeMorph",
    )
    if (progress <= 0.002f) return from.toShape()
    if (progress >= 0.998f) return to.toShape()
    val morph = remember(from, to) { Morph(from, to) }
    return remember(morph, progress) { HeroMorphShape(morph, progress) }
}

/** Profile avatar cut to the chosen Material shape; keeps its exact silhouette on press. */
@Composable
internal fun MorphingHeroAvatar(
    avatarUrl: String?,
    heroShape: HomeHeroShape,
    ringColor: Color,
    size: Dp,
    ringWidth: Dp,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val interactive = onClick != null || onLongClick != null
    val scale by animateFloatAsState(
        targetValue = if (pressed && interactive) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "heroAvatarScale",
    )
    val shape = heroShape.toPolygon().toShape()
    Box(
        modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(ringColor)
            .let { m ->
                if (onClick != null || onLongClick != null) {
                    m.combinedClickable(
                        interactionSource = interaction,
                        indication = ripple(),
                        onClick = { onClick?.invoke() },
                        onLongClick = onLongClick,
                    )
                } else m
            },
        contentAlignment = Alignment.Center,
    ) {
        val innerSize = (size - ringWidth * 2).coerceAtLeast(12.dp)
        if (!avatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = stringResource(R.string.nav_profile),
                error = painterResource(R.drawable.ic_default_user_artwork_placeholder_round),
                fallback = painterResource(R.drawable.ic_default_user_artwork_placeholder_round),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(innerSize)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
        } else {
            Image(
                painter = painterResource(R.drawable.ic_default_user_artwork_placeholder_round),
                contentDescription = stringResource(R.string.nav_profile),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(innerSize)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
        }
    }
}

/**
 * The first day of the week, from the phone's region, not the app's language.
 *
 * Weeks start on Sunday in the US and on Monday in France whatever language the app is shown in: someone in
 * France with the app in English expects Saturday as the sixth day, not the last. The app's own locale only
 * decides when the phone gives no region.
 */
internal fun resolveFirstDayOfWeek(
    locale: Locale,
    regionLocale: Locale = com.alananasss.kittytune.utils.LocaleUtils.getSystemLocale(),
): DayOfWeek = when {
    regionLocale.country.isNotEmpty() -> WeekFields.of(regionLocale).firstDayOfWeek
    locale.country.isNotEmpty() -> WeekFields.of(locale).firstDayOfWeek
    else -> DayOfWeek.MONDAY
}

/**
 * Seven-day week strip borrowed from ii-p3drovfx's `DateShapesWidget`:
 * past days are filled muted dots, today is a Sunny burst in the accent role, future days are faint tonal dots.
 */
@Composable
internal fun WeekShapeStrip(
    today: LocalDate,
    locale: Locale,
    palette: HomeHeroPalette,
    modifier: Modifier = Modifier,
    dotSize: Dp = 10.dp,
    todaySize: Dp = 20.dp,
    spacing: Dp = 6.dp,
) {
    val firstDay = remember(locale) { resolveFirstDayOfWeek(locale) }
    val days = remember(today, firstDay) {
        val diff = ((today.dayOfWeek.value - firstDay.value) + 7) % 7
        val start = today.minusDays(diff.toLong())
        List(7) { start.plusDays(it.toLong()) }
    }
    val sunnyShape = MaterialShapes.Sunny.toShape()
    Row(
        modifier = modifier.height(todaySize),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        days.forEach { day ->
            when {
                day == today -> Box(Modifier.size(todaySize).clip(sunnyShape).background(palette.accent))
                day.isBefore(today) -> Box(Modifier.size(dotSize).clip(CircleShape).background(palette.onCardSubtle.copy(alpha = 0.62f)))
                else -> Box(Modifier.size(dotSize).clip(CircleShape).background(palette.onCardSubtle.copy(alpha = 0.30f)))
            }
        }
    }
}

/** Shared-height opaque tonal pill chip. */
@Composable
internal fun HeroTonePill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
    height: Dp = 30.dp,
    leadingIcon: ImageVector? = null,
) {
    Row(
        modifier = modifier
            .height(height)
            .clip(CircleShape)
            .background(containerColor)
            .padding(horizontal = if (leadingIcon != null) 10.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, tint = contentColor, modifier = Modifier.size(14.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = contentColor.copy(alpha = 0.72f),
                maxLines = 1,
            )
        }
    }
}

/** Quick-access shortcuts rendered in the chosen layout (`GROUPED`, `PILLS`, or `CARDS`). */
@Composable
internal fun HeroShortcutsBlock(
    items: List<HomeHeroShortcutItem>,
    columns: Int,
    style: HomeHeroShortcutStyle,
    palette: HomeHeroPalette,
    avatarShape: HomeHeroShape,
    modifier: Modifier = Modifier,
    tileHeight: Dp = 60.dp,
    compactRow: Boolean = false,
) {
    if (style == HomeHeroShortcutStyle.HIDDEN || items.isEmpty()) return
    val gap = when (style) {
        HomeHeroShortcutStyle.GROUPED -> 4.dp
        HomeHeroShortcutStyle.PILLS -> 8.dp
        HomeHeroShortcutStyle.CARDS -> 10.dp
        HomeHeroShortcutStyle.HIDDEN -> 0.dp
    }
    if (compactRow) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { idx, item ->
                val shape = when (style) {
                    HomeHeroShortcutStyle.GROUPED -> shortcutTileShape(0, 0, idx, items.lastIndex, style)
                    HomeHeroShortcutStyle.PILLS -> CircleShape
                    HomeHeroShortcutStyle.CARDS -> RoundedCornerShape(16.dp)
                    HomeHeroShortcutStyle.HIDDEN -> CircleShape
                }
                CompactShortcutChip(item, shape, palette, avatarShape)
            }
        }
        return
    }
    val effectiveCols = columns.coerceIn(1, 4)
    val rows = items.chunked(effectiveCols)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        rows.forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEachIndexed { c, tile ->
                    val shape = shortcutTileShape(r, rows.lastIndex, c, row.lastIndex, style)
                    HeroShortcutTile(
                        tile = tile,
                        shape = shape,
                        style = style,
                        palette = palette,
                        avatarShape = avatarShape,
                        tileHeight = tileHeight,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size in 2 until effectiveCols) {
                    repeat(effectiveCols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

internal fun shortcutTileShape(
    r: Int,
    lastRow: Int,
    c: Int,
    lastCol: Int,
    style: HomeHeroShortcutStyle,
): Shape = when (style) {
    HomeHeroShortcutStyle.PILLS -> CircleShape
    HomeHeroShortcutStyle.CARDS -> RoundedCornerShape(20.dp)
    HomeHeroShortcutStyle.GROUPED -> {
        val outer = 22.dp
        val inner = 6.dp
        RoundedCornerShape(
            topStart = if (r == 0 && c == 0) outer else inner,
            topEnd = if (r == 0 && c == lastCol) outer else inner,
            bottomStart = if (r == lastRow && c == 0) outer else inner,
            bottomEnd = if (r == lastRow && c == lastCol) outer else inner,
        )
    }
    HomeHeroShortcutStyle.HIDDEN -> RoundedCornerShape(0.dp)
}

@Composable
private fun HeroShortcutTile(
    tile: HomeHeroShortcutItem,
    shape: Shape,
    style: HomeHeroShortcutStyle,
    palette: HomeHeroPalette,
    avatarShape: HomeHeroShape,
    tileHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val interactive = tile.onClick != null
    val bg = animatePaletteColor(
        selected = pressed && interactive,
        selectedColor = if (tile.isAction) palette.accent else scheme.surfaceContainerHighest,
        unselectedColor = if (tile.isAction) palette.container else scheme.surfaceContainer,
        animationSpec = tween(120),
        label = "shortcutTileBg",
    )
    val fg = when {
        !tile.isAction -> scheme.onSurface
        pressed && interactive -> palette.onAccent
        else -> palette.onContainer
    }
    val thumbSize = (tileHeight - 14.dp).coerceAtLeast(36.dp)
    val thumbShape = when {
        tile.isAction -> avatarShape.toPolygon().toShape()
        tile.isCircle || style == HomeHeroShortcutStyle.PILLS -> CircleShape
        else -> RoundedCornerShape(13.dp)
    }
    Row(
        modifier
            .height(tileHeight)
            .let { if (interactive) it.pressScale(interaction, pressedScale = 0.98f) else it }
            .clip(shape)
            .background(bg)
            .let { m ->
                val click = tile.onClick
                if (click != null) {
                    m.combinedClickable(
                        interactionSource = interaction,
                        indication = ripple(),
                        onClick = hapticAction(HapticKind.UI) { click() },
                        onLongClick = tile.onLongClick?.let { cb ->
                            {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                cb()
                            }
                        },
                    )
                } else m
            }
            .padding(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tile.isAction) {
            Box(
                Modifier.size(thumbSize).clip(thumbShape).background(fg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Favorite, null, tint = bg, modifier = Modifier.size(thumbSize * 0.46f))
            }
        } else if (tile.artworkUrl.isNullOrBlank() && tile.placeholderIcon != null) {
            Box(
                Modifier.size(thumbSize).clip(thumbShape).background(scheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(tile.placeholderIcon, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(thumbSize * 0.48f))
            }
        } else {
            AsyncImage(
                model = tile.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(thumbSize)
                    .clip(thumbShape)
                    .background(scheme.surfaceContainerHighest),
            )
        }
        Text(
            text = tile.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (tile.isAction) FontWeight.Bold else FontWeight.SemiBold,
            color = fg,
            maxLines = if (tile.isAction) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
    }
}

@Composable
private fun CompactShortcutChip(
    tile: HomeHeroShortcutItem,
    shape: Shape,
    palette: HomeHeroPalette,
    avatarShape: HomeHeroShape,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scheme = MaterialTheme.colorScheme
    val interactive = tile.onClick != null
    val bg = animatePaletteColor(
        selected = pressed && interactive,
        selectedColor = if (tile.isAction) palette.accent else scheme.surfaceContainerHighest,
        unselectedColor = if (tile.isAction) palette.container else scheme.surfaceContainer,
        animationSpec = tween(120),
        label = "compactShortcutBg",
    )
    val fg = when {
        !tile.isAction -> scheme.onSurface
        pressed && interactive -> palette.onAccent
        else -> palette.onContainer
    }
    Row(
        modifier = Modifier
            .height(42.dp)
            .let { if (interactive) it.pressScale(interaction, pressedScale = 0.97f) else it }
            .clip(shape)
            .background(bg)
            .let { m ->
                val click = tile.onClick
                if (click != null) {
                    m.combinedClickable(
                        interactionSource = interaction,
                        indication = ripple(),
                        onClick = hapticAction(HapticKind.UI) { click() },
                    )
                } else m
            }
            .padding(start = 6.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (tile.isAction) {
            Box(
                Modifier.size(30.dp).clip(avatarShape.toPolygon().toShape()).background(fg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Favorite, null, tint = bg, modifier = Modifier.size(15.dp))
            }
        } else if (tile.artworkUrl.isNullOrBlank() && tile.placeholderIcon != null) {
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(scheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(tile.placeholderIcon, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
            }
        } else {
            AsyncImage(
                model = tile.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(30.dp).clip(CircleShape).background(scheme.surfaceContainerHighest),
            )
        }
        Text(
            text = tile.title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (tile.isAction) FontWeight.Bold else FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Current local clock time, ticking strictly once per minute boundary and paused while backgrounded. */
@Composable
internal fun rememberLiveHeroTime(enabled: Boolean, fixed: LocalTime?): LocalTime {
    if (fixed != null) return fixed
    val lifecycleOwner = LocalLifecycleOwner.current
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(enabled, lifecycleOwner) {
        if (!enabled) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val current = LocalTime.now()
                now = current
                val millisToNextMinute = ((60 - current.second) * 1000L - current.nano / 1_000_000L).coerceAtLeast(250L)
                delay(millisToNextMinute)
            }
        }
    }
    return now
}

@Composable
internal fun rememberHeroLocale(): Locale {
    val context = LocalContext.current
    return remember(context) { LocaleUtils.getLocale(context) }
}

internal fun resolveGreetingLine(
    customGreeting: String,
    hourOfDay: Int,
    morning: String,
    afternoon: String,
    evening: String,
    appendComma: Boolean,
): String {
    val custom = customGreeting.trim()
    if (custom.isNotEmpty()) {
        if (!appendComma) return custom
        val last = custom.last()
        return if (last == ',' || last == '!' || last == '?' || last == ':' || last == '.' || last == '·') custom else "$custom,"
    }
    val base = when (hourOfDay) {
        in 5..11 -> morning
        in 12..17 -> afternoon
        else -> evening
    }
    return if (appendComma) "$base," else base
}

internal fun sampleHeroShortcuts(likedLabel: String): List<HomeHeroShortcutItem> = listOf(
    HomeHeroShortcutItem("sample_1", "Late Night Mix", null, placeholderIcon = Icons.AutoMirrored.Rounded.QueueMusic),
    HomeHeroShortcutItem("sample_2", "Daily Drive", null, placeholderIcon = Icons.Rounded.Album),
    HomeHeroShortcutItem("sample_3", "Focus Waves", null, placeholderIcon = Icons.Rounded.LibraryMusic),
    HomeHeroShortcutItem("sample_likes", likedLabel, null, isAction = true),
)

internal val TIME_24H_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun LocalDate.weekOfYear(locale: Locale): Int = get(WeekFields.of(locale).weekOfWeekBasedYear())

/** Offset selection ring standing cleanly outside the chosen preset or shape swatch. */
@Composable
internal fun HeroSelectionRing(
    color: Color,
    cornerRadius: Dp,
    strokeWidth: Dp = 2.5.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val r = cornerRadius.toPx()
        val sw = strokeWidth.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(sw / 2f, sw / 2f),
            size = Size(size.width - sw, size.height - sw),
            cornerRadius = CornerRadius(r, r),
            style = Stroke(width = sw),
        )
    }
}
