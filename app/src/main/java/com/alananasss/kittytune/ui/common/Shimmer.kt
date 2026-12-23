@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.common

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared tonal roles for Material 3 Expressive skeleton placeholders so every shimmer adapts
 * cleanly to dynamic colour, light/dark schemes, and the surface it sits on.
 */
enum class ShimmerTone {
    /** Standalone placeholders sitting directly on `background`, `surface`, or `surfaceContainerLow`. */
    Surface,
    /** Placeholders nested inside a `surfaceContainer` or `surfaceContainerHigh` card. */
    OnContainer,
    /** Expressive focal placeholders (cookie badges, primary action pills, liked tiles). */
    Accent,
    /** Softly recessed placeholder for subtle card backdrops (e.g. hero/poster fills). */
    Container,
}

private val LocalShimmerProgress = staticCompositionLocalOf<State<Float>?> { null }

private const val SHIMMER_PERIOD_MS = 1450

private class ShimmerOrigin(
    var x: Float = 0f,
    var y: Float = 0f,
    var rootWidth: Float = 0f,
    var rootHeight: Float = 0f,
)

@Composable
private fun rememberShimmerProgress(): State<Float> {
    val transition = rememberInfiniteTransition(label = "shimmer")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = SHIMMER_PERIOD_MS, easing = FastOutSlowInEasing),
        ),
        label = "shimmer_phase",
    )
}

/**
 * Runs a single shared shimmer sweep for an entire skeleton tree instead of creating one
 * infinite transition per placeholder, and hides placeholder nodes from accessibility services.
 */
@Composable
fun ShimmerHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val existing = LocalShimmerProgress.current
    if (existing != null) {
        Box(modifier = modifier.clearAndSetSemantics {}) { content() }
    } else {
        val progress = rememberShimmerProgress()
        CompositionLocalProvider(LocalShimmerProgress provides progress) {
            Box(modifier = modifier.clearAndSetSemantics {}) { content() }
        }
    }
}

/**
 * Draws a synchronized Material 3 tonal sheen sweeping diagonally across the window.
 *
 * The animation phase is read exclusively in [drawBehind], so advancing the sweep repaints the
 * placeholder without recomposing any composable. Coordinates are stored in a plain mutable
 * holder updated during layout so every shape on screen shares one continuous wave.
 */
fun Modifier.shimmerBackground(
    shape: Shape = RoundedCornerShape(12.dp),
    tone: ShimmerTone = ShimmerTone.Surface,
): Modifier = composed {
    val scheme = MaterialTheme.colorScheme
    val isLight = scheme.surface.luminance() > 0.5f
    val sheenTarget = if (isLight) Color.White else scheme.surfaceBright
    val (base, highlight) = when (tone) {
        ShimmerTone.Container -> {
            val b = scheme.surfaceContainer
            b to lerp(b, sheenTarget, if (isLight) 0.55f else 0.16f)
        }
        ShimmerTone.Surface -> {
            val b = lerp(scheme.surfaceContainerHigh, scheme.primaryContainer, 0.04f)
            b to lerp(b, sheenTarget, if (isLight) 0.72f else 0.28f)
        }
        ShimmerTone.OnContainer -> {
            val b = lerp(scheme.surfaceContainerHighest, scheme.primaryContainer, 0.05f)
            b to lerp(b, sheenTarget, if (isLight) 0.78f else 0.34f)
        }
        ShimmerTone.Accent -> {
            val b = lerp(scheme.surfaceContainerHighest, scheme.primaryContainer, if (isLight) 0.42f else 0.36f)
            b to lerp(b, sheenTarget, if (isLight) 0.68f else 0.36f)
        }
    }
    val progress = LocalShimmerProgress.current ?: rememberShimmerProgress()
    val origin = remember { ShimmerOrigin() }
    this
        .onGloballyPositioned { coords ->
            if (!coords.isAttached) return@onGloballyPositioned
            val pos = coords.positionInWindow()
            val root = coords.findRootCoordinates().size
            origin.x = pos.x
            origin.y = pos.y
            origin.rootWidth = root.width.toFloat()
            origin.rootHeight = root.height.toFloat()
        }
        .clip(shape)
        .drawBehind {
            val p = progress.value
            val band = 220.dp.toPx()
            val rootW = origin.rootWidth.takeIf { it > 0f } ?: maxOf(size.width, 412.dp.toPx())
            val rootH = origin.rootHeight.takeIf { it > 0f } ?: 0f
            val span = rootW + rootH * 0.22f
            val head = -band + p * (span + band * 2f)
            val localX = head - origin.x - origin.y * 0.22f
            val tiltY = size.height.coerceAtLeast(1f) * 0.35f + band * 0.22f
            drawRect(
                brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to base,
                        0.28f to base,
                        0.50f to highlight,
                        0.72f to base,
                        1.0f to base,
                    ),
                    start = Offset(localX - band, -tiltY * 0.25f),
                    end = Offset(localX + band, tiltY),
                    tileMode = TileMode.Clamp,
                )
            )
        }
}

