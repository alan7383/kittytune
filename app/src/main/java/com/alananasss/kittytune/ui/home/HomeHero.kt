@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.alananasss.kittytune.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.local.HomeHeroConfig
import com.alananasss.kittytune.data.local.HomeHeroShortcutStyle
import com.alananasss.kittytune.data.local.HomeHeroStyle
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.domain.getHighResAvatarUrl
import com.alananasss.kittytune.domain.isDefaultAvatar
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.pressScale
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.theme.ExpressiveFlexFonts
import com.alananasss.kittytune.ui.theme.animatePaletteColor
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Customizable Material 3 Expressive hero at the top of the Home page.
 *
 * Adapts cleanly across phones, portrait tablets, and wide landscape tablets. Defaults to [HomeHeroStyle.SHAPES].
 * Its look is set in the Home customizer (Settings › Appearance, or the card at the end of the feed).
 */
@Composable
internal fun HomeHeroBanner(
    user: User?,
    shortcuts: HomeSection?,
    playerViewModel: PlayerViewModel,
    onOpenProfile: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val prefs = remember(context) { PlayerPreferences(context) }
    val config by prefs.getHomeHeroConfigFlow().collectAsState(initial = prefs.getHomeHeroConfig())
    val likedTracks by LikeRepository.likedTracks.collectAsState()
    val guestLabel = stringResource(R.string.guest_user)
    val likedLabel = stringResource(R.string.lib_liked_tracks)

    val baseCols = (shortcuts?.columns ?: 2).coerceIn(1, 4)
    val totalSlots = baseCols * (shortcuts?.rows ?: 2)
    val contentLimit = (totalSlots - if (shortcuts?.action != null) 1 else 0).coerceAtLeast(1)
    val shortcutItems = remember(shortcuts, likedLabel, contentLimit) {
        if (shortcuts == null) emptyList()
        else {
            val raw: List<Any> = shortcuts.content.take(contentLimit) + listOfNotNull(shortcuts.action)
            raw.mapIndexed { idx, tile ->
                when (tile) {
                    is HomeLink -> HomeHeroShortcutItem(
                        key = "action_$idx",
                        title = tile.caption?.takeIf { it.isNotBlank() && !it.equals("Your likes", true) } ?: likedLabel,
                        artworkUrl = null,
                        isAction = true,
                        onClick = {
                            if (tile.url?.contains("likes") == true) playerViewModel.navigateToPlaylistId = "likes"
                        },
                    )
                    is Track -> HomeHeroShortcutItem(
                        key = "track_${tile.id}_$idx",
                        title = tile.title.orEmpty(),
                        artworkUrl = tile.fullResArtwork,
                        onClick = { openHomeItem(tile, shortcuts, playerViewModel) },
                        onLongClick = { showHomeItemOptions(tile, playerViewModel) },
                    )
                    is Playlist -> HomeHeroShortcutItem(
                        key = "playlist_${tile.id}_$idx",
                        title = tile.title.orEmpty(),
                        artworkUrl = tile.usableArtwork ?: tile.artworkUrl?.replace("large", "t500x500"),
                        onClick = { openHomeItem(tile, shortcuts, playerViewModel) },
                        onLongClick = { showHomeItemOptions(tile, playerViewModel) },
                    )
                    is User -> HomeHeroShortcutItem(
                        key = "user_${tile.id}_$idx",
                        title = tile.username.orEmpty(),
                        artworkUrl = tile.avatarUrl.getHighResAvatarUrl(),
                        isCircle = true,
                        onClick = { openHomeItem(tile, shortcuts, playerViewModel) },
                    )
                    else -> HomeHeroShortcutItem(key = "other_$idx", title = "", artworkUrl = null)
                }
            }.filter { it.title.isNotBlank() || it.isAction }
        }
    }

    val currentTrack = playerViewModel.currentTrack
    val data = HomeHeroData(
        username = user?.username?.takeIf { it.isNotBlank() } ?: guestLabel,
        avatarUrl = user?.avatarUrl?.takeUnless { it.isDefaultAvatar() }?.getHighResAvatarUrl(),
        bannerUrl = user?.bannerUrl,
        verified = user?.verified == true,
        shortcuts = shortcutItems,
        shortcutColumns = baseCols,
        likedCount = likedTracks.size,
        currentTrackTitle = currentTrack?.title?.takeIf { it.isNotBlank() },
        currentTrackArtwork = currentTrack?.fullResArtwork,
        isPlaying = playerViewModel.isPlaying,
    )

    val openProfileAction: () -> Unit = hapticAction(HapticKind.UI) {
        if (onOpenProfile != null) onOpenProfile()
        else user?.let { playerViewModel.navigateToPlaylistId = it.profileNavId }
    }

    HomeHeroBannerContent(
        data = data,
        config = config,
        onOpenProfile = openProfileAction,
    )
}

