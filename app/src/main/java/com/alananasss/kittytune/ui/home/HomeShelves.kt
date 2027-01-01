@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.alananasss.kittytune.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.domain.CaptionedRepostItem
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.domain.getHighResAvatarUrl
import com.alananasss.kittytune.domain.isDefaultAvatar
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.PlayingBars
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.pressScale
import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
import com.alananasss.kittytune.ui.player.PlaybackContext
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.theme.animatePaletteColor
import com.alananasss.kittytune.utils.SoundCloudLocalizationUtils
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@Composable
internal fun homeGutter(): Dp = if (rememberWindowSizeInfo().isTablet) 20.dp else 16.dp

private val OUTER = 22.dp
private val INNER = 6.dp
private val GROUP_GAP = 3.dp

// ── Accent and header ──────────────────────────────────────────────────────────────────────────────

@Immutable
internal data class ShelfAccent(val container: Color, val onContainer: Color, val shape: Shape)

@Composable
internal fun shelfAccent(index: Int): ShelfAccent {
    val scheme = MaterialTheme.colorScheme
    val shape = shelfShape(index)
    return when (index % 3) {
        0 -> ShelfAccent(scheme.primaryContainer, scheme.onPrimaryContainer, shape)
        1 -> ShelfAccent(scheme.secondaryContainer, scheme.onSecondaryContainer, shape)
        else -> ShelfAccent(scheme.tertiaryContainer, scheme.onTertiaryContainer, shape)
    }
}

@Composable
private fun shelfShape(index: Int): Shape = when (index % 8) {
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
private fun bubbleShape(index: Int): Shape = when (index % 6) {
    0 -> MaterialShapes.Cookie12Sided.toShape()
    1 -> MaterialShapes.Clover8Leaf.toShape()
    2 -> MaterialShapes.Sunny.toShape()
    3 -> MaterialShapes.Cookie9Sided.toShape()
    4 -> MaterialShapes.Flower.toShape()
    else -> MaterialShapes.VerySunny.toShape()
}

/**
 * A shelf's title: a shaped badge with the shelf's icon, the title, and an optional subtitle.
 *
 * Adapted for Android touchscreens (mobile and tablet): when [onSeeAll] is set, an explicit tonal
 * "See all" button (`R.string.btn_see_all`) sits on the trailing side AND tapping the title row itself
 * triggers [onSeeAll]. This is far clearer and easier to reach on phones/tablets than a tiny hover chevron.
 */
@Composable
internal fun ShelfHeader(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    accent: ShelfAccent,
    modifier: Modifier = Modifier,
    onSeeAll: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    showBadge: Boolean = true,
) {
    val gutter = homeGutter()
    val isTablet = rememberWindowSizeInfo().isTablet
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = gutter)
            .padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .then(
                    if (onSeeAll != null) Modifier.clickable(onClick = hapticAction(HapticKind.UI, onSeeAll))
                    else Modifier
                )
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBadge) {
                Box(
                    Modifier
                        .size(if (isTablet) 40.dp else 36.dp)
                        .clip(accent.shape)
                        .background(accent.container),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = accent.onContainer, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f, fill = false)) {
                Text(
                    text = title,
                    style = if (isTablet) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (onSeeAll == null) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        } else if (onSeeAll != null) {
            Spacer(Modifier.width(8.dp))
            SeeAllButton(onClick = onSeeAll)
        }
    }
}

/** Mobile- & tablet-friendly explicit "See all" tonal pill button. */
@Composable
internal fun SeeAllButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = hapticAction(HapticKind.UI, onClick),
        shapes = ButtonDefaults.shapes(),
        contentPadding = PaddingValues(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        modifier = modifier.heightIn(min = 34.dp),
    ) {
        Text(
            text = stringResource(R.string.btn_see_all),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Spacer(Modifier.width(2.dp))
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
    }
}

// ── Entrance ───────────────────────────────────────────────────────────────────────────────────────

private val enteredShelves: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