// --- deterministic variation & M3 Expressive shapes ---

private val TITLE_FRACTIONS = floatArrayOf(0.68f, 0.54f, 0.78f, 0.61f, 0.49f, 0.73f, 0.57f, 0.66f)
private val SUBTITLE_FRACTIONS = floatArrayOf(0.42f, 0.34f, 0.48f, 0.37f, 0.31f, 0.45f, 0.39f, 0.36f)
private val CARD_TITLE_FRACTIONS = floatArrayOf(0.84f, 0.68f, 0.90f, 0.74f, 0.62f, 0.80f)
private val CARD_SUBTITLE_FRACTIONS = floatArrayOf(0.56f, 0.44f, 0.62f, 0.48f, 0.52f, 0.40f)

internal fun shimmerTitleFraction(index: Int): Float =
    TITLE_FRACTIONS[index.mod(TITLE_FRACTIONS.size)]

internal fun shimmerSubtitleFraction(index: Int): Float =
    SUBTITLE_FRACTIONS[index.mod(SUBTITLE_FRACTIONS.size)]

internal fun shimmerCardTitleFraction(index: Int): Float =
    CARD_TITLE_FRACTIONS[index.mod(CARD_TITLE_FRACTIONS.size)]

internal fun shimmerCardSubtitleFraction(index: Int): Float =
    CARD_SUBTITLE_FRACTIONS[index.mod(CARD_SUBTITLE_FRACTIONS.size)]

/** Mirrors the grouped-row corner radii used across Home and Artist pages (22 / 6 dp). */
fun shimmerGroupShape(
    index: Int,
    count: Int,
    outer: Dp = 22.dp,
    inner: Dp = 6.dp,
): Shape = when {
    count <= 1 -> RoundedCornerShape(outer)
    index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
    index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
    else -> RoundedCornerShape(inner)
}

@Composable
fun shimmerShelfBadgeShape(index: Int): Shape = when (index.mod(8)) {
    0 -> MaterialShapes.Cookie9Sided.toShape()
    1 -> MaterialShapes.Clover4Leaf.toShape()
    2 -> MaterialShapes.Sunny.toShape()
    3 -> MaterialShapes.Cookie6Sided.toShape()
    4 -> MaterialShapes.Pentagon.toShape()
    5 -> MaterialShapes.Flower.toShape()
    6 -> MaterialShapes.Gem.toShape()
    else -> MaterialShapes.SoftBurst.toShape()
}

@Composable
fun shimmerArtistBubbleShape(index: Int): Shape = when (index.mod(6)) {
    0 -> MaterialShapes.Cookie12Sided.toShape()
    1 -> MaterialShapes.Clover8Leaf.toShape()
    2 -> MaterialShapes.Sunny.toShape()
    3 -> MaterialShapes.Cookie9Sided.toShape()
    4 -> MaterialShapes.Flower.toShape()
    else -> MaterialShapes.VerySunny.toShape()
}

// --- basic building blocks ---

/** Pill-rounded text placeholder. Caller-supplied height overrides the default 14.dp. */
@Composable
fun ShimmerLine(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    tone: ShimmerTone = ShimmerTone.Surface,
) {
    Box(
        modifier = modifier
            .height(14.dp)
            .shimmerBackground(shape, tone)
    )
}

/** Generic rounded-box placeholder. */
@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    tone: ShimmerTone = ShimmerTone.Surface,
) {
    Box(
        modifier = modifier.shimmerBackground(shape, tone)
    )
}