/** Pure, view-model-free hero renderer shared by [HomeHeroBanner] and the Home customizer's live preview. */
@Composable
internal fun HomeHeroBannerContent(
    data: HomeHeroData,
    config: HomeHeroConfig,
    modifier: Modifier = Modifier,
    onOpenProfile: (() -> Unit)? = null,
    isPreview: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val palette = remember(config.accent, scheme) { resolveHeroPalette(config.accent, scheme) }
    val locale = rememberHeroLocale()
    val today = remember(data.nowDate) { data.nowDate ?: LocalDate.now() }
    val liveTime = rememberLiveHeroTime(enabled = config.showClock && !isPreview, fixed = data.nowTime)
    val morning = stringResource(R.string.home_greeting_morning)
    val afternoon = stringResource(R.string.home_greeting_afternoon)
    val evening = stringResource(R.string.home_greeting_evening)
    val hasShortcuts = config.shortcutStyle != HomeHeroShortcutStyle.HIDDEN && data.shortcuts.isNotEmpty()

    val renderStyle: @Composable (HomeHeroStyle) -> Unit = { activeStyle ->
        when (activeStyle) {
            HomeHeroStyle.CLASSIC -> ClassicHeroLayout(
                data, config, palette, today, liveTime, locale, morning, afternoon, evening, hasShortcuts,
                onOpenProfile,
            )
            HomeHeroStyle.SHAPES -> ShapesHeroLayout(
                data, config, palette, today, liveTime, locale, morning, afternoon, evening, hasShortcuts,
                onOpenProfile,
            )
            HomeHeroStyle.EDITORIAL -> EditorialHeroLayout(
                data, config, palette, today, liveTime, locale, morning, afternoon, evening, hasShortcuts,
                onOpenProfile,
            )
            HomeHeroStyle.BENTO -> BentoHeroLayout(
                data, config, palette, today, liveTime, locale, morning, afternoon, evening, hasShortcuts,
                onOpenProfile,
            )
            HomeHeroStyle.COMPACT -> CompactHeroLayout(
                data, config, palette, today, liveTime, locale, morning, afternoon, evening, hasShortcuts,
                onOpenProfile,
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(tween(durationMillis = 260, easing = FastOutSlowInEasing)),
    ) {
        if (isPreview) {
            // A plain cross-fade with no size transform: the outer animateContentSize owns the height, so a style
            // switch never bounces the content below the preview.
            AnimatedContent(
                targetState = config.style,
                transitionSpec = {
                    (fadeIn(tween(200, delayMillis = 60)) togetherWith fadeOut(tween(120))) using null
                },
                contentAlignment = Alignment.TopStart,
                label = "heroPreviewStyleSwitch",
            ) { renderStyle(it) }
        } else {
            renderStyle(config.style)
        }
    }
}

private fun effectiveShortcutColumns(maxWidth: Dp, baseCols: Int): Int = when {
    maxWidth < 340.dp -> 1
    maxWidth < 600.dp -> baseCols.coerceIn(1, 2)
    else -> baseCols.coerceIn(1, 4)
}

// ---------------------------------------------------------------------------
// 1. CLASSIC
// ---------------------------------------------------------------------------
@Composable
private fun ClassicHeroLayout(
    data: HomeHeroData,
    config: HomeHeroConfig,
    palette: HomeHeroPalette,
    today: LocalDate,
    liveTime: LocalTime,
    locale: Locale,
    morning: String,
    afternoon: String,
    evening: String,
    hasShortcuts: Boolean,
    onOpenProfile: (() -> Unit)?,
) {
    val dateLabel = remember(today, locale) {
        today.format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale)).uppercase(locale)
    }
    val greeting = resolveGreetingLine(config.customGreeting, liveTime.hour, morning, afternoon, evening, appendComma = true)

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 900.dp && hasShortcuts
        val tablet = maxWidth >= 600.dp && !wide
        val avatarSize = when {
            wide -> 144.dp
            tablet -> 112.dp
            else -> 82.dp
        }
        val ringWidth = when {
            wide -> 7.dp
            tablet -> 5.dp
            else -> 4.dp
        }
        val hPad = if (maxWidth >= 600.dp) 20.dp else 16.dp
        val cols = effectiveShortcutColumns(maxWidth, data.shortcutColumns)

        val identity: @Composable (Modifier) -> Unit = { m ->
            Row(
                modifier = m,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (config.showAvatar) {
                    MorphingHeroAvatar(
                        avatarUrl = data.avatarUrl,
                        heroShape = config.avatarShape,
                        ringColor = palette.ring,
                        size = avatarSize,
                        ringWidth = ringWidth,
                        onClick = onOpenProfile,
                    )
                    Spacer(Modifier.width(if (wide) 22.dp else if (tablet) 18.dp else 14.dp))
                }
                Column(Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (config.showDate) {
                            Text(
                                text = dateLabel,
                                style = if (tablet || wide) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent,
                                letterSpacing = TextUnit(1.4f, TextUnitType.Sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (config.showClock) {
                            HeroTonePill(
                                text = liveTime.format(TIME_24H_FORMATTER),
                                containerColor = palette.pill,
                                contentColor = palette.onPill,
                                height = 22.dp,
                            )
                        }
                    }
                    if (config.showGreeting) {
                        Text(
                            text = greeting,
                            style = when {
                                wide -> MaterialTheme.typography.headlineMedium
                                tablet -> MaterialTheme.typography.headlineSmall
                                else -> MaterialTheme.typography.titleMedium
                            },
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val maxNameSize = if (wide) 44.sp else if (tablet) 36.sp else 30.sp
                        Text(
                            text = data.username,
                            style = when {
                                wide -> MaterialTheme.typography.displayMedium
                                tablet -> MaterialTheme.typography.displaySmall
                                else -> MaterialTheme.typography.headlineLarge
                            },
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = maxNameSize),
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (data.verified) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Rounded.Verified,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(if (wide) 28.dp else if (tablet) 24.dp else 20.dp),
                            )
                        }
                    }
                }
            }
        }

        if (wide) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 20.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                identity(Modifier.weight(1f))
                Spacer(Modifier.width(24.dp))
                HeroShortcutsBlock(data.shortcuts, cols, config.shortcutStyle, palette, config.avatarShape, Modifier.weight(1f))
            }
        } else {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = hPad).padding(top = 16.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(if (tablet) 22.dp else 18.dp),
            ) {
                identity(Modifier.fillMaxWidth())
                if (hasShortcuts) {
                    HeroShortcutsBlock(data.shortcuts, cols, config.shortcutStyle, palette, config.avatarShape, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 2. SHAPES — inspired by ii-p3drovfx DateShapesWidget.qml
// ---------------------------------------------------------------------------
@Composable
private fun ShapesHeroLayout(
    data: HomeHeroData,
    config: HomeHeroConfig,
    palette: HomeHeroPalette,
    today: LocalDate,
    liveTime: LocalTime,
    locale: Locale,
    morning: String,
    afternoon: String,
    evening: String,
    hasShortcuts: Boolean,
    onOpenProfile: (() -> Unit)?,
) {
    val weekday = remember(today, locale) {
        today.format(DateTimeFormatter.ofPattern("EEEE", locale)).replaceFirstChar { it.titlecase(locale) }
    }
    val month = remember(today, locale) {
        today.format(DateTimeFormatter.ofPattern("MMMM", locale)).replaceFirstChar { it.titlecase(locale) }
    }
    val dayNum = remember(today) { today.dayOfMonth.toString() }
    val greeting = resolveGreetingLine(config.customGreeting, liveTime.hour, morning, afternoon, evening, appendComma = false)

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 900.dp && hasShortcuts
        val compact = maxWidth < 420.dp
        val hPad = if (maxWidth >= 600.dp) 20.dp else 16.dp
        val cols = effectiveShortcutColumns(maxWidth, data.shortcutColumns)

        val card: @Composable (Modifier) -> Unit = { m ->
            val ornamentSize = if (compact) 136.dp else 180.dp
            val bleedOffset = ornamentSize * 0.24f
            val reserveEnd = if (config.showOrnament) ornamentSize * 0.62f else 0.dp
            Box(
                modifier = m
                    .heightIn(min = if (compact) 168.dp else 196.dp)
                    .clip(RoundedCornerShape(30.dp))
                    .background(palette.cardSurface),
            ) {
                if (config.showOrnament) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = bleedOffset, y = bleedOffset)
                            .requiredSize(ornamentSize)
                            .clip(MaterialShapes.Clover4Leaf.toShape())
                            .background(palette.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (config.showDate) {
                            Text(
                                text = dayNum,
                                fontFamily = ExpressiveFlexFonts.condensedDigits,
                                fontSize = if (compact) 62.sp else 84.sp,
                                lineHeight = 0.9.em,
                                fontWeight = FontWeight.Black,
                                color = palette.onAccent,
                                modifier = Modifier.offset(x = -bleedOffset * 0.45f, y = -bleedOffset * 0.45f),
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, top = 18.dp, bottom = 18.dp, end = 18.dp + reserveEnd),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (config.showAvatar) {
                            MorphingHeroAvatar(
                                avatarUrl = data.avatarUrl,
                                heroShape = config.avatarShape,
                                ringColor = palette.ring,
                                size = 48.dp,
                                ringWidth = 3.dp,
                                onClick = onOpenProfile,
                            )
                        }
                        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (config.showGreeting) {
                                Text(
                                    text = greeting,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.onCardSubtle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (config.showClock) {
                                HeroTonePill(
                                    text = liveTime.format(TIME_24H_FORMATTER),
                                    containerColor = palette.container,
                                    contentColor = palette.onContainer,
                                    height = 22.dp,
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = data.username,
                            fontFamily = ExpressiveFlexFonts.roundedDisplay,
                            fontSize = if (compact) 28.sp else 36.sp,
                            lineHeight = 1.02.em,
                            fontWeight = FontWeight.Black,
                            color = palette.onCardSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = if (compact) 28.sp else 36.sp),
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (data.verified) {
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Rounded.Verified, null, tint = palette.accent, modifier = Modifier.size(20.dp))
                        }
                    }
                    if (config.showDate) {
                        HeroTonePill(
                            text = "$weekday · $month",
                            containerColor = palette.pill,
                            contentColor = palette.onPill,
                            height = 28.dp,
                        )
                    }
                    if (config.showWeekStrip) {
                        WeekShapeStrip(today = today, locale = locale, palette = palette)
                    }
                }
            }
        }
        HeroContainerPair(wide, hPad, hasShortcuts, cols, data, config, palette, card)
    }
}

// ---------------------------------------------------------------------------
// 3. EDITORIAL — inspired by ii-p3drovfx DateBannerWidget.qml
// ---------------------------------------------------------------------------
@Composable
private fun EditorialHeroLayout(
    data: HomeHeroData,
    config: HomeHeroConfig,
    palette: HomeHeroPalette,
    today: LocalDate,
    liveTime: LocalTime,
    locale: Locale,
    morning: String,
    afternoon: String,
    evening: String,
    hasShortcuts: Boolean,
    onOpenProfile: (() -> Unit)?,
) {
    val greeting = resolveGreetingLine(config.customGreeting, liveTime.hour, morning, afternoon, evening, appendComma = false)
        .uppercase(locale)
    val shortDate = remember(today, locale) { today.format(DateTimeFormatter.ofPattern("dd MMM yyyy", locale)) }
    val weekday = remember(today, locale) {
        today.format(DateTimeFormatter.ofPattern("EEEE", locale)).replaceFirstChar { it.titlecase(locale) }
    }
    val weekNum = remember(today, locale) { today.weekOfYear(locale) }

    val facts = buildList {
        if (config.showDate) {
            add(stringResource(R.string.home_hero_fact_date) to shortDate)
            if (config.showWeekStrip) {
                add(stringResource(R.string.home_hero_fact_week) to "W$weekNum · ${today.dayOfYear}/${today.lengthOfYear()}")
            } else {
                add(stringResource(R.string.home_hero_fact_day) to weekday)
            }
        }
        if (config.showClock) {
            add(stringResource(R.string.home_hero_fact_time) to liveTime.format(TIME_24H_FORMATTER))
        } else if (data.likedCount > 0) {
            add(stringResource(R.string.home_hero_fact_liked) to data.likedCount.toString())
        }
        val track = data.currentTrackTitle
        if (track != null) {
            add(stringResource(R.string.home_hero_fact_playing) to track)
        } else if (data.likedCount > 0 && config.showClock) {
            add(stringResource(R.string.home_hero_fact_liked) to data.likedCount.toString())
        } else {
            add(stringResource(R.string.home_hero_fact_day) to weekday)
        }
    }.distinctBy { it.first }.take(4)

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 900.dp && hasShortcuts
        val compact = maxWidth < 420.dp
        val hPad = if (maxWidth >= 600.dp) 20.dp else 16.dp
        val cols = effectiveShortcutColumns(maxWidth, data.shortcutColumns)

        val card: @Composable (Modifier) -> Unit = { m ->
            Box(
                modifier = m
                    .clip(RoundedCornerShape(30.dp))
                    .background(palette.cardSurface),
            ) {
                if (config.showOrnament) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 46.dp, y = (-46).dp)
                            .requiredSize(160.dp)
                            .clip(MaterialShapes.SoftBurst.toShape())
                            .background(palette.accent.copy(alpha = 0.08f)),
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (config.showGreeting) {
                            Text(
                                text = greeting,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = palette.onCardSubtle,
                                letterSpacing = TextUnit(1.4f, TextUnitType.Sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (data.verified) {
                            Icon(Icons.Rounded.Verified, null, tint = palette.accent, modifier = Modifier.size(15.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        if (config.showAvatar) {
                            MorphingHeroAvatar(
                                avatarUrl = data.avatarUrl,
                                heroShape = config.avatarShape,
                                ringColor = palette.ring,
                                size = 40.dp,
                                ringWidth = 2.5.dp,
                                onClick = onOpenProfile,
                            )
                        }
                    }
                    Text(
                        text = data.username.uppercase(locale),
                        fontFamily = ExpressiveFlexFonts.editorialItalic,
                        fontSize = if (compact) 36.sp else 46.sp,
                        lineHeight = 0.94.em,
                        fontWeight = FontWeight.Black,
                        color = palette.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = if (compact) 36.sp else 46.sp),
                    )
                    if (facts.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            facts.chunked(2).forEach { pair ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    pair.forEach { (label, value) ->
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Text(
                                                text = label.uppercase(locale),
                                                fontFamily = FontFamily.Monospace,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.onCardSubtle,
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = value,
                                                fontFamily = FontFamily.Monospace,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.onCardSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
        HeroContainerPair(wide, hPad, hasShortcuts, cols, data, config, palette, card)
    }
}

// ---------------------------------------------------------------------------
// 4. BENTO — inspired by ii-p3drovfx DateStackWidget.qml + modular grids
// ---------------------------------------------------------------------------
@Composable
private fun BentoHeroLayout(
    data: HomeHeroData,
    config: HomeHeroConfig,
    palette: HomeHeroPalette,
    today: LocalDate,
    liveTime: LocalTime,
    locale: Locale,
    morning: String,
    afternoon: String,
    evening: String,
    hasShortcuts: Boolean,
    onOpenProfile: (() -> Unit)?,
) {
    val greeting = resolveGreetingLine(config.customGreeting, liveTime.hour, morning, afternoon, evening, appendComma = false)
    val weekday = remember(today, locale) {
        today.format(DateTimeFormatter.ofPattern("EEE", locale)).replaceFirstChar { it.titlecase(locale) }
    }
    val monthPillText = remember(today, locale, config.showClock) {
        if (config.showClock && config.showDate) today.format(DateTimeFormatter.ofPattern("d MMM", locale))
        else today.format(DateTimeFormatter.ofPattern("MMM", locale)).replaceFirstChar { it.titlecase(locale) }
    }
    val showDateTile = config.showDate || config.showClock
    val cookiePrimaryText = if (config.showClock) liveTime.format(TIME_24H_FORMATTER) else "%02d".format(today.dayOfMonth)

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 460.dp
        val hPad = if (maxWidth >= 600.dp) 20.dp else 16.dp
        val tileHeight = if (compact) 156.dp else 192.dp
        val cols = effectiveShortcutColumns(maxWidth, data.shortcutColumns)

        val identityTile: @Composable (Modifier) -> Unit = { m ->
            Box(
                modifier = m
                    .height(tileHeight)
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                if (config.showOrnament) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .offset(x = 72.dp)
                            .requiredSize(210.dp)
                            .clip(MaterialShapes.Cookie12Sided.toShape())
                            .background(palette.accent.copy(alpha = 0.09f)),
                    )
                }
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (config.showAvatar) {
                            MorphingHeroAvatar(
                                avatarUrl = data.avatarUrl,
                                heroShape = config.avatarShape,
                                ringColor = palette.ring,
                                size = if (compact) 52.dp else 72.dp,
                                ringWidth = 3.dp,
                                onClick = onOpenProfile,
                            )
                        }
                        val status = data.currentTrackTitle?.takeIf { data.isPlaying }
                        if (status != null && !compact) {
                            HeroTonePill(
                                text = status,
                                containerColor = palette.pill,
                                contentColor = palette.onPill,
                                height = 26.dp,
                                leadingIcon = Icons.Rounded.GraphicEq,
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (config.showGreeting) {
                            Text(
                                text = greeting,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = palette.onCardSubtle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = data.username,
                                fontFamily = ExpressiveFlexFonts.roundedDisplay,
                                fontSize = if (compact) 24.sp else 32.sp,
                                lineHeight = 1.02.em,
                                fontWeight = FontWeight.Black,
                                color = palette.onCardSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = if (compact) 24.sp else 32.sp),
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (data.verified) {
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Rounded.Verified, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        val cookieTile: @Composable (Modifier) -> Unit = { m ->
            Box(
                modifier = m
                    .height(tileHeight)
                    .clip(RoundedCornerShape(28.dp))
                    .background(palette.container)
                    .padding(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopStart),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = weekday,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.onContainer,
                        maxLines = 1,
                    )
                    if (config.showWeekStrip && config.showDate) {
                        Text(
                            text = "W${today.weekOfYear(locale)}",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.onContainer.copy(alpha = 0.72f),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(if (compact) 82.dp else 108.dp)
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(palette.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = cookiePrimaryText,
                        fontFamily = ExpressiveFlexFonts.condensedDigits,
                        fontSize = if (config.showClock) (if (compact) 28.sp else 36.sp) else (if (compact) 48.sp else 64.sp),
                        lineHeight = 0.9.em,
                        fontWeight = FontWeight.Black,
                        color = palette.onAccent,
                        maxLines = 1,
                    )
                }
                if (config.showDate) {
                    HeroTonePill(
                        text = monthPillText,
                        containerColor = lerp(palette.container, palette.onContainer, 0.16f),
                        contentColor = palette.onContainer,
                        height = 24.dp,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().padding(horizontal = hPad).padding(top = 16.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                identityTile(Modifier.weight(1.35f))
                if (showDateTile) {
                    cookieTile(Modifier.weight(0.85f))
                }
            }
            if (hasShortcuts) {
                HeroShortcutsBlock(data.shortcuts, cols, config.shortcutStyle, palette, config.avatarShape, Modifier.fillMaxWidth())
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 6. COMPACT
// ---------------------------------------------------------------------------
@Composable
private fun CompactHeroLayout(
    data: HomeHeroData,
    config: HomeHeroConfig,
    palette: HomeHeroPalette,
    today: LocalDate,
    liveTime: LocalTime,
    locale: Locale,
    morning: String,
    afternoon: String,
    evening: String,
    hasShortcuts: Boolean,
    onOpenProfile: (() -> Unit)?,
) {
    val greeting = resolveGreetingLine(config.customGreeting, liveTime.hour, morning, afternoon, evening, appendComma = false)
    val dateLabel = remember(today, locale) {
        today.format(DateTimeFormatter.ofPattern("d MMM", locale))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (config.showAvatar) {
                MorphingHeroAvatar(
                    avatarUrl = data.avatarUrl,
                    heroShape = config.avatarShape,
                    ringColor = palette.ring,
                    size = 44.dp,
                    ringWidth = 2.5.dp,
                    onClick = onOpenProfile,
                )
            }
            Column(Modifier.weight(1f)) {
                if (config.showGreeting) {
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = data.username,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (data.verified) {
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Rounded.Verified, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
            if (config.showDate) {
                HeroTonePill(
                    text = dateLabel,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    height = 30.dp,
                )
            }
            if (config.showClock) {
                HeroTonePill(
                    text = liveTime.format(TIME_24H_FORMATTER),
                    containerColor = palette.container,
                    contentColor = palette.onContainer,
                    height = 30.dp,
                )
            }
        }
        if (hasShortcuts) {
            HeroShortcutsBlock(
                items = data.shortcuts,
                columns = data.shortcuts.size,
                style = config.shortcutStyle,
                palette = palette,
                avatarShape = config.avatarShape,
                compactRow = true,
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            )
        }
    }
}

@Composable
private fun HeroContainerPair(
    wide: Boolean,
    hPad: Dp,
    hasShortcuts: Boolean,
    cols: Int,
    data: HomeHeroData,
    config: HomeHeroConfig,
    palette: HomeHeroPalette,
    primary: @Composable (Modifier) -> Unit,
) {
    if (wide) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = hPad).padding(top = 18.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            primary(Modifier.weight(1.05f))
            HeroShortcutsBlock(data.shortcuts, cols, config.shortcutStyle, palette, config.avatarShape, Modifier.weight(1f))
        }
    } else {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = hPad).padding(top = 16.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            primary(Modifier.fillMaxWidth())
            if (hasShortcuts) {
                HeroShortcutsBlock(data.shortcuts, cols, config.shortcutStyle, palette, config.avatarShape, Modifier.fillMaxWidth())
            }
        }
    }
}
