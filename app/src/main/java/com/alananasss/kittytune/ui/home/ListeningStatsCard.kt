@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.alananasss.kittytune.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.ListeningStatsRepository
import com.alananasss.kittytune.data.local.ListeningStatsEvent
import com.alananasss.kittytune.data.local.TopArtistResult
import com.alananasss.kittytune.data.stats.ListeningReports
import com.alananasss.kittytune.domain.getHighResAvatarUrl
import com.alananasss.kittytune.domain.isDefaultAvatar
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.profile.stats.formatDurationShort
import com.alananasss.kittytune.utils.LocaleUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle as DayTextStyle

private val STATS_CARD_PLACEHOLDER_HEIGHT = 170.dp
private val WIDE_CARD_MIN_WIDTH = 640.dp
private val EXTRA_WIDE_CARD_MIN_WIDTH = 960.dp
private const val HOME_TOP_ARTISTS_LIMIT = 3
private val DAY_BARS_WIDTH = 120.dp
private val DAY_BARS_HEIGHT = 54.dp

/**
 * Summary data for the home screen stats card (past seven days, 7-day bars, and top 1–3 artists).
 */
data class HomeStatsSummary(
    val listenedMs: Long,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val topArtists: List<TopArtistResult> = emptyList(),
    val days: List<HomeStatsDays.Day> = emptyList(),
) {
    val topArtist: TopArtistResult? get() = topArtists.firstOrNull()
}

@Composable
fun rememberHomeStatsSummary(): HomeStatsSummary? {
    val repo = ListeningStatsRepository
    val revision by repo.revision.collectAsState()
    val summary by produceState<HomeStatsSummary?>(initialValue = null, key1 = revision) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val zone = ZoneId.systemDefault()
                val now = System.currentTimeMillis()
                val window = ListeningReports.recentWeek(now, zone)
                val snapshot = repo.getSnapshot(window.startMs, window.endMs)
                val events = repo.getRecentEventsBetween(window.startMs, window.endMs, Int.MAX_VALUE)
                val topArtists = resolveTopArtistCovers(
                    artists = repo.getTopArtistsBetween(window.startMs, window.endMs, limit = HOME_TOP_ARTISTS_LIMIT),
                    events = events,
                )
                HomeStatsSummary(
                    listenedMs = snapshot.totalListenMs,
                    uniqueTracks = snapshot.uniqueTracks,
                    uniqueArtists = snapshot.uniqueArtists,
                    topArtists = topArtists,
                    days = HomeStatsDays.lastSeven(
                        events = events.map { it.timestamp to it.listenDurationMs },
                        today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate(),
                        zone = zone,
                    ),
                )
            }.getOrNull()
        }
    }
    return summary
}

/**
 * A summary card on the Home screen showing listening activity from the past week.
 * Responds to screen width: compact 1-column on phones, 2-column on portrait tablets (>= 640dp),
 * and 3-zone (duration, 7-day bars with labels, top 3 artists) on landscape tablets (>= 960dp).
 */
@Composable
fun ListeningStatsCard(
    modifier: Modifier = Modifier,
    onNavigateToStats: () -> Unit,
    onNavigateToYearlyPlayback: () -> Unit = {},
    preloadedSummary: HomeStatsSummary? = rememberHomeStatsSummary(),
    playerViewModel: PlayerViewModel? = null,
) {
    val stats = preloadedSummary ?: run {
        Box(
            modifier
                .fillMaxWidth()
                .height(STATS_CARD_PLACEHOLDER_HEIGHT)
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f)),
        )
        return
    }
    if (stats.listenedMs <= 0L) return

    val onArtistClick: ((TopArtistResult) -> Unit)? = playerViewModel?.let { vm ->
        { artist -> navigateToStatsArtist(vm, artist) }
    }

    val scheme = MaterialTheme.colorScheme
    val topArtists = stats.topArtists.take(HOME_TOP_ARTISTS_LIMIT)
    Surface(
        onClick = hapticAction(HapticKind.UI, onNavigateToStats),
        shape = RoundedCornerShape(28.dp),
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            when {
                maxWidth >= EXTRA_WIDE_CARD_MIN_WIDTH && topArtists.isNotEmpty() ->
                    WideThreeZoneStatsCard(stats, topArtists, onArtistClick)
                maxWidth >= WIDE_CARD_MIN_WIDTH && topArtists.isNotEmpty() ->
                    WideTwoColumnStatsCard(stats, topArtists, onArtistClick)
                else ->
                    CompactStatsCard(stats, topArtists.firstOrNull(), onArtistClick, wideBars = maxWidth >= WIDE_CARD_MIN_WIDTH)
            }
        }
    }
}

