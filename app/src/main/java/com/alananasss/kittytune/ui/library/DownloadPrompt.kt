package com.alananasss.kittytune.ui.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.common.AppSearchField
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.res.stringResource
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.KittyModalBottomSheet
import com.alananasss.kittytune.ui.common.hapticAction

/**
 * Every "Download" on a list asks which songs first: all of them, the first so many, or the ones ticked. Asked from
 * anywhere (a playlist's page, its menu, the library), shown by one host at the top of the window.
 */
object DownloadPrompt {
    internal class Request(val title: String, val shown: List<Track>, val start: (List<Track>) -> Unit)

    internal var pending by mutableStateOf<Request?>(null)
        private set

    /** Asks which of [playlist]'s songs to download. [shown] is the list as the page sorts or filters it. */
    fun ask(playlist: Playlist, tracks: List<Track>, shown: List<Track> = tracks) {
        if (shown.isEmpty()) return
        pending = Request(playlist.title.orEmpty(), shown) { chosen ->
            DownloadManager.downloadPlaylist(playlist, tracks, chosen)
        }
    }

    fun askLikes(title: String, shown: List<Track>) {
        if (shown.isEmpty()) return
        pending = Request(title, shown) { chosen ->
            DownloadManager.downloadBatch(chosen, DownloadManager.LIKES_BATCH_ID, title, chosen.first().artworkUrl)
        }
    }

    /** Asks for a list whose page knows by itself how to [start] the songs picked. */
    internal fun ask(title: String, shown: List<Track>, start: (List<Track>) -> Unit) {
        if (shown.isNotEmpty()) pending = Request(title, shown, start)
    }

    internal fun dismiss() {
        pending = null
    }
}

/** The "first so many" on offer; all of them is offered on its own. */
internal val DOWNLOAD_COUNTS = listOf(25, 50, 100, 250, 500)

internal fun downloadPresets(missing: Int): List<Int> = DOWNLOAD_COUNTS.filter { it < missing }

/** The songs one click on Download fetches: the first [count] that are not saved yet, or all of them for 0. */
internal fun nextDownloads(shown: List<Track>, savedIds: Set<Long>, count: Int): List<Track> =
    shown.distinctBy { it.id }.filterNot { it.id in savedIds }.let { if (count > 0) it.take(count) else it }

/** Put once near the top of the window. */
@Composable
fun DownloadPromptHost() {
    val request = DownloadPrompt.pending ?: return
    val savedIds by DownloadManager.downloadedIds.collectAsState()
    KittyModalBottomSheet(
        onDismissRequest = { DownloadPrompt.dismiss() },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        DownloadPicker(
            title = request.title,
            tracks = request.shown,
            savedIds = savedIds,
            onDownload = { chosen ->
                DownloadPrompt.dismiss()
                request.start(chosen)
            },
            modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadPicker(
    title: String,
    tracks: List<Track>,
    savedIds: Set<Long>,
    onDownload: (List<Track>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val songs = remember(tracks) { tracks.distinctBy { it.id } }
    val missing = remember(songs, savedIds) { songs.filterNot { it.id in savedIds } }
    var selected by remember(songs) { mutableStateOf(missing.mapTo(HashSet()) { it.id } as Set<Long>) }
    var query by remember { mutableStateOf("") }
    val chosen = remember(missing, selected) { missing.filter { it.id in selected } }
    // The shortcut that matches what is ticked: ticking the first 50 by hand lights "50" up as well.
    val isFirstOnes = remember(missing, chosen) { chosen.isNotEmpty() && chosen.last() === missing[chosen.size - 1] }
    val shown = remember(songs, query) {
        if (query.isBlank()) songs else songs.filter {
            it.title?.contains(query.trim(), ignoreCase = true) == true || it.displayArtist.contains(query.trim(), ignoreCase = true)
        }
    }
    fun pick(count: Int) {
        selected = missing.take(count).mapTo(HashSet()) { it.id }
    }

    Column(modifier.fillMaxWidth()) {
        Text(stringResource(R.string.download_pick_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (title.isNotBlank()) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(16.dp))
        // How many of the first ones; ticking songs by hand lights the one that matches, if any.
        val counts = listOf(missing.size) + downloadPresets(missing.size) + 0
        ExpressiveConnectedButtonGroup(
            options = counts.distinct(),
            selectedOption = chosen.size.takeIf { it == 0 || isFirstOnes },
            onOptionSelected = ::pick,
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            fillMaxWidth = false,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            uncheckedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            labelProvider = { count ->
                val spoken = stringResource(R.string.download_pick_first, count)
                Text(
                    when (count) {
                        0 -> stringResource(R.string.download_pick_none)
                        missing.size -> stringResource(R.string.download_pick_all)
                        else -> count.toString()
                    },
                    maxLines = 1,
                    modifier = if (count == 0 || count == missing.size) Modifier else Modifier.semantics { contentDescription = spoken },
                )
            },
        )
        if (songs.size > 10) {
            Spacer(Modifier.height(8.dp))
            AppSearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = stringResource(R.string.download_pick_search),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f, fill = false).clip(RoundedCornerShape(24.dp)),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(shown, key = { _, track -> track.id }) { index, track ->
                val top = if (index == 0) 24.dp else 6.dp
                val bottom = if (index == shown.lastIndex) 24.dp else 6.dp
                PickerRow(track, track.id in selected, track.id in savedIds, RoundedCornerShape(top, top, bottom, bottom)) {
                    selected = if (track.id in selected) selected - track.id else selected + track.id
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = hapticAction(HapticKind.UI) { onDownload(chosen) },
            enabled = chosen.isNotEmpty(),
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Icon(Icons.Rounded.Download, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.download_pick_action, chosen.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PickerRow(track: Track, ticked: Boolean, saved: Boolean, shape: Shape, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val lit = ticked && !saved
    val container by animateColorAsState(if (lit) colors.secondaryContainer else colors.surfaceContainerHigh, label = "pickerRow")
    val toggle = hapticAction(HapticKind.UI, onToggle)
    Surface(
        checked = ticked || saved,
        onCheckedChange = { toggle() },
        enabled = !saved,
        shape = shape,
        color = container,
        contentColor = if (lit) colors.onSecondaryContainer else colors.onSurface,
    ) {
        Row(
            Modifier.fillMaxWidth().alpha(if (saved) 0.5f else 1f).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(colors.surfaceContainerHighest),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    track.title.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    track.displayArtist,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (lit) colors.onSecondaryContainer.copy(alpha = 0.85f) else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (saved) Icon(Icons.Rounded.DownloadDone, stringResource(R.string.btn_downloaded), Modifier.padding(horizontal = 3.dp).size(22.dp), colors.primary)
            else TickBadge(lit)
        }
    }
}

/** A song taken wears the app's cookie, one left out an empty ring. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TickBadge(ticked: Boolean) {
    val colors = MaterialTheme.colorScheme
    val scale by animateFloatAsState(if (ticked) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "pickerTick")
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(22.dp).border(2.dp, colors.outline.copy(alpha = if (ticked) 0f else 1f), CircleShape))
        Box(
            Modifier.matchParentSize().graphicsLayer { scaleX = scale; scaleY = scale }
                .background(colors.primary, MaterialShapes.Cookie9Sided.toShape()),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(18.dp)) }
    }
}
