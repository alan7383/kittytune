package com.alananasss.kittytune.ui.library

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction

/** What the downloads page shows. */
internal enum class DownloadsFilter(val label: String, val icon: ImageVector) {
    ALL("downloads_filter_all", Icons.Rounded.DownloadDone),
    TRACKS("profile_tracks", Icons.Rounded.MusicNote),
    PLAYLISTS("lib_playlists", Icons.AutoMirrored.Rounded.QueueMusic),
    ALBUMS("lib_albums", Icons.Rounded.Album),
    STATIONS("lib_stations", Icons.Rounded.Radio),
}

internal enum class DownloadsState { EMPTY, NOTHING_OF_KIND, NO_RESULTS, CONTENT }

/** What is left of the downloads once filtered, searched and sorted. */
internal data class DownloadsView(
    val tracks: List<Track>,
    val playlists: List<Playlist>,
    val showLikes: Boolean,
    val state: DownloadsState,
    val counts: Map<DownloadsFilter, Int>,
)

/** A station is saved like a playlist: only its address tells it apart. */
internal fun Playlist.downloadsKind(): DownloadsFilter = when {
    permalinkUrl?.let { "artist-stations" in it || "track-stations" in it } == true -> DownloadsFilter.STATIONS
    isRealAlbum -> DownloadsFilter.ALBUMS
    else -> DownloadsFilter.PLAYLISTS
}

/**
 * [tracks] and [playlists] come latest first, as the database lists them. The liked songs are a list of songs, so
 * they go with the songs, as in SoundCloud's own app.
 */
internal fun downloadsView(
    tracks: List<Track>,
    playlists: List<Playlist>,
    downloadedLikes: Int,
    likesTitle: String,
    filter: DownloadsFilter,
    query: String,
    sort: TrackSortBy,
): DownloadsView {
    val search = query.trim()
    fun matches(vararg texts: String?) = search.isEmpty() || texts.any { it?.contains(search, ignoreCase = true) == true }
    fun <T> List<T>.sorted(title: (T) -> String?, artist: (T) -> String?): List<T> = when (sort) {
        TrackSortBy.RECENTLY_ADDED -> this
        TrackSortBy.FIRST_ADDED -> reversed()
        TrackSortBy.TITLE_AZ -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { title(it).orEmpty() })
        TrackSortBy.ARTIST_AZ -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { artist(it).orEmpty() })
    }

    val songsShown = filter == DownloadsFilter.ALL || filter == DownloadsFilter.TRACKS
    val shownTracks = if (!songsShown) emptyList() else tracks
        .filter { matches(it.title, it.user?.username) }
        .sorted({ it.title }, { it.user?.username })
    val shownPlaylists = playlists
        .filter { (filter == DownloadsFilter.ALL || it.downloadsKind() == filter) && matches(it.title, it.user?.username) }
        .sorted({ it.title }, { it.user?.username })
    val showLikes = songsShown && downloadedLikes > 0 && matches(likesTitle)

    val kinds = playlists.groupingBy { it.downloadsKind() }.eachCount()
    return DownloadsView(
        tracks = shownTracks,
        playlists = shownPlaylists,
        showLikes = showLikes,
        state = when {
            shownTracks.isNotEmpty() || shownPlaylists.isNotEmpty() || showLikes -> DownloadsState.CONTENT
            search.isNotEmpty() -> DownloadsState.NO_RESULTS
            filter != DownloadsFilter.ALL -> DownloadsState.NOTHING_OF_KIND
            else -> DownloadsState.EMPTY
        },
        counts = DownloadsFilter.entries.associateWith {
            when (it) {
                DownloadsFilter.ALL -> tracks.size + playlists.size
                DownloadsFilter.TRACKS -> tracks.size
                else -> kinds[it] ?: 0
            }
        },
    )
}

/** The filter and the sort last chosen: kept from one visit to the next, forgotten when the account is left. */
internal object DownloadsChoices {
    // Signing out empties this file.
    private fun prefs(context: Context) = context.getSharedPreferences("library_prefs", Context.MODE_PRIVATE)

