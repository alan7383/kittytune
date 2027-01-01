@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.studio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.upload.PAGE_BOTTOM
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.data.studio.InsightItem
import com.alananasss.kittytune.data.studio.InsightPlace
import com.alananasss.kittytune.data.studio.InsightPoint
import com.alananasss.kittytune.data.studio.Insights
import com.alananasss.kittytune.data.studio.StudioMetric
import com.alananasss.kittytune.data.studio.StudioWindow
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.Tip
import com.alananasss.kittytune.ui.profile.artistGutter
import com.alananasss.kittytune.ui.profile.GROUP_GAP
import com.alananasss.kittytune.ui.profile.artistGroupShape
import com.alananasss.kittytune.ui.profile.compactCount
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The artist's statistics, or one track's: a period, a metric, how it went over time, and where it came from.
 * SoundCloud's own app opens a web page for these.
 */
@Composable
fun InsightsScreen(studio: ArtistStudio, links: StudioLinks, startMetric: StudioMetric, startWindow: StudioWindow, trackId: Long, trackTitle: String) {
    var metric by remember { mutableStateOf(startMetric) }
    var window by remember { mutableStateOf(startWindow) }
    LaunchedEffect(studio, metric, window, trackId) { studio.loadInsights(metric, window, trackId) }
    val insights = studio.insights

    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding(), contentPadding = PaddingValues(start = artistGutter(), end = artistGutter(), top = 12.dp, bottom = PAGE_BOTTOM)) {
        item(key = "header") {
            StudioPageHeader(str("studio_insights"), trackTitle.ifBlank { str("studio_all_tracks") }, Icons.Rounded.BarChart, links.back) {
                if (studio.insightsLoading) LoadingIndicator(Modifier.size(40.dp))
                Tip(str("studio_open_web")) {
                    FilledTonalIconButton(onClick = hapticAction(HapticKind.UI) { links.web(WEB_INSIGHTS_URL) }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, str("studio_open_web"))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            ExpressiveConnectedButtonGroup(
                options = StudioWindow.entries,
                selectedOption = window,
                onOptionSelected = { window = it },
                fillMaxWidth = true,
                labelProvider = { Text(it.label(), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (it == window) FontWeight.Bold else FontWeight.Medium) },
            )
            Spacer(Modifier.height(8.dp))
        }
        if (insights == null) {
            if (!studio.insightsLoading) item(key = "failed") {
                StudioNotice(Icons.Rounded.CloudOff, str("studio_section_error"), null, str("studio_retry")) { studio.loadInsights(metric, window, trackId) }
            }
            return@LazyColumn
        }
        item(key = "metrics") { MetricTiles(insights, metric) { metric = it } }
        item(key = "chart") {
            Spacer(Modifier.height(GROUP_GAP))
            InsightChart(insights.points.orEmpty(), window, metric)
        }
        val empty = insights.tracks.isEmpty() && insights.fans.isEmpty() && insights.countries.isEmpty() && insights.cities.isEmpty() && insights.playlists.isEmpty()
        if (empty) {
            item(key = "empty") {
                Spacer(Modifier.height(24.dp))
                StudioNotice(Icons.Rounded.BarChart, str("studio_no_listeners"), str("studio_no_listeners_desc"))
            }
            return@LazyColumn
        }
        if (insights.fans.isNotEmpty()) item(key = "fans") {
            StudioSectionTitle(str("studio_top_listeners"), Icons.Rounded.Group, 2)
            FanRows(insights.fans, metric, studio, links)
        }
        if (insights.tracks.isNotEmpty()) item(key = "tracks") {
            StudioSectionTitle(str("studio_top_tracks"), Icons.Rounded.MusicNote, 0)
            ItemRows(insights.tracks) { links.insights(metric, window, it.id, it.name) }
        }
        item(key = "places") {
            BoxWithConstraints {
                if (maxWidth >= STUDIO_WIDE && insights.countries.isNotEmpty() && insights.cities.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Column(Modifier.weight(1f)) { Countries(insights.countries) }
                        Column(Modifier.weight(1f)) { Cities(insights.cities) }
                    }
                } else Column {
                    if (insights.countries.isNotEmpty()) Countries(insights.countries)
                    if (insights.cities.isNotEmpty()) Cities(insights.cities)
                }
            }
        }
        if (insights.playlists.isNotEmpty()) item(key = "playlists") {
            StudioSectionTitle(str("studio_top_playlists"), Icons.AutoMirrored.Rounded.QueueMusic, 5)
            ShareBars(insights.playlists.map { it.name to it.count })
        }
        if (insights.sources.isNotEmpty()) item(key = "sources") {
            StudioSectionTitle(str("studio_sources"), Icons.Rounded.AutoAwesome, 6, str("studio_sources_desc"))
            ShareBars(insights.sources.map { it.name to it.count })
        }
        item(key = "end") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun StudioWindow.label(): String = when (this) {
    StudioWindow.DAYS_7 -> str("studio_7_days")
    StudioWindow.DAYS_30 -> str("studio_30_days")
    StudioWindow.MONTHS_12 -> str("studio_12_months")
    StudioWindow.ALL_TIME -> str("studio_all_time")
}

@Composable
private fun MetricTiles(insights: Insights, selected: StudioMetric, onSelect: (StudioMetric) -> Unit) {
    val metrics = StudioMetric.entries
    StudioTiles(metrics.size) { index, modifier, shape ->
        val metric = metrics[index]
        val on = metric == selected
        val ink = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
        StudioBlock(
            shape,
            modifier,
            onClick = hapticAction(HapticKind.UI) { onSelect(metric) },
            color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(metric.icon, null, tint = ink, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(metric.label(), style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(6.dp))
            Text(insights.totals?.let { compactCount(it.of(metric)) } ?: "–", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = ink, maxLines = 1)
        }
    }
}

/** The years before the first play say nothing: they are left out, down to two bars. */
internal fun trimmed(points: List<InsightPoint>, window: StudioWindow): List<InsightPoint> {
    if (window != StudioWindow.ALL_TIME) return points
    val first = points.indexOfFirst { it.value > 0 }
    return if (first < 0) points.takeLast(2) else points.drop(minOf(first, (points.size - 2).coerceAtLeast(0)))
}

private fun InsightPoint.day(window: StudioWindow, long: Boolean): String {
    val pattern = when (window) {
        StudioWindow.ALL_TIME -> "yyyy"
        StudioWindow.MONTHS_12 -> if (long) "MMMM yyyy" else "MMM"
        else -> if (long) "EEEE d MMMM" else "d MMM"
    }
    return DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(Instant.ofEpochMilli(timeMs).atZone(ZoneOffset.UTC))
}

/** One bar a day, month or year. The one under the pointer, or touched, says its date and count above. */
@Composable
private fun InsightChart(all: List<InsightPoint>, window: StudioWindow, metric: StudioMetric) {
    val points = remember(all, window) { trimmed(all, window) }
    var chosen by remember(points) { mutableStateOf<Int?>(null) }
    val top = points.maxOfOrNull { it.value } ?: 0L
    val bar = MaterialTheme.colorScheme.primary
    val quiet = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val spoken = metric.label() + ". " + points.joinToString { "${it.day(window, true)}: ${it.value}" }

    StudioBlock(artistGroupShape(0, 1, outer = 24.dp), padding = 20.dp) {
        val point = chosen?.let(points::getOrNull)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                point?.let { compactCount(it.value) } ?: compactCount(points.sumOf { it.value }),
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "${metric.label()} · ${point?.day(window, true) ?: window.label()}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Row {
            Canvas(
                Modifier.weight(1f).height(180.dp).semantics { contentDescription = spoken }
                    .pointerInput(points) {
                        fun at(x: Float) = (x / size.width * points.size).toInt().takeIf { it in points.indices }
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val x = event.changes.first().position.x
                                when (event.type) {
                                    PointerEventType.Exit -> chosen = null
                                    PointerEventType.Enter, PointerEventType.Move, PointerEventType.Press -> chosen = at(x)
                                }
                            }
                        }
                    },
            ) {
                for (line in 0..2) {
                    val y = size.height * line / 2f
                    drawLine(grid, Offset(0f, y.coerceIn(0.5f, size.height - 0.5f)), Offset(size.width, y.coerceIn(0.5f, size.height - 0.5f)), 1f)
                }
                if (points.isEmpty() || top <= 0L) return@Canvas
                val slot = size.width / points.size
                val thickness = (slot - 2.dp.toPx()).coerceIn(1f, 40.dp.toPx())
                val radius = CornerRadius(minOf(4.dp.toPx(), thickness / 2f))
                points.forEachIndexed { index, it ->
                    if (it.value <= 0L) return@forEachIndexed
                    val height = (size.height * it.value / top).coerceAtLeast(3.dp.toPx())
                    val left = slot * index + (slot - thickness) / 2f
                    val shape = Path().apply {
                        addRoundRect(RoundRect(left, size.height - height, left + thickness, size.height, topLeftCornerRadius = radius, topRightCornerRadius = radius))
                    }
                    drawPath(shape, if (chosen == null || chosen == index) bar else quiet)
                }
            }
            Column(Modifier.padding(start = 10.dp).height(180.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(compactCount(top), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("0", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (points.size > 1) {
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().padding(end = 24.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(points.first(), points[points.size / 2], points.last()).distinct().forEach {
                    Text(it.day(window, false), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ItemRows(items: List<InsightItem>, onOpen: (InsightItem) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
        items.forEachIndexed { index, item ->
            StudioBlock(artistGroupShape(index, items.size, outer = 24.dp), padding = 12.dp, onClick = hapticAction(HapticKind.UI) { onOpen(item) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${index + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(28.dp))
                    StudioCover(item.artworkUrl, 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(item.name.ifBlank { str("studio_deleted_track") }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(compactCount(item.count), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun Countries(places: List<InsightPlace>) {
    StudioSectionTitle(str("studio_top_countries"), Icons.Rounded.Public, 3)
    // SoundCloud only has the names in English; the system knows them in the reader's language.
    ShareBars(places.map { place ->
        val local = place.countryCode?.let { code -> Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.getDefault()) }
        (local?.takeIf { it.isNotBlank() && it != place.countryCode } ?: place.name) to place.count
    })
}

@Composable
private fun Cities(places: List<InsightPlace>) {
    StudioSectionTitle(str("studio_top_cities"), Icons.Rounded.LocationCity, 4)
    ShareBars(places.map { listOfNotNull(it.name, it.countryCode).joinToString(", ") to it.count })
}

/** Names and counts, each with a bar as long as its part of the largest. */
@Composable
private fun ShareBars(rows: List<Pair<String, Long>>) {
    val top = rows.maxOf { it.second }.coerceAtLeast(1L)
    Column(verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
        rows.forEachIndexed { index, (name, count) ->
            StudioBlock(artistGroupShape(index, rows.size, outer = 24.dp), padding = 14.dp) {
                Row {
                    Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(compactCount(count), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    Box(Modifier.fillMaxWidth(count.toFloat() / top).fillMaxHeight().clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
    }
}
