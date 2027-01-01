package com.alananasss.kittytune.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.alananasss.kittytune.domain.Track

internal sealed interface QueueListItem {
    data class PastHeader(val count: Int, val isExpanded: Boolean) : QueueListItem
    data class UpNextHeader(val count: Int) : QueueListItem
    data class AutoplayHeader(val hasSongs: Boolean) : QueueListItem
    data class TrackItem(val queueIndex: Int, val track: Track, val isCompact: Boolean = false) : QueueListItem
}

internal const val RECENT_QUEUE_TRACKS = 3

/**
 * The queue prefix is one section, including skipped and restored entries. [autoplayFrom] is where the songs autoplay
 * added begin, or null when autoplay has no say in this queue.
 */
internal fun queueListItems(
    queue: List<Track>,
    currentIndex: Int,
    pastExpanded: Boolean,
    keepPlayedTracksVisible: Boolean = false,
    autoplayFrom: Int? = null,
): List<QueueListItem> = buildList {
    val pastCount = currentIndex.coerceIn(0, queue.size)
    val pickedEnd = autoplayFrom ?: queue.size
    if (pastCount > 0) add(QueueListItem.PastHeader(pastCount, pastExpanded))
    val firstVisible = if (pastExpanded || keepPlayedTracksVisible) 0 else (pastCount - RECENT_QUEUE_TRACKS).coerceAtLeast(0)
    for (index in firstVisible until queue.size) {
        if (index == currentIndex + 1 && index > 0 && index < pickedEnd) {
            add(QueueListItem.UpNextHeader(pickedEnd - index))
        }
        if (index == autoplayFrom) add(QueueListItem.AutoplayHeader(hasSongs = true))
        val isCompact = keepPlayedTracksVisible && !pastExpanded && index < pastCount
        add(QueueListItem.TrackItem(index, queue[index], isCompact))
    }
    if (autoplayFrom == queue.size && queue.isNotEmpty()) add(QueueListItem.AutoplayHeader(hasSongs = false))
}

/** Preserve the selected occurrence when filtering a playlist, even with repeated ids. */
internal fun filteredQueueIndex(queue: List<Track>, index: Int, keep: (Track) -> Boolean): Int {
    val selected = queue.getOrNull(index) ?: return -1
    if (!keep(selected)) return -1
    return queue.take(index).count(keep)
}

/** A saved or live position wins over a lookup by song id. */
internal fun resolveQueueIndex(queue: List<Track>, trackId: Long?, preferredIndex: Int): Int {
    if (trackId == null) return -1
    if (queue.getOrNull(preferredIndex)?.id == trackId) return preferredIndex
    return queue.indexOfFirst { it.id == trackId }
}

/** Match an entry across the live and original order without deleting every copy of a song. */
internal fun matchingQueueIndex(source: List<Track>, index: Int, target: List<Track>): Int {
    val track = source.getOrNull(index) ?: return -1
    val referenceMatches = target.indices.filter { target[it] === track }
    if (referenceMatches.size == 1) return referenceMatches.single()
    val occurrence = source.take(index).count { it.id == track.id }
    return target.indices.filter { target[it].id == track.id }.getOrNull(occurrence) ?: -1
}

/** Where autoplay's songs begin in the queue on screen, or null when it has no say in it. */
@Composable
internal fun PlayerViewModel.rememberAutoplayStart(): Int? {
    LaunchedEffect(this) { refreshAutoplaySetting() }
    val queue = uiQueueState
    val currentIndex = uiCurrentQueueIndex
    val suggested = autoplaySongIds
    val isShown = showsAutoplaySection
    return remember(queue, currentIndex, suggested, isShown) {
        if (isShown) AutoplayStation.endOfPicked(queue, currentIndex, suggested) else null
    }
}
