package com.alananasss.kittytune.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Playlists longer than SoundCloud's 500 tracks (issue #128).
 *
 * SoundCloud keeps 500 tracks per playlist ([PlaylistTrackEdits.MAX_TRACKS]). With the experimental option on,
 * what does not fit goes to *parts*: more playlists of the same account, titled "Title (2)", "Title (3)"…,
 * that KittyTune joins back into the first one, the *head*. On SoundCloud they stay separate playlists.
 *
 * A part is recognised by a line KittyTune writes at the end of its description, never by its title:
 * a title rule would join playlists that only look alike, and break as soon as one is renamed. The line
 * names the head by its urn, so the phone and the desktop agree on the chain whichever one made it.
 *
 * The head is never touched. In this app the head's own list holds the whole chain; on SoundCloud the head
 * holds the first tracks and each part the next ones, in order.
 */
object PlaylistParts {

    private const val MARKER_PREFIX = "↳ KittyTune · part"
    private val MARKER = Regex("""↳ KittyTune · part (\d+) of soundcloud:playlists:(\d+)""")
    private val NUMBERED_TITLE = Regex("""^(.*?)\s*(?:\((\d+)\)|#\s*(\d+))\s*$""")

    /** A part: which head it continues, and its place, 2 for the first part. */
    data class PartRef(val headId: Long, val index: Int)

    fun marker(headId: Long, index: Int): String = "$MARKER_PREFIX $index of soundcloud:playlists:$headId"

    /** The part [description] declares itself to be, if any. */
    fun parse(description: String?): PartRef? {
        val m = MARKER.find(description ?: return null) ?: return null
        val index = m.groupValues[1].toIntOrNull() ?: return null
        val head = m.groupValues[2].toLongOrNull() ?: return null
        if (index < 2 || head <= 0) return null
        return PartRef(head, index)
    }

    /** [description] without any part line, as the user wrote it. */
    fun withoutMarker(description: String?): String =
        description.orEmpty().lines().filterNot { it.trim().startsWith(MARKER_PREFIX) }
            .joinToString("\n").trimEnd()

    /** [description] with its part line set to [headId] / [index], keeping what the user wrote above it. */
    fun withMarker(description: String?, headId: Long, index: Int): String {
        val base = withoutMarker(description)
        return if (base.isBlank()) marker(headId, index) else "$base\n\n${marker(headId, index)}"
    }

    fun partTitle(headTitle: String, index: Int): String = "${headTitle.trim()} ($index)"

    /**
     * The number in a title like "Title (2)" or "Title #2" whose base is [headTitle], or null.
     * Only used to put likely parts first when the user links playlists by hand.
     */
    fun numberedAfter(headTitle: String, title: String): Int? {
        val m = NUMBERED_TITLE.matchEntire(title.trim()) ?: return null
        if (!m.groupValues[1].trim().equals(headTitle.trim(), ignoreCase = true)) return null
        return (m.groupValues[2].ifEmpty { m.groupValues[3] }).toIntOrNull()
    }

    /**
     * An append to a chain.
     *
     * @param lists the chain's lists after the append: the head first, then each part.
     * @param changed indexes in [lists] that must be written back.
     * @param added the requested tracks that are new to the chain and fit in it.
     * @param overflow the requested tracks that are new to the chain and fit in none of its lists.
     */
    data class ChainAppend(val lists: List<List<Long>>, val changed: Set<Int>, val added: List<Long>, val overflow: List<Long>)

    /**
     * Appends [newIds] at the end of the chain [lists] (head first), up to [limit] tracks per list.
     *
     * New tracks only go to the last list: filling a gap in an earlier part would put them in the middle of the
     * playlist. A track already anywhere in the chain is not added again.
     */
    fun planChainAppend(lists: List<List<Long>>, newIds: List<Long>, limit: Int = PlaylistTrackEdits.MAX_TRACKS): ChainAppend {
        require(lists.isNotEmpty())
        val present = lists.flatten().filter { it > 0 }.toHashSet()
        val fresh = newIds.filter { it > 0 && present.add(it) }
        val last = lists.last().filter { it > 0 }
        val room = (limit - last.size).coerceAtLeast(0)
        val fits = fresh.take(room)
        val overflow = fresh.drop(room)
        val result = lists.toMutableList()
        result[result.lastIndex] = last + fits
        val changed = if (fits.isNotEmpty()) setOf(result.lastIndex) else emptySet()
        return ChainAppend(result, changed, fits, overflow)
    }