private fun navigateToStatsArtist(playerViewModel: PlayerViewModel, artist: TopArtistResult) {
    val permalink = artist.artistPermalink
    if (artist.source == "spotify" && !permalink.isNullOrBlank()) {
        playerViewModel.navigateToSpotifyArtist(permalink.removePrefix("spotify:artist:"))
    } else {
        playerViewModel.resolveAndNavigateToArtist(artist.artistName, artist.artistId)
    }
}

@Composable
private fun CompactStatsCard(
    stats: HomeStatsSummary,
    topArtist: TopArtistResult?,
    onArtistClick: ((TopArtistResult) -> Unit)?,
    wideBars: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
        StatsCardTitleRow()
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            StatsDurationBlock(stats.listenedMs, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            DayBars(
                days = stats.days,
                color = scheme.primary,
                modifier = Modifier
                    .width(if (wideBars) 172.dp else DAY_BARS_WIDTH)
                    .height(DAY_BARS_HEIGHT),
            )
        }
        Spacer(Modifier.height(14.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            FigurePill(stats.uniqueTracks.toString(), stringResource(R.string.listening_stats_unique_tracks))
            FigurePill(stats.uniqueArtists.toString(), stringResource(R.string.listening_stats_unique_artists))
            topArtist?.let { artist ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = (if (onArtistClick != null) {
                        Modifier
                            .clip(CircleShape)
                            .clickable(onClick = hapticAction(HapticKind.UI) { onArtistClick(artist) })
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    } else Modifier),
                ) {
                    ArtistStatsAvatar(artist.artworkUrl, size = 26.dp, containerColor = scheme.surfaceVariant)
                    Text(
                        artist.artistName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 160.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WideTwoColumnStatsCard(
    stats: HomeStatsSummary,
    topArtists: List<TopArtistResult>,
    onArtistClick: ((TopArtistResult) -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = 22.dp, vertical = 18.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            StatsCardTitleRow()
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatsDurationBlock(
                    listenedMs = stats.listenedMs,
                    style = MaterialTheme.typography.headlineLarge,
                    maxFontSize = 32.sp,
                    modifier = Modifier.weight(1f),
                )
                DayBars(stats.days, scheme.primary, Modifier.width(108.dp).height(54.dp))
            }
            Spacer(Modifier.height(14.dp))
            StatsPillsRow(stats.uniqueTracks, stats.uniqueArtists)
        }
        VerticalDivider(
            modifier = Modifier.fillMaxHeight().padding(horizontal = 18.dp, vertical = 4.dp),
            color = scheme.outlineVariant.copy(alpha = 0.45f),
        )
        TopArtistsPanel(
            artists = topArtists,
            onArtistClick = onArtistClick,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
}

@Composable
private fun WideThreeZoneStatsCard(
    stats: HomeStatsSummary,
    topArtists: List<TopArtistResult>,
    onArtistClick: ((TopArtistResult) -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = 22.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(0.88f).fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            StatsCardTitleRow()
            Spacer(Modifier.height(10.dp))
            StatsDurationBlock(stats.listenedMs)
            Spacer(Modifier.height(14.dp))
            StatsPillsRow(stats.uniqueTracks, stats.uniqueArtists)
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = scheme.surfaceContainer,
            modifier = Modifier.weight(0.88f).fillMaxHeight(),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                DayBars(
                    days = stats.days,
                    color = scheme.primary,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    maxBarWidth = 22.dp,
                )
                Spacer(Modifier.height(8.dp))
                DayBarLabels(stats.days)
            }
        }

        TopArtistsPanel(
            artists = topArtists,
            onArtistClick = onArtistClick,
            modifier = Modifier.weight(1.24f).fillMaxHeight(),
        )
    }
}

@Composable
private fun StatsDurationBlock(
    listenedMs: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.displaySmall,
    maxFontSize: TextUnit = 36.sp,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier) {
        Text(
            text = formatDurationShort(listenedMs),
            style = style,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = maxFontSize),
        )
        Text(
            text = stringResource(R.string.listening_stats_period_week_current),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StatsPillsRow(uniqueTracks: Int, uniqueArtists: Int) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FigurePill(uniqueTracks.toString(), stringResource(R.string.listening_stats_unique_tracks))
        FigurePill(uniqueArtists.toString(), stringResource(R.string.listening_stats_unique_artists))
    }
}

@Composable
private fun StatsCardTitleRow() {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.listening_stats_title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(2.dp))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun TopArtistsPanel(
    artists: List<TopArtistResult>,
    onArtistClick: ((TopArtistResult) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = modifier) {
        // The period is already said under the big figure; no week stutter above the artists list.
        Text(
            text = stringResource(R.string.listening_stats_top_artists),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            artists.forEachIndexed { index, artist ->
                TopArtistRankRow(
                    rank = index + 1,
                    artist = artist,
                    onClick = onArtistClick?.let { callback -> { callback(artist) } },
                )
            }
        }
    }
}

@Composable
private fun TopArtistRankRow(
    rank: Int,
    artist: TopArtistResult,
    onClick: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    val featured = rank == 1
    val containerColor = if (featured) scheme.primaryContainer else scheme.surfaceContainerHighest
    val contentColor = if (featured) scheme.onPrimaryContainer else scheme.onSurface
    val secondaryColor = if (featured) scheme.onPrimaryContainer.copy(alpha = 0.8f) else scheme.onSurfaceVariant
    val shape = RoundedCornerShape(if (featured) 16.dp else 14.dp)
    val badgeSize = if (featured) 26.dp else 22.dp

    val rowContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = if (featured) 7.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = badgeSize, minHeight = badgeSize)
                    .background(
                        color = if (featured) scheme.onPrimaryContainer else scheme.surfaceContainer,
                        shape = if (featured) MaterialShapes.Cookie7Sided.toShape() else CircleShape,
                    )
                    .padding(2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = rank.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (featured) scheme.primaryContainer else scheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            ArtistStatsAvatar(
                url = artist.artworkUrl,
                size = if (featured) 28.dp else 24.dp,
                containerColor = if (featured) scheme.primary.copy(alpha = 0.16f) else scheme.surfaceContainer,
                placeholderTint = if (featured) scheme.onPrimaryContainer.copy(alpha = 0.7f) else scheme.onSurfaceVariant.copy(alpha = 0.65f),
            )
            Spacer(Modifier.width(9.dp))
            Text(
                text = artist.artistName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (featured) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val durationText = artistDurationLabel(artist.totalListenMs)
            if (durationText.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = durationText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (featured) FontWeight.Bold else FontWeight.Medium,
                    color = secondaryColor,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }

    if (onClick != null) {
        Surface(
            onClick = hapticAction(HapticKind.UI, onClick),
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            modifier = Modifier.fillMaxWidth(),
            content = rowContent,
        )
    } else {
        Surface(
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            modifier = Modifier.fillMaxWidth(),
            content = rowContent,
        )
    }
}

@Composable
private fun ArtistStatsAvatar(
    url: String?,
    size: Dp,
    containerColor: Color,
    placeholderTint: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
) {
    val usableUrl = url?.takeUnless { it.isDefaultAvatar() }?.let {
        if (it.contains("sndcdn.com")) it.getHighResAvatarUrl() else it
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Person,
            contentDescription = null,
            tint = placeholderTint,
            modifier = Modifier.size(size * 0.6f),
        )
        if (!usableUrl.isNullOrBlank()) {
            AsyncImage(
                model = usableUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun FigurePill(value: String, label: String) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = scheme.surfaceContainerHighest, contentColor = scheme.onSurface) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun DayBars(
    days: List<HomeStatsDays.Day>,
    color: Color,
    modifier: Modifier = Modifier,
    maxBarWidth: Dp? = null,
) {
    val longest = (days.maxOfOrNull { it.listenedMs } ?: 0L).coerceAtLeast(1L)
    Canvas(modifier) {
        if (days.isEmpty()) return@Canvas
        if (maxBarWidth != null) {
            val slot = size.width / days.size
            val barWidth = (slot * 0.62f).coerceAtMost(maxBarWidth.toPx())
            val radius = CornerRadius(barWidth / 2f)
            days.forEachIndexed { i, day ->
                val share = day.listenedMs.toFloat() / longest
                val height = (size.height * share).coerceAtLeast(barWidth.coerceAtMost(8.dp.toPx()))
                val left = slot * i + (slot - barWidth) / 2f
                val alpha = if (i == days.lastIndex) 0.95f else 0.38f
                drawRoundRect(
                    color = color.copy(alpha = alpha),
                    topLeft = Offset(left, size.height - height),
                    size = Size(barWidth, height),
                    cornerRadius = radius,
                )
            }
        } else {
            val gap = 6.dp.toPx()
            val barWidth = (size.width - gap * (days.size - 1)) / days.size
            val radius = CornerRadius(barWidth / 2f)
            days.forEachIndexed { i, day ->
                val share = day.listenedMs.toFloat() / longest
                val height = (size.height * share).coerceAtLeast(barWidth)
                val alpha = if (i == days.lastIndex) 0.95f else 0.38f
                drawRoundRect(
                    color = color.copy(alpha = alpha),
                    topLeft = Offset(i * (barWidth + gap), size.height - height),
                    size = Size(barWidth, height),
                    cornerRadius = radius,
                )
            }
        }
    }
}

@Composable
private fun DayBarLabels(days: List<HomeStatsDays.Day>) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val locale = LocaleUtils.getLocale(context)
    Row(Modifier.fillMaxWidth()) {
        days.forEachIndexed { i, day ->
            val isToday = i == days.lastIndex
            val label = day.date.dayOfWeek.getDisplayName(DayTextStyle.SHORT_STANDALONE, locale)
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isToday) scheme.primary else scheme.onSurfaceVariant,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun artistDurationLabel(ms: Long): String {
    if (ms <= 0L) return ""
    return if (ms < 60_000L) {
        stringResource(R.string.listening_stats_duration_sec, (ms / 1000L).coerceAtLeast(1L))
    } else {
        formatDurationShort(ms)
    }
}

internal fun resolveTopArtistCovers(
    artists: List<TopArtistResult>,
    events: List<ListeningStatsEvent>,
): List<TopArtistResult> {
    if (artists.isEmpty() || events.isEmpty()) return artists
    val realAvatarByArtist = HashMap<String, String>()
    val trackMsByArtist = HashMap<String, MutableMap<Long, Pair<Long, String>>>()

    for (event in events) {
        val names = ListeningStatsRepository.splitArtistNames(event.artistName).ifEmpty { listOf(event.artistName) }
        val primary = names.firstOrNull()?.lowercase()
        val avatar = event.artistAvatarUrl?.takeUnless { it.isDefaultAvatar() }
        if (primary != null && avatar != null) {
            realAvatarByArtist.putIfAbsent(primary, avatar)
        }
        val cover = event.artworkUrl.takeIf { it.isNotBlank() } ?: continue
        for (name in names) {
            val map = trackMsByArtist.getOrPut(name.lowercase()) { HashMap() }
            val existing = map[event.trackId]
            map[event.trackId] = ((existing?.first ?: 0L) + event.listenDurationMs) to (existing?.second ?: cover)
        }
    }

    return artists.map { artist ->
        if (!artist.artworkUrl.isDefaultAvatar()) return@map artist
        val key = artist.artistName.lowercase()
        val fallback = realAvatarByArtist[key]
            ?: trackMsByArtist[key]?.values?.maxByOrNull { it.first }?.second
        if (fallback != null) artist.copy(artworkUrl = fallback) else artist
    }
}

object HomeStatsDays {
    data class Day(val date: LocalDate, val listenedMs: Long)

    fun lastSeven(
        events: List<Pair<Long, Long>>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Day> {
        val byDay = events.groupBy { (at, _) -> Instant.ofEpochMilli(at).atZone(zone).toLocalDate() }
            .mapValues { (_, plays) -> plays.sumOf { it.second } }
        return (6 downTo 0L).map { back ->
            val date = today.minusDays(back)
            Day(date, byDay[date] ?: 0L)
        }
    }
}
