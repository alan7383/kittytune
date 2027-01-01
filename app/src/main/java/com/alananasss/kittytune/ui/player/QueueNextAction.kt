package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.domain.Track

/** Queue entries are occurrences: upcoming entries move, played entries are queued again. */
internal sealed interface QueueNextAction {
    data class Move(val from: Int, val to: Int) : QueueNextAction
    data class Replay(val index: Int) : QueueNextAction
    data object None : QueueNextAction
}

internal fun queueNextAction(size: Int, current: Int, selected: Int): QueueNextAction = when {
    current !in 0 until size || selected !in 0 until size || selected == current -> QueueNextAction.None
    selected < current -> QueueNextAction.Replay(selected)
    else -> QueueNextAction.Move(selected, current + 1)
}

/**
 * Where the entry a menu was opened on is now. A peer's queue is rebuilt whenever it is sent again, while a list
 * showing an equal queue keeps the entries it had, so the same entry is not always the same object: after the
 * exact one, an equal song at [index] is the entry, then the closest copy of it.
 */
internal fun menuQueueIndex(queue: List<Track>, index: Int, track: Track): Int {
    if (queue.getOrNull(index) === track) return index
    val exact = queue.indexOfFirst { it === track }
    if (exact >= 0) return exact
    return queue.indices.filter { queue[it].id == track.id }.minByOrNull { kotlin.math.abs(it - index) } ?: -1
}
