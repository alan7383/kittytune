package com.alananasss.kittytune.data.sync

import com.alananasss.kittytune.domain.Track

/**
 * Captures an immutable queue once per queue change/window shift, not per playhead tick.
 *
 * [max] is the window: [MAX_QUEUE] tracks, what a peer without [ConnectQueueParts.FEATURE] accepts.
 * The local renderer captures with no bound, since Connect carries queues of any length.
 */
internal class ConnectQueueWindow(private val max: Int = MAX_QUEUE) {
    data class Window(val queue: List<Track>, val index: Int, val offset: Int)
    private var source: List<Track>? = null
    private var sourceSize = -1
    private var offset = -1
    private var captured: List<Track> = emptyList()

    fun capture(queue: List<Track>, index: Int): Window? {
        if (index !in queue.indices) return null
        val start = start(queue.size, index, max)
        // The size check catches a list changed in place, which keeps its identity.
        if (source !== queue || sourceSize != queue.size || offset != start) {
            captured = queue.subList(start, minOf(queue.size, start + max)).toList()
            source = queue
            sourceSize = queue.size
            offset = start
        }
        return Window(captured, index - start, start)
    }

    companion object {
        const val MAX_QUEUE = ConnectQueueParts.LEGACY_WINDOW
        fun start(size: Int, index: Int, max: Int = MAX_QUEUE): Int = if (size > max)
            (index - max / 2).coerceIn(0, size - max) else 0

        fun sameTracks(first: List<Track>, second: List<Track>): Boolean =
            first === second || first.size == second.size && first.indices.all {
                first[it].id == second[it].id && first[it].source == second[it].source
            }
    }
}