/** Circular placeholder (avatars, icon buttons, trailing dots). */
@Composable
fun ShimmerCircle(
    size: Dp,
    modifier: Modifier = Modifier,
    tone: ShimmerTone = ShimmerTone.Surface,
) {
    Box(
        modifier = modifier
            .size(size)
            .shimmerBackground(CircleShape, tone)
    )
}

/** Pill placeholder (chips, fact pills, action buttons, duration tags). */
@Composable
fun ShimmerPill(
    width: Dp,
    height: Dp = 32.dp,
    modifier: Modifier = Modifier,
    tone: ShimmerTone = ShimmerTone.Surface,
) {
    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .shimmerBackground(CircleShape, tone)
    )
}

/** Placeholder clipped to an arbitrary Material 3 Expressive [shape]. */
@Composable
fun ShimmerShape(
    shape: Shape,
    modifier: Modifier = Modifier,
    tone: ShimmerTone = ShimmerTone.Accent,
) {
    Box(modifier = modifier.shimmerBackground(shape, tone))
}

/** Connected Play + Shuffle button-pair placeholder matching M3 Expressive button groups. */
@Composable
fun ShimmerConnectedButtons(
    height: Dp = 50.dp,
    leadingWidth: Dp = 116.dp,
    trailingWidth: Dp = 112.dp,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
) {
    val outer = height / 2
    val inner = 8.dp
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        ShimmerBox(
            modifier = (if (fillWidth) Modifier.weight(1f) else Modifier.width(leadingWidth)).height(height),
            shape = RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner),
            tone = ShimmerTone.Accent,
        )
        ShimmerBox(
            modifier = (if (fillWidth) Modifier.weight(1f) else Modifier.width(trailingWidth)).height(height),
            shape = RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer),
            tone = ShimmerTone.Surface,
        )
    }
}

// --- composite M3 Expressive skeletons ---

/** Matches `ShelfHeader`: a shaped Material badge, title, optional subtitle, and optional trailing pill. */
@Composable
fun ShimmerShelfHeader(
    modifier: Modifier = Modifier,
    badgeIndex: Int = 0,
    titleWidth: Dp = 176.dp,
    subtitleWidth: Dp? = null,
    showAction: Boolean = false,
    badgeSize: Dp = 38.dp,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShimmerShape(
            shape = shimmerShelfBadgeShape(badgeIndex),
            modifier = Modifier.size(badgeSize),
            tone = ShimmerTone.Accent,
        )
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ShimmerLine(Modifier.width(titleWidth).height(19.dp))
            if (subtitleWidth != null) {
                ShimmerLine(Modifier.width(subtitleWidth).height(12.dp))
            }
        }
        if (showAction) {
            Spacer(Modifier.weight(1f))
            ShimmerPill(width = 72.dp, height = 32.dp)
        }
    }
}

/** Matches Android's `TrackListItem` (88.dp row, 56.dp artwork, staggered pill lines, optional trailing dot). */
@Composable
fun TrackListItemShimmer(
    modifier: Modifier = Modifier,
    index: Int = 0,
    showRank: Boolean = false,
    showTrailing: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(88.dp)
            .padding(start = 16.dp, end = if (showTrailing) 8.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showRank) {
            Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                ShimmerLine(Modifier.width(18.dp).height(12.dp))
            }
            Spacer(Modifier.width(8.dp))
        }
        ShimmerBox(
            modifier = Modifier.size(56.dp),
            shape = RoundedCornerShape(8.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ShimmerLine(Modifier.fillMaxWidth(shimmerTitleFraction(index)).height(15.dp))
            ShimmerLine(Modifier.fillMaxWidth(shimmerSubtitleFraction(index)).height(12.dp))
        }
        if (showTrailing) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                ShimmerCircle(size = 20.dp)
            }
        }
    }
}