@Composable
internal fun Modifier.shelfEntrance(key: String, index: Int): Modifier {
    val firstTime = remember(key) { enteredShelves.add(key) }
    val progress = remember(key) { Animatable(if (firstTime) 0f else 1f) }
    LaunchedEffect(key) {
        if (progress.value < 1f) {
            delay(index.coerceIn(0, 7) * 55L)
            progress.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    return graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        val s = 0.965f + 0.035f * p
        scaleX = s
        scaleY = s
        translationY = (1f - p) * 28.dp.toPx()
    }
}

// ── Actions ────────────────────────────────────────────────────────────────────────────────────────

internal fun playFromShelf(section: HomeSection, track: Track, playerViewModel: PlayerViewModel) {
    val tracks = section.content.filterIsInstance<Track>()
    val index = tracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
    playerViewModel.playPlaylist(
        tracks = tracks.ifEmpty { listOf(track) },
        startIndex = index,
        context = PlaybackContext(
            displayText = section.title.ifBlank { playerViewModel.getApplication<android.app.Application>().getString(R.string.nav_home) },
            navigationId = "home",
        ),
    )
}

internal fun openHomeItem(item: Any, section: HomeSection, playerViewModel: PlayerViewModel) {
    when (item) {
        is Track -> playFromShelf(section, item, playerViewModel)
        is Playlist -> playerViewModel.navigateToPlaylistId = getStationNavId(item)
        is User -> playerViewModel.navigateToPlaylistId = item.profileNavId
        is CaptionedRepostItem -> playFromShelf(
            section.copy(content = section.content.filterIsInstance<CaptionedRepostItem>().map { it.track }),
            item.track,
            playerViewModel,
        )
    }
}

internal fun showHomeItemOptions(item: Any, playerViewModel: PlayerViewModel) {
    when (item) {
        is Track -> playerViewModel.showTrackOptions(item)
        is Playlist -> playerViewModel.showPlaylistOptions(item)
        is CaptionedRepostItem -> playerViewModel.showTrackOptions(item.track)
    }
}

private fun itemTitle(item: Any): String = when (item) {
    is Track -> item.title.orEmpty()
    is Playlist -> item.title.orEmpty()
    is User -> item.username.orEmpty()
    is CaptionedRepostItem -> item.track.title.orEmpty()
    else -> ""
}

private fun itemSubtitle(item: Any): String = when (item) {
    is Track -> item.displayArtist.ifBlank { item.user?.username.orEmpty() }
    is Playlist -> item.user?.username.orEmpty()
    is User -> item.city ?: ""
    is CaptionedRepostItem -> item.track.displayArtist.ifBlank { item.track.user?.username.orEmpty() }
    else -> ""
}

private fun itemArtwork(item: Any): String? = when (item) {
    is Track -> item.fullResArtwork
    is Playlist -> item.usableArtwork ?: item.artworkUrl?.replace("large", "t500x500")
    is User -> item.avatarUrl.getHighResAvatarUrl()
    is CaptionedRepostItem -> item.track.fullResArtwork
    else -> null
}

private fun homeCount(count: Long): String = when {
    count >= 1_000_000 -> String.format(Locale.ROOT, "%.1fM", count / 1_000_000.0).replace(".0M", "M")
    count >= 1_000 -> String.format(Locale.ROOT, "%.1fK", count / 1_000.0).replace(".0K", "K")
    else -> count.toString()
}

private fun formatDuration(ms: Long?): String {
    if (ms == null || ms <= 0) return ""
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Composable
private fun relativeTime(raw: String?): String? {
    raw ?: return null
    val millis = remember(raw) {
        runCatching { SimpleDateFormat("yyyy/MM/dd HH:mm:ss Z", Locale.US).parse(raw)?.time }.getOrNull()
    } ?: return null
    val minutes = ((System.currentTimeMillis() - millis).coerceAtLeast(0)) / 60_000
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> stringResource(R.string.time_now)
        minutes < 60 -> stringResource(R.string.time_minutes_ago, minutes.toInt())
        hours < 24 -> stringResource(R.string.time_hours_ago, hours.toInt())
        days < 7 -> stringResource(R.string.time_days_ago, days.toInt())
        days < 35 -> stringResource(R.string.time_weeks_ago, (days / 7).toInt())
        else -> stringResource(R.string.time_months_ago, (days / 30).toInt().coerceAtLeast(1))
    }
}

private fun groupShape(index: Int, count: Int, outer: Dp = OUTER, inner: Dp = INNER): Shape = when {
    count <= 1 -> RoundedCornerShape(outer)
    index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
    index == count - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
    else -> RoundedCornerShape(inner)
}

// ── Shelf dispatcher ───────────────────────────────────────────────────────────────────────────────

@Composable
internal fun HomeShelf(
    section: HomeSection,
    index: Int,
    variant: Int,
    vm: HomeViewModel,
    playerViewModel: PlayerViewModel,
    showSubtitles: Boolean = true,
    showSectionBadges: Boolean = true,
) {
    val content = section.content
    if (content.isEmpty()) return
    val context = LocalContext.current
    val accent = shelfAccent(index)
    val title = SoundCloudLocalizationUtils.localizeSectionTitle(section.title, context)
    val subtitle = if (showSubtitles) SoundCloudLocalizationUtils.localizeSectionSubtitle(section.subtitle, context) else null
    val urn = section.urn.orEmpty()

    Column {
        when (section.layout) {
            HomeLayout.CONTENT_WALL -> {
                val tracks = content.filterIsInstance<Track>()
                ShelfHeader(title, subtitle, if (urn.contains("crew")) Icons.Rounded.Groups else Icons.Rounded.TrendingUp, accent, showBadge = showSectionBadges)
                ContentWall(
                    section = section,
                    tracks = tracks,
                    rows = section.rows ?: 3,
                    filters = section.filters.orEmpty(),
                    replacing = vm.replacingSectionKey == section.key,
                    onFilter = { vm.applyHomeFilter(section, it) },
                    playerViewModel = playerViewModel,
                )
            }
            HomeLayout.PAIR -> {
                ShelfHeader(title, subtitle, if (urn.contains("favorites")) Icons.Rounded.Favorite else Icons.Rounded.AutoAwesome, accent, showBadge = showSectionBadges)
                PairShelf(section, playerViewModel)
            }
            HomeLayout.SPOTLIGHT -> {
                ShelfHeader(title, null, Icons.Rounded.LocalFireDepartment, accent, showBadge = showSectionBadges)
                SpotlightCard(section, playerViewModel)
            }
            HomeLayout.REPOSTS -> {
                ShelfHeader(title, subtitle, Icons.Rounded.Repeat, accent, showBadge = showSectionBadges)
                ShelfRow(gap = 14.dp) {
                    itemsIndexed(content, key = { i, it -> "$i:${itemTitle(it)}" }) { i, item ->
                        RepostCard(item, section.notes?.getOrNull(i), section, playerViewModel)
                    }
                }
            }
            HomeLayout.UPDATES -> {
                ShelfHeader(title, subtitle, Icons.Rounded.NewReleases, accent, showBadge = showSectionBadges)
                ShelfRow(gap = 14.dp) {
                    itemsIndexed(content, key = { i, it -> "$i:${itemTitle(it)}" }) { i, item ->
                        UpdateCard(item, section.notes?.getOrNull(i), i, section, playerViewModel)
                    }
                }
            }
            HomeLayout.LIST_PREVIEW -> {
                if (title.isNotBlank()) {
                    ShelfHeader(title, subtitle, Icons.Rounded.LibraryMusic, accent, showBadge = showSectionBadges)
                }
                ListPreviewShelf(section, accent, playerViewModel)
            }
            HomeLayout.PROMO -> PromoBanner(section, playerViewModel)
            HomeLayout.SHORTCUTS -> Unit
            HomeLayout.CAROUSEL, null -> CarouselShelf(section, title, subtitle, accent, variant, playerViewModel, showSectionBadges)
        }
    }
}

@Composable
private fun ListPreviewShelf(
    section: HomeSection,
    accent: ShelfAccent,
    playerViewModel: PlayerViewModel,
) {
    val main = section.content.firstOrNull { it !is Track }
    val tracks = section.content.filterIsInstance<Track>().take(4)
    if (main == null && tracks.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val gutter = homeGutter()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = gutter)
            .clip(RoundedCornerShape(OUTER))
            .background(scheme.surfaceContainer)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(GROUP_GAP),
    ) {
        if (main != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainerHigh)
                    .combinedClickable(
                        onClick = { openHomeItem(main, section, playerViewModel) },
                        onLongClick = { showHomeItemOptions(main, playerViewModel) },
                    )
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AsyncImage(
                    model = itemArtwork(main),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(if (main is User) CircleShape else RoundedCornerShape(12.dp))
                        .background(accent.container),
                )
                Column(Modifier.weight(1f)) {
                    Text(itemTitle(main), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = itemSubtitle(main)
                    if (sub.isNotBlank()) {
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = scheme.onSurfaceVariant)
            }
            if (tracks.isNotEmpty()) Spacer(Modifier.height(6.dp))
        }
        tracks.forEachIndexed { idx, track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(groupShape(idx, tracks.size, outer = 14.dp, inner = INNER))
                    .background(scheme.surfaceContainerLow)
                    .combinedClickable(
                        onClick = { playFromShelf(section, track, playerViewModel) },
                        onLongClick = { playerViewModel.showTrackOptions(track) },
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AsyncImage(
                    model = itemArtwork(track),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(scheme.surfaceContainerHighest),
                )
                Column(Modifier.weight(1f)) {
                    Text(itemTitle(track), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(itemSubtitle(track), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun CarouselShelf(
    section: HomeSection,
    title: String,
    subtitle: String?,
    accent: ShelfAccent,
    variant: Int,
    playerViewModel: PlayerViewModel,
    showSectionBadges: Boolean = true,
) {
    val content = section.content
    val urn = section.urn.orEmpty()
    val notes = section.notes
    val allUsers = content.all { it is User }
    val allTracks = content.all { it is Track }
    val allReposts = content.all { it is CaptionedRepostItem }
    val playlists = content.filterIsInstance<Playlist>()
    val isMoods = urn.contains("your-moods") || urn.contains("made-for-you")
    val isStations = urn.contains("artist-stations") ||
        (playlists.isNotEmpty() && playlists.all {
            it.permalinkUrl == "artist_station_marker" || it.permalinkUrl == "track_station_marker" ||
                (it.urn ?: "").contains("artist-stations") || (it.urn ?: "").contains("track-stations") ||
                it.permalinkUrl?.startsWith("yt_radio:") == true ||
                it.permalinkUrl?.startsWith("spotify_radio:") == true
        })
    val isLikedBy = playlists.isNotEmpty() && playlists.all { it.permalinkUrl == "liked_by_marker" }
    val isAlbums = playlists.isNotEmpty() && playlists.all { it.isRealAlbum }

    val icon = when {
        allReposts || section.type == SectionType.REPOSTS_ROW -> Icons.Rounded.Repeat
        allUsers -> Icons.Rounded.Groups
        isMoods -> Icons.Rounded.Waves
        isStations -> Icons.Rounded.Radio
        isLikedBy -> Icons.Rounded.Favorite
        isAlbums -> Icons.Rounded.Album
        section.type == SectionType.DISCOVERY_ROW -> Icons.Rounded.Explore
        section.type == SectionType.HIGHLIGHT_ROW -> Icons.Rounded.NewReleases
        allTracks -> Icons.Rounded.Star
        else -> Icons.Rounded.LibraryMusic
    }
    ShelfHeader(title, subtitle, icon, accent, showBadge = showSectionBadges)

    when {
        allReposts || section.type == SectionType.REPOSTS_ROW -> ShelfRow(gap = 14.dp) {
            val reposts = content.filterIsInstance<CaptionedRepostItem>()
            itemsIndexed(reposts, key = { i, r -> "$i:${r.reposter.id}:${r.track.id}" }) { _, r ->
                RepostCard(
                    item = r.track,
                    note = HomeItemNote(text = r.caption, actor = r.reposter, date = r.createdAt),
                    section = section,
                    playerViewModel = playerViewModel,
                )
            }
        }
        section.type == SectionType.DISCOVERY_ROW && allTracks && content.size >= 3 ->
            BentoShelf(section, content.filterIsInstance<Track>(), playerViewModel)
        section.type == SectionType.HIGHLIGHT_ROW && allTracks -> ShelfRow(gap = 12.dp) {
            items(content.filterIsInstance<Track>(), key = { it.id }) { track -> WideTrackCard(track, section, playerViewModel) }
        }
        allTracks && section.layout == null && variant % 2 == 1 ->
            ContentWall(section, content.filterIsInstance<Track>(), rows = 3, filters = emptyList(), replacing = false, onFilter = {}, playerViewModel = playerViewModel)
        allUsers -> ShelfRow(gap = 8.dp) {
            itemsIndexed(content.filterIsInstance<User>(), key = { _, it -> it.id }) { i, user ->
                ArtistBubble(user, i, onClick = { playerViewModel.navigateToPlaylistId = user.profileNavId })
            }
        }
        isMoods -> ShelfRow(gap = 14.dp) {
            itemsIndexed(content, key = { i, it -> "$i:${itemTitle(it)}" }) { i, item ->
                MoodCard(item, notes?.getOrNull(i)?.text, i, section, playerViewModel)
            }
        }
        isLikedBy -> ShelfRow(gap = 8.dp) {
            itemsIndexed(playlists, key = { _, it -> it.id }) { i, p ->
                ArtistBubble(
                    user = p.user ?: User(p.id, p.title, p.artworkUrl),
                    index = i,
                    label = p.title,
                    badge = Icons.Rounded.Favorite,
                    onClick = { playerViewModel.navigateToPlaylistId = getStationNavId(p) },
                )
            }
        }
        isStations && section.layout == null && variant % 2 == 1 -> ShelfRow(gap = 14.dp) {
            itemsIndexed(content, key = { i, it -> "$i:${itemTitle(it)}" }) { i, item ->
                MoodCard(item, notes?.getOrNull(i)?.text, i, section, playerViewModel, badge = Icons.Rounded.Radio)
            }
        }
        isStations -> ShelfRow(gap = 14.dp) {
            itemsIndexed(content, key = { i, it -> "$i:${itemTitle(it)}" }) { i, item ->
                StationCard(item, notes?.getOrNull(i)?.text, section, playerViewModel)
            }
        }
        else -> ShelfRow(gap = 14.dp) {
            itemsIndexed(content, key = { i, it -> "$i:${itemTitle(it)}" }) { i, item ->
                ShelfCard(item, notes?.getOrNull(i)?.text, section, playerViewModel)
            }
        }
    }
}

@Composable
internal fun ShelfRow(gap: Dp, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = homeGutter()),
        horizontalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}

// ── Tiles ──────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun PlayingBadge(playing: Boolean, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    if (!playing) return
    Box(
        modifier
            .size(size)
            .clip(MaterialShapes.Cookie9Sided.toShape())
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        PlayingBars(true, Modifier.size(size * 0.44f), color = MaterialTheme.colorScheme.onPrimary)
    }
}

@Composable
private fun isPlayingTrack(item: Any, playerViewModel: PlayerViewModel): Boolean =
    item is Track && playerViewModel.isPlaying && playerViewModel.uiCurrentTrack?.id == item.id

@Composable
internal fun ShelfCard(
    item: Any,
    note: String?,
    section: HomeSection,
    playerViewModel: PlayerViewModel,
    width: Dp = if (rememberWindowSizeInfo().isTablet) 172.dp else 152.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val corner by animateDpAsState(if (pressed) 28.dp else 18.dp, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow), label = "cardCorner")
    val playing = isPlayingTrack(item, playerViewModel)
    Column(
        Modifier
            .width(width)
            .pressScale(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(bounded = false),
                onClick = hapticAction(HapticKind.UI) { openHomeItem(item, section, playerViewModel) },
                onLongClick = if (item is Track || item is Playlist || item is CaptionedRepostItem) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showHomeItemOptions(item, playerViewModel)
                    }
                } else null,
            ),
    ) {
        Box {
            AsyncImage(
                model = itemArtwork(item),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width)
                    .clip(RoundedCornerShape(corner))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
            PlayingBadge(playing, Modifier.align(Alignment.BottomEnd).padding(8.dp))
            if (item is Playlist && item.isRealAlbum && !item.releaseDate.isNullOrBlank()) {
                Pill(item.releaseDate.take(4), Modifier.align(Alignment.TopStart).padding(8.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(itemTitle(item), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val sub = note ?: itemSubtitle(item)
        if (sub.isNotBlank()) {
            Text(
                text = sub,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
    content: Color = MaterialTheme.colorScheme.onSurface,
    icon: ImageVector? = null,
) {
    Row(
        modifier
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = content, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = content, maxLines = 1)
    }
}

@Composable
private fun MoodCard(item: Any, note: String?, index: Int, section: HomeSection, playerViewModel: PlayerViewModel, badge: ImageVector? = null) {
    val isTablet = rememberWindowSizeInfo().isTablet
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(if (index % 2 == 0) 28.dp else 22.dp)
    Box(
        Modifier
            .size(width = if (isTablet) 212.dp else 176.dp, height = if (isTablet) 268.dp else 224.dp)
            .pressScale(interaction)
            .clip(shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = hapticAction(HapticKind.UI) { openHomeItem(item, section, playerViewModel) },
                onLongClick = if (item is Track || item is Playlist) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showHomeItemOptions(item, playerViewModel)
                    }
                } else null,
            ),
    ) {
        AsyncImage(
            model = itemArtwork(item),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f))))
        if (badge != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .size(38.dp)
                    .clip(MaterialShapes.Cookie6Sided.toShape())
                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                contentAlignment = Alignment.Center,
            ) { Icon(badge, null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(18.dp)) }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
            Text(
                itemTitle(item),
                style = if (isTablet) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = note ?: itemSubtitle(item)
            if (sub.isNotBlank()) {
                Text(sub, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.78f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun StationCard(item: Any, note: String?, section: HomeSection, playerViewModel: PlayerViewModel) {
    val isTablet = rememberWindowSizeInfo().isTablet
    val cardSize = if (isTablet) 172.dp else 148.dp
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .width(cardSize)
            .pressScale(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = hapticAction(HapticKind.UI) { openHomeItem(item, section, playerViewModel) },
                onLongClick = if (item is Track || item is Playlist) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showHomeItemOptions(item, playerViewModel)
                    }
                } else null,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(cardSize), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .matchParentSize()
                    .clip(MaterialShapes.Cookie12Sided.toShape())
                    .background(scheme.secondaryContainer),
            )
            AsyncImage(
                model = itemArtwork(item),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(cardSize - 24.dp)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHighest),
            )
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .size(36.dp)
                    .clip(MaterialShapes.Cookie6Sided.toShape())
                    .background(scheme.secondary),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Radio, contentDescription = stringResource(R.string.lib_stations), tint = scheme.onSecondary, modifier = Modifier.size(18.dp)) }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = (item as? Playlist)?.title?.takeIf { it.isNotBlank() } ?: itemTitle(item),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (!note.isNullOrBlank()) {
            Text(note, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun ArtistBubble(
    user: User,
    index: Int,
    label: String? = null,
    badge: ImageVector? = null,
    onClick: () -> Unit,
) {
    val isTablet = rememberWindowSizeInfo().isTablet
    val outer = if (isTablet) 148.dp else 124.dp
    val inner = if (isTablet) 118.dp else 98.dp
    val interaction = remember { MutableInteractionSource() }
    val accent = shelfAccent(index + 1)
    val shape = bubbleShape(index)
    val avatar = user.avatarUrl?.takeUnless { it.isDefaultAvatar() }?.getHighResAvatarUrl()
    Column(
        Modifier
            .width(outer + 2.dp)
            .pressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = hapticAction(HapticKind.UI, onClick))
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(outer), contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize().clip(shape).background(accent.container))
            if (!avatar.isNullOrBlank()) {
                AsyncImage(
                    model = avatar,
                    contentDescription = null,
                    error = painterResource(R.drawable.ic_default_user_artwork_placeholder_round),
                    fallback = painterResource(R.drawable.ic_default_user_artwork_placeholder_round),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(inner).clip(CircleShape),
                )
            } else {
                Image(
                    painter = painterResource(R.drawable.ic_default_user_artwork_placeholder_round),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(inner).clip(CircleShape),
                )
            }
            if (badge != null) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(32.dp)
                        .clip(MaterialShapes.Cookie6Sided.toShape())
                        .background(accent.onContainer),
                    contentAlignment = Alignment.Center,
                ) { Icon(badge, null, tint = accent.container, modifier = Modifier.size(16.dp)) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(label ?: user.username.orEmpty(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (label == null && user.followersCount > 0) {
            Text(
                pluralFollowers(user.followersCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun pluralFollowers(count: Int): String =
    pluralStringResource(R.plurals.home_followers_count, count, homeCount(count.toLong()))

// ── Content wall ───────────────────────────────────────────────────────────────────────────────────

@Composable
private fun ContentWall(
    section: HomeSection,
    tracks: List<Track>,
    rows: Int,
    filters: List<HomeFilter>,
    replacing: Boolean,
    onFilter: (HomeFilter) -> Unit,
    playerViewModel: PlayerViewModel,
) {
    val gutter = homeGutter()
    if (filters.isNotEmpty()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = gutter),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(filters, key = { it.params }) { filter ->
                FilterChip(
                    selected = filter.selected,
                    onClick = hapticAction(HapticKind.LIGHT) { onFilter(filter) },
                    label = { Text(filter.caption, fontWeight = if (filter.selected) FontWeight.Bold else FontWeight.Medium) },
                    leadingIcon = if (filter.selected) {
                        { Icon(Icons.Rounded.Check, null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else null,
                    shape = if (filter.selected) RoundedCornerShape(12.dp) else CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .padding(horizontal = gutter),
            contentAlignment = Alignment.Center,
        ) {
            if (replacing) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    val columns = remember(tracks, rows) { tracks.chunked(rows.coerceIn(1, 5)) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columnWidth = if (maxWidth >= 600.dp) 360.dp else (maxWidth - gutter * 2 - 20.dp).coerceIn(272.dp, 360.dp)
        AnimatedContent(
            targetState = columns,
            contentKey = { cols -> cols.firstOrNull()?.firstOrNull()?.id },
            transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(120)) },
            label = "wall",
        ) { cols ->
            LazyRow(
                contentPadding = PaddingValues(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(cols, key = { i, col -> "$i:${col.first().id}" }) { colIndex, col ->
                    Column(Modifier.width(columnWidth), verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
                        col.forEachIndexed { i, track ->
                            WallRow(track, colIndex * rows + i + 1, groupShape(i, col.size), section, playerViewModel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WallRow(track: Track, position: Int, shape: Shape, section: HomeSection, playerViewModel: PlayerViewModel) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val current = playerViewModel.uiCurrentTrack?.id == track.id
    val scheme = MaterialTheme.colorScheme
    val bg = animatePaletteColor(
        selected = current,
        selectedColor = scheme.secondaryContainer,
        unselectedColor = scheme.surfaceContainer,
        animationSpec = tween(120),
        label = "wallRow",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(shape)
            .background(bg)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = hapticAction(HapticKind.UI) { playFromShelf(section, track, playerViewModel) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    playerViewModel.showTrackOptions(track)
                },
            )
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = track.fullResArtwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().background(scheme.surfaceContainerHighest),
            )
            if (current) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    if (playerViewModel.isPlaying) PlayingBars(true, Modifier.size(20.dp))
                    else Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }
        }
        Text(
            text = position.toString(),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Black,
            color = scheme.primary,
            modifier = Modifier.width(32.dp),
            textAlign = TextAlign.Center,
        )
        Column(Modifier.weight(1f)) {
            Text(track.title.orEmpty(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                track.displayArtist.ifBlank { track.user?.username.orEmpty() },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val dur = formatDuration(track.actualDurationMs)
        if (dur.isNotEmpty()) {
            Text(dur, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
        }
        IconButton(
            onClick = hapticAction(HapticKind.UI) { playerViewModel.showTrackOptions(track) },
            modifier = Modifier.size(34.dp),
        ) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.btn_options), modifier = Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
        }
    }
}

// ── Pair, spotlight, promo ─────────────────────────────────────────────────────────────────────────

@Composable
private fun PairShelf(section: HomeSection, playerViewModel: PlayerViewModel) {
    val items = section.content.take(2)
    val gutter = homeGutter()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = gutter)) {
        val horizontal = maxWidth >= 760.dp
        if (horizontal) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items.forEachIndexed { i, item ->
                    PairCard(item, section.notes?.getOrNull(i), i, items.size, horizontal = true, section, playerViewModel, Modifier.weight(1f))
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items.forEachIndexed { i, item ->
                    PairCard(item, section.notes?.getOrNull(i), i, items.size, horizontal = false, section, playerViewModel, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun PairCard(
    item: Any,
    note: HomeItemNote?,
    index: Int,
    count: Int,
    horizontal: Boolean,
    section: HomeSection,
    playerViewModel: PlayerViewModel,
    modifier: Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val tilt = if (pressed) 0f else if (index == 0) -4f else 4f
    val scheme = MaterialTheme.colorScheme
    val surface = if (index == 0) scheme.primaryContainer else scheme.tertiaryContainer
    val onSurface = if (index == 0) scheme.onPrimaryContainer else scheme.onTertiaryContainer
    val shape = if (horizontal) {
        if (index == 0) RoundedCornerShape(topStart = 36.dp, bottomStart = 36.dp, topEnd = 12.dp, bottomEnd = 12.dp)
        else RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp, topEnd = 36.dp, bottomEnd = 36.dp)
    } else {
        groupShape(index, count, outer = 28.dp, inner = 10.dp)
    }
    Box(
        modifier
            .height(if (horizontal) 204.dp else 152.dp)
            .pressScale(interaction, pressedScale = 0.985f)
            .clip(shape)
            .background(surface)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = hapticAction(HapticKind.UI) { openHomeItem(item, section, playerViewModel) },
                onLongClick = if (item is Track || item is Playlist) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showHomeItemOptions(item, playerViewModel)
                    }
                } else null,
            ),
    ) {
        if (note?.image != null) {
            AsyncImage(
                model = note.image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.35f,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Row(
            Modifier
                .fillMaxSize()
                .padding(if (horizontal) 22.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = itemArtwork(item),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(if (horizontal) 150.dp else 112.dp)
                    .graphicsLayer { rotationZ = tilt }
                    .clip(RoundedCornerShape(if (horizontal) 26.dp else 20.dp))
                    .background(scheme.surfaceContainerHighest),
            )
            Spacer(Modifier.width(if (horizontal) 22.dp else 16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = itemTitle(item),
                    style = if (horizontal) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!note?.text.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(note!!.text!!, style = MaterialTheme.typography.bodySmall, color = onSurface.copy(alpha = 0.82f), maxLines = if (horizontal) 3 else 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(if (horizontal) 14.dp else 10.dp))
                Box(
                    Modifier
                        .size(if (horizontal) 44.dp else 36.dp)
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(onSurface),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.PlayArrow, null, tint = surface, modifier = Modifier.size(if (horizontal) 24.dp else 20.dp)) }
            }
        }
    }
}

@Composable
private fun SpotlightCard(section: HomeSection, playerViewModel: PlayerViewModel) {
    val item = section.content.first()
    val note = section.notes?.firstOrNull()
    val track = item as? Track
    val playing = isPlayingTrack(item, playerViewModel)
    val art = itemArtwork(item)
    val gutter = homeGutter()
    val haptic = LocalHapticFeedback.current

    BoxWithConstraints(
        Modifier
            .padding(horizontal = gutter)
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (rememberWindowSizeInfo().isTablet) 36.dp else 28.dp))
            .background(Color(0xFF111114))
            .combinedClickable(
                onClick = hapticAction(HapticKind.UI) { openHomeItem(item, section, playerViewModel) },
                onLongClick = if (item is Track || item is Playlist) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showHomeItemOptions(item, playerViewModel)
                    }
                } else null,
            ),
    ) {
        val wide = maxWidth >= 600.dp
        AsyncImage(
            model = art,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
            alpha = 0.28f,
        )
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.82f), Color.Black.copy(alpha = 0.35f)))),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = if (wide) 244.dp else 184.dp)
                .padding(if (wide) 24.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(if (wide) 196.dp else 116.dp)
                    .clip(RoundedCornerShape(if (wide) 28.dp else 20.dp)),
            )
            Spacer(Modifier.width(if (wide) 24.dp else 16.dp))
            Column(Modifier.weight(1f)) {
                Pill(
                    text = section.subtitle?.takeIf { it.isNotBlank() } ?: stringResource(R.string.sc_selection_todays_pick),
                    container = MaterialTheme.colorScheme.tertiary,
                    content = MaterialTheme.colorScheme.onTertiary,
                    icon = Icons.Rounded.LocalFireDepartment,
                )
                Spacer(Modifier.height(if (wide) 12.dp else 8.dp))
                Text(
                    text = itemTitle(item),
                    style = if (wide) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = itemSubtitle(item),
                    style = if (wide) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!note?.text.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (note?.image != null) {
                            AsyncImage(note.image, null, contentScale = ContentScale.Crop, modifier = Modifier.size(20.dp).clip(CircleShape))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(note!!.text!!, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(if (wide) 16.dp else 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = hapticAction(HapticKind.UI) {
                            if (playing) playerViewModel.togglePlayPause() else openHomeItem(item, section, playerViewModel)
                        },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                        contentPadding = PaddingValues(horizontal = if (wide) 22.dp else 16.dp, vertical = 10.dp),
                    ) {
                        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (playing) stringResource(R.string.action_pause) else stringResource(R.string.action_play), fontWeight = FontWeight.Bold)
                    }
                    if (track != null || item is Playlist) {
                        FilledTonalIconButton(
                            onClick = hapticAction(HapticKind.UI) { showHomeItemOptions(item, playerViewModel) },
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.White.copy(alpha = 0.16f), contentColor = Color.White),
                        ) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.btn_options)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PromoBanner(section: HomeSection, playerViewModel: PlayerViewModel) {
    val promo = section.promo ?: return
    val items = section.content
    val main = if (promo.hasMain) items.firstOrNull() else null
    val rest = if (promo.hasMain) items.drop(1) else items
    val ink = Color(0xFF0F0F12)
    val gutter = homeGutter()

    BoxWithConstraints(
        Modifier
            .padding(horizontal = gutter)
            .fillMaxWidth()
            .heightIn(min = 200.dp)
            .clip(RoundedCornerShape(if (rememberWindowSizeInfo().isTablet) 36.dp else 28.dp))
            .background(ink)
            .let { m -> if (main != null) m.clickable(onClick = hapticAction(HapticKind.UI) { openHomeItem(main, section, playerViewModel) }) else m },
    ) {
        val wide = maxWidth >= 600.dp
        AsyncImage(
            model = promo.mainImage ?: promo.background,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = if (wide) 0.9f else 0.45f,
            modifier = if (wide) Modifier.matchParentSize().padding(start = 180.dp) else Modifier.matchParentSize(),
        )
        Box(
            Modifier
                .matchParentSize()
                .background(
                    if (wide) Brush.horizontalGradient(0.3f to ink, 0.75f to ink.copy(alpha = 0.35f), 1f to Color.Transparent)
                    else Brush.verticalGradient(0.1f to ink.copy(alpha = 0.65f), 0.7f to ink.copy(alpha = 0.88f)),
                ),
        )
        Column(
            Modifier
                .then(if (wide) Modifier.fillMaxWidth(0.64f) else Modifier.fillMaxWidth())
                .padding(if (wide) 26.dp else 20.dp),
        ) {
            when {
                promo.headerImage != null -> AsyncImage(
                    model = promo.headerImage,
                    contentDescription = promo.headerText,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    modifier = Modifier.height(if (wide) 46.dp else 38.dp).widthIn(max = 280.dp),
                )
                !promo.headerText.isNullOrBlank() -> Text(promo.headerText, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, color = Color.White)
                section.title.isNotBlank() -> Text(section.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, color = Color.White)
            }
            if (!promo.description.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(promo.description, style = if (wide) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (rest.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxLines = 2,
                ) {
                    rest.take(6).forEach { item ->
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .clickable(onClick = hapticAction(HapticKind.UI) { openHomeItem(item, section, playerViewModel) })
                                .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AsyncImage(itemArtwork(item), null, contentScale = ContentScale.Crop, modifier = Modifier.size(30.dp).clip(CircleShape))
                            Spacer(Modifier.width(8.dp))
                            Text(itemTitle(item), style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
                        }
                    }
                }
            }
        }
    }
}

// ── Reposts and updates ────────────────────────────────────────────────────────────────────────────

@Composable
private fun RepostCard(item: Any, note: HomeItemNote?, section: HomeSection, playerViewModel: PlayerViewModel) {
    val actor = note?.actor
    val scheme = MaterialTheme.colorScheme
    val cardWidth = if (rememberWindowSizeInfo().isTablet) 212.dp else 184.dp
    Column(Modifier.width(cardWidth)) {
        Row(
            Modifier
                .clip(CircleShape)
                .clickable(enabled = actor != null) { actor?.let { playerViewModel.navigateToPlaylistId = it.profileNavId } }
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val avatar = actor?.avatarUrl?.takeUnless { it.isDefaultAvatar() }?.getHighResAvatarUrl()
            if (!avatar.isNullOrBlank()) {
                AsyncImage(
                    model = avatar,
                    contentDescription = null,
                    error = painterResource(R.drawable.ic_default_user_artwork_placeholder_round),
                    fallback = painterResource(R.drawable.ic_default_user_artwork_placeholder_round),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(32.dp).clip(MaterialShapes.Cookie9Sided.toShape()),
                )
            } else {
                Image(
                    painter = painterResource(R.drawable.ic_default_user_artwork_placeholder_round),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(32.dp).clip(MaterialShapes.Cookie9Sided.toShape()),
                )
            }
            Spacer(Modifier.width(8.dp))
            Column {
                Text(actor?.username.orEmpty(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(stringResource(R.string.sc_reposted), relativeTime(note?.date)).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.height(40.dp), contentAlignment = Alignment.CenterStart) {
            if (!note?.text.isNullOrBlank()) Text(
                note!!.text!!,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 18.dp))
                    .background(scheme.secondaryContainer)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        ShelfCard(item, null, section, playerViewModel, width = cardWidth)
        if (note?.repostUrn != null && note.repostOf != null) {
            com.alananasss.kittytune.ui.player.RepostReactionsRow(
                playerViewModel,
                com.alananasss.kittytune.ui.player.Repost(note.repostUrn, note.repostOf),
                com.alananasss.kittytune.ui.player.RepostEmoji(note.reactions.orEmpty(), note.myReactions.orEmpty().toSet()),
                Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun UpdateCard(item: Any, note: HomeItemNote?, index: Int, section: HomeSection, playerViewModel: PlayerViewModel) {
    val isTablet = rememberWindowSizeInfo().isTablet
    val cardWidth = if (isTablet) 172.dp else 152.dp
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val corner by animateDpAsState(if (pressed) 28.dp else 20.dp, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow), label = "updCorner")
    val scheme = MaterialTheme.colorScheme
    val actor = note?.actor ?: (item as? Track)?.user ?: (item as? Playlist)?.user
    val playing = isPlayingTrack(item, playerViewModel)
    val avatarShape = bubbleShape(index)
    val avatar = actor?.avatarUrl?.takeUnless { it.isDefaultAvatar() }?.getHighResAvatarUrl()
    Column(
        Modifier
            .width(cardWidth)
            .pressScale(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = hapticAction(HapticKind.UI) { openHomeItem(item, section, playerViewModel) },
                onLongClick = if (item is Track || item is Playlist) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showHomeItemOptions(item, playerViewModel)
                    }
                } else null,
            ),
    ) {
        Box(Modifier.size(width = cardWidth, height = cardWidth + 14.dp)) {
            AsyncImage(
                model = itemArtwork(item),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(cardWidth).clip(RoundedCornerShape(corner)).background(scheme.surfaceContainerHighest),
            )
            if (!note?.text.isNullOrBlank()) {
                Pill(note!!.text!!.uppercase(), Modifier.align(Alignment.TopStart).padding(8.dp), container = scheme.tertiaryContainer, content = scheme.onTertiaryContainer)
            }
            if (!avatar.isNullOrBlank()) {
                AsyncImage(
                    model = avatar,
                    contentDescription = null,
                    error = painterResource(R.drawable.ic_default_user_artwork_placeholder_round),
                    fallback = painterResource(R.drawable.ic_default_user_artwork_placeholder_round),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 8.dp)
                        .size(40.dp)
                        .clip(avatarShape)
                        .background(scheme.background)
                        .border(BorderStroke(3.dp, scheme.background), avatarShape),
                )
            } else {
                Image(
                    painter = painterResource(R.drawable.ic_default_user_artwork_placeholder_round),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 8.dp)
                        .size(40.dp)
                        .clip(avatarShape)
                        .background(scheme.background)
                        .border(BorderStroke(3.dp, scheme.background), avatarShape),
                )
            }
            PlayingBadge(playing, Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 22.dp), size = 38.dp)
        }
        Spacer(Modifier.height(6.dp))
        Text(itemTitle(item), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(actor?.username.orEmpty(), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ── Bento & WideTrack ──────────────────────────────────────────────────────────────────────────────

@Composable
private fun BentoShelf(section: HomeSection, tracks: List<Track>, playerViewModel: PlayerViewModel) {
    val lead = tracks.first()
    val pairs = remember(tracks) { tracks.drop(1).chunked(2) }
    val gutter = homeGutter()
    LazyRow(
        contentPadding = PaddingValues(horizontal = gutter),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "lead") { BentoLead(lead, section, playerViewModel) }
        items(pairs, key = { it.first().id }) { pair ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEachIndexed { i, t -> BentoSmall(t, i, pair.size, section, playerViewModel) }
            }
        }
    }
}

@Composable
private fun BentoLead(track: Track, section: HomeSection, playerViewModel: PlayerViewModel) {
    val isTablet = rememberWindowSizeInfo().isTablet
    val size = if (isTablet) 344.dp else 272.dp
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val playing = isPlayingTrack(track, playerViewModel)
    Box(
        Modifier
            .size(size)
            .pressScale(interaction, pressedScale = 0.985f)
            .clip(RoundedCornerShape(if (isTablet) 36.dp else 28.dp))
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = hapticAction(HapticKind.UI) { playFromShelf(section, track, playerViewModel) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    playerViewModel.showTrackOptions(track)
                },
            ),
    ) {
        AsyncImage(track.fullResArtwork, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(
                    track.title.orEmpty(),
                    style = if (isTablet) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(track.displayArtist.ifBlank { track.user?.username.orEmpty() }, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .size(48.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(onClick = hapticAction(HapticKind.UI) { playFromShelf(section, track, playerViewModel) }),
                contentAlignment = Alignment.Center,
            ) {
                if (playing) PlayingBars(true, Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                else Icon(Icons.Rounded.PlayArrow, stringResource(R.string.action_play), tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(26.dp))
            }
        }
    }
}

@Composable
private fun BentoSmall(track: Track, index: Int, count: Int, section: HomeSection, playerViewModel: PlayerViewModel) {
    val isTablet = rememberWindowSizeInfo().isTablet
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val playing = isPlayingTrack(track, playerViewModel)
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .size(width = if (isTablet) 300.dp else 256.dp, height = if (isTablet) 166.dp else 130.dp)
            .pressScale(interaction, pressedScale = 0.985f)
            .clip(groupShape(index, count, outer = 28.dp, inner = 10.dp))
            .background(if (playing) scheme.secondaryContainer else scheme.surfaceContainer)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = hapticAction(HapticKind.UI) { playFromShelf(section, track, playerViewModel) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    playerViewModel.showTrackOptions(track)
                },
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            AsyncImage(
                track.fullResArtwork,
                null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(if (isTablet) 142.dp else 108.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(scheme.surfaceContainerHighest),
            )
            PlayingBadge(playing, Modifier.align(Alignment.Center), size = 40.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title.orEmpty(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(track.displayArtist.ifBlank { track.user?.username.orEmpty() }, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun WideTrackCard(track: Track, section: HomeSection, playerViewModel: PlayerViewModel) {
    val isTablet = rememberWindowSizeInfo().isTablet
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val playing = isPlayingTrack(track, playerViewModel)
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .size(width = if (isTablet) 330.dp else 284.dp, height = if (isTablet) 112.dp else 100.dp)
            .pressScale(interaction, pressedScale = 0.985f)
            .clip(RoundedCornerShape(24.dp))
            .background(if (playing) scheme.secondaryContainer else scheme.surfaceContainer)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = hapticAction(HapticKind.UI) { playFromShelf(section, track, playerViewModel) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    playerViewModel.showTrackOptions(track)
                },
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            AsyncImage(
                track.fullResArtwork,
                null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(if (isTablet) 92.dp else 80.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(scheme.surfaceContainerHighest),
            )
            PlayingBadge(playing, Modifier.align(Alignment.Center), size = 36.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title.orEmpty(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(track.displayArtist.ifBlank { track.user?.username.orEmpty() }, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (track.playbackCount > 0) Pill("▶ ${homeCount(track.playbackCount.toLong())}", container = scheme.secondaryContainer, content = scheme.onSecondaryContainer)
                if (track.likesCount > 0) Pill("♥ ${homeCount(track.likesCount.toLong())}", container = scheme.tertiaryContainer, content = scheme.onTertiaryContainer)
            }
        }
    }
}
