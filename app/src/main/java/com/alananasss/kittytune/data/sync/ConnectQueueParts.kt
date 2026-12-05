package com.alananasss.kittytune.data.sync

import com.alananasss.kittytune.domain.Track

/**
 * Queues of any length over Connect.
 *
 * A queue used to travel inside one message, so it was cut to a window of 500 tracks around the one
 * playing: 5000 liked tracks showed as 500 on the other device, and a transfer took only those along.
 * Now, between two devices that both announce [FEATURE], a queue goes ahead of the message that uses
 * it as "queue_part" messages, and that message names it by version in [ConnectMessage.queueRef]:
 *
 * - The order is sent as compact keys (`source:id`), a few bytes per track.
 * - A track's full body is sent once per connection: the sender remembers what the peer already has
 *   ([QueuePartsSender]), so moving, removing or inserting one track in 5000 costs a few kilobytes,
 *   not the whole queue again.
 * - Parts are small enough to stay far below [ConnectWire.MAX_BYTES], whatever the queue length.
 * - Anything missing on arrival (a dropped frame, a reconnect) asks the sender for a resync, which
 *   starts its memory over and sends everything again.
 *
 * A peer that does not announce [FEATURE] (desktop ≤ 2.0, Android ≤ 3.2) still gets the window of
 * [LEGACY_WINDOW] tracks it expects, and its index commands are translated back ([LegacyQueueView]).
 */
internal object ConnectQueueParts {
    const val FEATURE = "queue-parts"
    /** A bound on memory, not a product limit: far beyond any real queue. */
    const val MAX_TRACKS = 200_000
    const val LEGACY_WINDOW = 500
    const val KEYS_PER_PART = 2_000
    const val BODIES_PER_PART = 200

    fun key(track: Track): String = "${track.source}:${track.id}"

    fun supports(features: String?): Boolean = features.orEmpty().split(',').any { it.trim() == FEATURE }
}

internal data class QueuePart(
    val version: String, val offset: Int, val total: Int, val keys: List<String>, val tracks: List<Track>,
)

/** Outgoing side of one connection: which track bodies the peer holds already. */
internal class QueuePartsSender {
    private val sent = HashMap<String, Int>()

    @Synchronized fun reset() = sent.clear()

    @Synchronized fun parts(queue: List<Track>, version: String): List<QueuePart> {
        val parts = ArrayList<QueuePart>(queue.size / ConnectQueueParts.KEYS_PER_PART + 1)
        var offset = 0
        var keys = ArrayList<String>()
        var bodies = ArrayList<Track>()
        for (track in queue) {
            val key = ConnectQueueParts.key(track)
            val hash = track.hashCode()
            if (sent.put(key, hash) != hash) bodies.add(track)
            keys.add(key)
            if (keys.size >= ConnectQueueParts.KEYS_PER_PART || bodies.size >= ConnectQueueParts.BODIES_PER_PART) {
                parts.add(QueuePart(version, offset, queue.size, keys, bodies))
                offset += keys.size
                keys = ArrayList(); bodies = ArrayList()
            }
        }
        if (keys.isNotEmpty()) parts.add(QueuePart(version, offset, queue.size, keys, bodies))
        return parts
    }
}

/** Incoming side of one connection: track bodies received so far and the queues they assemble. */
internal class QueuePartsReceiver {
    private val tracks = HashMap<String, Track>()
    private var building = ""
    private var keys: Array<String?> = emptyArray()
    private var filled = 0
    private val assembled = LinkedHashMap<String, List<Track>>()

    @Synchronized fun reset() {
        tracks.clear(); building = ""; keys = emptyArray(); filled = 0; assembled.clear()
    }

    /** Takes one part; false when it makes no sense, and the queue it belongs to cannot be built. */
    @Synchronized fun accept(version: String, offset: Int, total: Int, partKeys: List<String>?, bodies: List<Track>?): Boolean {
        val keyList = (partKeys as List<*>?).orEmpty()
        if (version.isBlank() || total !in 1..ConnectQueueParts.MAX_TRACKS || offset < 0 ||
            keyList.isEmpty() || offset + keyList.size > total || keyList.any { it !is String }) return false
        (bodies as List<*>?)?.forEach { if (it is Track) tracks[ConnectQueueParts.key(it)] = it else return false }
        if (tracks.size > 2 * ConnectQueueParts.MAX_TRACKS) tracks.clear()
        if (building != version || keys.size != total) {
            building = version; keys = arrayOfNulls(total); filled = 0
        }
        keyList.forEachIndexed { index, key ->
            if (keys[offset + index] == null) filled++
            keys[offset + index] = key as String
        }
        if (filled == total) {
            val queue = ArrayList<Track>(total)
            for (key in keys) queue.add(tracks[key] ?: return false.also { building = "" })
            assembled.remove(version)
            assembled[version] = queue
            while (assembled.size > 3) assembled.remove(assembled.keys.first())
            building = ""; keys = emptyArray(); filled = 0
        }
        return true
    }

    /** The queue sent as [version], once every part of it has arrived. */
    @Synchronized fun queue(version: String): List<Track>? = assembled[version]
}

/**
 * What a peer without [ConnectQueueParts.FEATURE] sees of a queue: the window of 500 around the
 * track playing, which it validates and indexes into. [offset] maps its indices back to ours.
 */
internal class LegacyQueueView {
    private val window = ConnectQueueWindow(ConnectQueueParts.LEGACY_WINDOW)

    @Synchronized fun of(state: PlaybackSnapshot): Pair<PlaybackSnapshot, Int> {
        if (state.queue.size <= ConnectQueueParts.LEGACY_WINDOW) return state to 0
        val captured = window.capture(state.queue, state.currentIndex) ?: return state to 0
        return state.copy(queue = captured.queue, currentIndex = captured.index) to captured.offset
    }

    /** A queue handed over in a command (transfer, append): a window around its current track. */
    fun forCommand(state: PlaybackSnapshot): PlaybackSnapshot {
        if (state.queue.size <= ConnectQueueParts.LEGACY_WINDOW) return state
        val index = state.currentIndex.coerceIn(0, state.queue.lastIndex)
        val start = ConnectQueueWindow.start(state.queue.size, index, ConnectQueueParts.LEGACY_WINDOW)
        return state.copy(queue = state.queue.subList(start, start + ConnectQueueParts.LEGACY_WINDOW).toList(),
            currentIndex = index - start)
    }
}