    fun filter(context: Context): DownloadsFilter = DownloadsFilter.entries.firstOrNull { it.name == prefs(context).getString("downloads_filter", null) } ?: DownloadsFilter.ALL

    fun sort(context: Context): TrackSortBy = TrackSortBy.entries.firstOrNull { it.name == prefs(context).getString("downloads_sort", null) } ?: TrackSortBy.RECENTLY_ADDED

    fun save(context: Context, filter: DownloadsFilter) = prefs(context).edit().putString("downloads_filter", filter.name).apply()

    fun save(context: Context, sort: TrackSortBy) = prefs(context).edit().putString("downloads_sort", sort.name).apply()
}

/** Opens [DownloadsFilterPanel]. Wears the filter in force, so that a filtered page never looks like the whole one. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadsFilterButton(open: Boolean, filter: DownloadsFilter, onToggle: () -> Unit, modifier: Modifier = Modifier, size: Dp = 40.dp, iconSize: Dp = 20.dp) {
    val scheme = MaterialTheme.colorScheme
    val lit = open || filter != DownloadsFilter.ALL
    val container by animateColorAsState(if (lit) scheme.primary else scheme.surfaceVariant)
    val content by animateColorAsState(if (lit) scheme.onPrimary else scheme.onSurfaceVariant)
    val label = str("downloads_filter_show")
    val press = hapticAction(HapticKind.UI, onToggle)
    FilledTonalIconToggleButton(
        checked = open,
        onCheckedChange = { press() },
        shapes = IconButtonDefaults.toggleableShapes(),
        colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
            containerColor = container, contentColor = content, checkedContainerColor = container, checkedContentColor = content,
        ),
        modifier = modifier.size(size),
    ) { Icon(Icons.Rounded.FilterList, contentDescription = label, modifier = Modifier.size(iconSize)) }
}

/** The kinds to choose from while [open]; closed, only the one in force, to take it off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DownloadsFilterPanel(
    open: Boolean,
    filter: DownloadsFilter,
    counts: Map<DownloadsFilter, Int>,
    onSelect: (DownloadsFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        str("downloads_filter_show"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DownloadsFilter.entries.forEach { choice ->
                            FilterTile(str(choice.label), choice.icon, counts[choice] ?: 0, choice == filter, choice.ordinal, { onSelect(choice) })
                        }
                    }
                }
            }
        }
        AnimatedVisibility(!open && filter != DownloadsFilter.ALL, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            // Remembered so that it can still be drawn on its way out.
            val shown = remember { arrayOf(filter) }
            if (filter != DownloadsFilter.ALL) shown[0] = filter
            Box(Modifier.padding(vertical = 8.dp)) {
                FilterTile(
                    str(shown[0].label), shown[0].icon, counts[shown[0]] ?: 0, true, shown[0].ordinal,
                    { onSelect(DownloadsFilter.ALL) }, removeLabel = str("downloads_clear_filters"),
                )
            }
        }
    }
}

/** The way into the liked songs, when some of them are downloaded. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadedLikesRow(subtitle: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = hapticAction(HapticKind.UI, onClick),
        shape = RoundedCornerShape(24.dp),
        color = scheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).background(scheme.primaryContainer, MaterialShapes.Cookie9Sided.toShape()), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Favorite, contentDescription = null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(str("lib_liked_tracks"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = scheme.onSurfaceVariant)
        }
    }
}

/** Under a filtered page: there is more than what it shows. [nothing] when it shows nothing at all. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadsFilteredNote(filter: DownloadsFilter, nothing: Boolean, onClear: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = if (nothing) 40.dp else 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (nothing) {
            Box(Modifier.size(80.dp).background(scheme.secondaryContainer, MaterialShapes.Cookie9Sided.toShape()), contentAlignment = Alignment.Center) {
                Icon(filter.icon, contentDescription = null, tint = scheme.onSecondaryContainer, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(str("lib_downloaded_empty"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
        }
        Text(str("downloads_filtered_note"), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        FilledTonalButton(onClick = hapticAction(HapticKind.UI, onClear), shapes = ButtonDefaults.shapes()) { Text(str("downloads_clear_filters")) }
    }
}