/** Matches grouped `ArtistTrackRow` / `WallRow`: `surfaceContainer` card with 22/6 dp corners. */
@Composable
fun GroupedTrackRowShimmer(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    showRank: Boolean = true,
    showDuration: Boolean = false,
    showTrailing: Boolean = true,
    outerRadius: Dp = 22.dp,
    innerRadius: Dp = 6.dp,
    artworkSize: Dp = 50.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
) {
    Surface(
        shape = shimmerGroupShape(index, count, outer = outerRadius, inner = innerRadius),
        color = containerColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = artworkSize + 16.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShimmerBox(
                modifier = Modifier.size(artworkSize),
                shape = RoundedCornerShape(14.dp),
                tone = ShimmerTone.OnContainer,
            )
            if (showRank) {
                Box(Modifier.width(34.dp), contentAlignment = Alignment.Center) {
                    ShimmerLine(Modifier.width(14.dp).height(13.dp), tone = ShimmerTone.OnContainer)
                }
            } else {
                Spacer(Modifier.width(12.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                ShimmerLine(Modifier.fillMaxWidth(shimmerTitleFraction(index)).height(14.dp), tone = ShimmerTone.OnContainer)
                ShimmerLine(Modifier.fillMaxWidth(shimmerSubtitleFraction(index)).height(11.dp), tone = ShimmerTone.OnContainer)
            }
            if (showDuration) {
                Spacer(Modifier.width(10.dp))
                ShimmerLine(Modifier.width(34.dp).height(11.dp), tone = ShimmerTone.OnContainer)
            }
            if (showTrailing) {
                Spacer(Modifier.width(8.dp))
                ShimmerCircle(size = 24.dp, tone = ShimmerTone.OnContainer)
            }
        }
    }
}

/** Square shelf-card placeholder (playlists/albums). */
@Composable
fun SquareCardShimmer(
    modifier: Modifier = Modifier,
    width: Dp = 152.dp,
    cornerRadius: Dp = 18.dp,
    index: Int = 0,
    showSubtitle: Boolean = true,
) {
    Column(modifier = modifier.width(width)) {
        ShimmerBox(
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            shape = RoundedCornerShape(cornerRadius),
        )
        Spacer(Modifier.height(10.dp))
        ShimmerLine(Modifier.fillMaxWidth(shimmerCardTitleFraction(index)).height(13.dp))
        if (showSubtitle) {
            Spacer(Modifier.height(6.dp))
            ShimmerLine(Modifier.fillMaxWidth(shimmerCardSubtitleFraction(index)).height(11.dp))
        }
    }
}

/** Matches `CinematicPlaylistCard` (3:4 portrait poster with internal bottom metadata stack). */
@Composable
fun CinematicCardShimmer(
    modifier: Modifier = Modifier,
    index: Int = 0,
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.75f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        ShimmerBox(
            modifier = Modifier.fillMaxSize(),
            shape = shape,
            tone = ShimmerTone.Surface,
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ShimmerLine(
                Modifier.fillMaxWidth(shimmerCardTitleFraction(index)).height(15.dp),
                tone = ShimmerTone.OnContainer,
            )
            ShimmerLine(
                Modifier.fillMaxWidth(0.52f).height(13.dp),
                tone = ShimmerTone.OnContainer,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShimmerCircle(size = 16.dp, tone = ShimmerTone.OnContainer)
                Spacer(Modifier.width(6.dp))
                ShimmerLine(
                    Modifier.fillMaxWidth(shimmerCardSubtitleFraction(index)).height(10.dp),
                    tone = ShimmerTone.OnContainer,
                )
            }
        }
    }
}

/** Matches `ArtistBubble` (Material shape halo + circular inner portrait + centered name pill). */
@Composable
fun ArtistCircleShimmer(
    modifier: Modifier = Modifier,
    size: Dp = 124.dp,
    innerSize: Dp = (size - 26.dp).coerceAtLeast(48.dp),
    badgeShape: Shape? = null,
    index: Int = 0,
    showSubtitle: Boolean = true,
) {
    val outerShape = badgeShape ?: shimmerArtistBubbleShape(index)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.width(size + 2.dp),
    ) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            ShimmerShape(
                shape = outerShape,
                modifier = Modifier.matchParentSize(),
                tone = ShimmerTone.Container,
            )
            ShimmerCircle(
                size = innerSize,
                tone = ShimmerTone.OnContainer,
            )
        }
        Spacer(Modifier.height(10.dp))
        ShimmerLine(Modifier.fillMaxWidth(shimmerCardTitleFraction(index).coerceAtMost(0.76f)).height(13.dp))
        if (showSubtitle) {
            Spacer(Modifier.height(6.dp))
            ShimmerLine(Modifier.fillMaxWidth(0.46f).height(10.dp))
        }
    }
}