    /**
     * The chain [lists] laid out again in [orderedIds]'s order, [limit] per list, keeping the number of lists.
     * Tracks of [lists] missing from [orderedIds] keep their place after the ordered ones.
     * Returns null if the tracks do not fit in that many lists.
     */
    fun repack(lists: List<List<Long>>, orderedIds: List<Long>, limit: Int = PlaylistTrackEdits.MAX_TRACKS): List<List<Long>>? {
        val all = lists.flatten().filter { it > 0 }
        val allSet = all.toHashSet()
        val ordered = orderedIds.filter { it in allSet }.distinct()
        val orderedSet = ordered.toHashSet()
        val joined = ordered + all.filter { it !in orderedSet }
        if (joined.size > limit * lists.size) return null
        val chunks = joined.chunked(limit)
        return List(lists.size) { chunks.getOrElse(it) { emptyList() } }
    }
}

/**
 * Which owned playlists are parts of which head, on this device.
 *
 * Never the truth: rebuilt from the part lines each time the account's own playlists are read
 * ([replaceFromDiscovery]), so a part made on the desktop shows up here. Parts made on this device are
 * added at once ([addPart]) because SoundCloud can take a moment to list a new playlist.
 */
object PlaylistPartsStore {
    private const val PREFS = "playlist_parts"
    private const val KEY = "chains"

    private var prefs: android.content.SharedPreferences? = null
    private val _chains = MutableStateFlow<Map<Long, List<Long>>>(emptyMap())

    /** Head id to its parts' ids, in order. */
    val chains: StateFlow<Map<Long, List<Long>>> = _chains.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _chains.value = decode(p.getString(KEY, null))
    }

    fun partsOf(headId: Long): List<Long> = _chains.value[headId].orEmpty()

    fun headOf(partId: Long): Long? = _chains.value.entries.firstOrNull { partId in it.value }?.key

    fun isPart(playlistId: Long): Boolean = headOf(playlistId) != null

    fun allPartIds(): Set<Long> = _chains.value.values.flatten().toHashSet()

    fun addPart(headId: Long, partId: Long) = edit { map ->
        val parts = map[headId].orEmpty()
        if (partId in parts) map else map + (headId to parts + partId)
    }

    fun removePart(headId: Long, partId: Long) = edit { map ->
        val parts = map[headId].orEmpty() - partId
        if (parts.isEmpty()) map - headId else map + (headId to parts)
    }

    fun removeHead(headId: Long) = edit { it - headId }

    /**
     * The chains found in the account's own playlists.
     *
     * [discovered] wins for every part it lists. A known part that is in [listedIds] without a part line was
     * unlinked, so it goes, and so does a chain whose head is no longer listed. A known part not listed at all
     * is kept: SoundCloud may not list a new one yet, and a part deleted elsewhere is dropped the first time an
     * edit cannot fetch it.
     */
    fun replaceFromDiscovery(discovered: Map<Long, List<Long>>, listedIds: Set<Long>) = edit { old ->
        val claimed = discovered.values.flatten().toHashSet()
        val result = discovered.mapValues { it.value.toMutableList() }.toMutableMap()
        for ((head, parts) in old) {
            if (head !in listedIds) continue
            for (part in parts) {
                if (part in claimed || part in listedIds) continue
                result.getOrPut(head) { mutableListOf() }.add(part)
            }
        }
        result.filterValues { it.isNotEmpty() }
    }

    private fun edit(transform: (Map<Long, List<Long>>) -> Map<Long, List<Long>>) {
        _chains.update { old ->
            val next = transform(old)
            if (next != old) prefs?.edit()?.putString(KEY, encode(next))?.apply()
            next
        }
    }

    internal fun encode(map: Map<Long, List<Long>>): String =
        map.entries.joinToString(";") { (head, parts) -> "$head:${parts.joinToString(",")}" }

    internal fun decode(raw: String?): Map<Long, List<Long>> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split(';').mapNotNull { entry ->
            val head = entry.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
            val parts = entry.substringAfter(':', "").split(',').mapNotNull { it.toLongOrNull() }
            if (parts.isEmpty()) null else head to parts
        }.toMap()
    }
}
