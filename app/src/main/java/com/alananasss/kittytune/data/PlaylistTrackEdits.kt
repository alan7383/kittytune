package com.alananasss.kittytune.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * The rules for changing the track list of a SoundCloud playlist (issue #171).
 *
 * SoundCloud has no "add one track" call: an edit reads the playlist, changes the list and writes
 * the whole list back. Two things went wrong with that.
 *
 * - **SoundCloud keeps 500 tracks at most and says nothing.** A PUT of 503 track urns answers 200
 *   and stores the first 500. The device that made the edit had already put the 503 in its own
 *   database, so it showed 503 while every other device, reading SoundCloud, showed 500.
 * - **Two edits in flight overwrite each other.** Adding tracks one after the other started one
 *   read-then-write per track. Both read the same list, each wrote it back with only its own
 *   track, and the second write erased the first: tracks "disappeared" from the playlist.
 *
 * So every edit of one playlist goes through [withPlaylistLock], an append is capped by
 * [planAppend] with what did not fit reported back, and a list read incomplete is never written
 * back ([isComplete]) — writing it would delete everything it missed.
 *
 * The cap is SoundCloud's, checked against its API ("Tracks cannot exceed the maximum length of
 * 500"), and only for what goes there: likes, local playlists and tracks from other services
 * ([isSoundCloudTrack]) have no limit.
 */
object PlaylistTrackEdits {

    /** The most tracks SoundCloud keeps in one playlist. Past this a write is silently truncated. */
    const val MAX_TRACKS = 500

    /**
     * What an append writes and what happened to the tracks asked for.
     *
     * @param trackIds the full list to send to SoundCloud.
     * @param added the requested tracks that are new to the playlist and fit.
     * @param rejected the requested tracks that are new to the playlist and do not fit.
     */
    data class AppendPlan(val trackIds: List<Long>, val added: List<Long>, val rejected: List<Long>)

    /**
     * Whether a track lives on SoundCloud and so can be part of a SoundCloud playlist there.
     *
     * Tracks from other services (Deezer, YouTube, Tidal…) carry a positive id made from a hash: sent to
     * SoundCloud as `soundcloud:tracks:<id>` they would be dropped, or worse land on an unrelated track,
     * and they would take places of the 500. They stay in the playlist on this device only, uncounted.
     * Local files have negative ids.
     */
    fun isSoundCloudTrack(id: Long, source: String?): Boolean =
        id > 0 && (source.isNullOrBlank() || source.equals("soundcloud", ignoreCase = true))

    /**
     * [list] with [trackId] back where it was in [before], whatever else changed since: after the closest track that
     * came before it and is still there, else before the closest one that came after it, else at the end.
     */
    fun putBack(list: List<Long>, trackId: Long, before: List<Long>): List<Long> {
        if (trackId in list) return list
        val was = before.indexOf(trackId)
        val places = HashMap<Long, Int>().apply { list.forEachIndexed { i, id -> putIfAbsent(id, i) } }
        val at = if (was < 0) list.size else
            (was - 1 downTo 0).firstNotNullOfOrNull { places[before[it]] }?.plus(1)
                ?: (was + 1..before.lastIndex).firstNotNullOfOrNull { places[before[it]] }
                ?: list.size
        return list.toMutableList().apply { add(at, trackId) }
    }

    /** Appends [newIds] that [remoteIds] does not already hold, up to [limit] tracks in all. */
    fun planAppend(remoteIds: List<Long>, newIds: List<Long>, limit: Int = MAX_TRACKS): AppendPlan {
        val merged = remoteIds.filter { it > 0 }.toMutableList()
        val present = merged.toHashSet()
        val added = mutableListOf<Long>()
        val rejected = mutableListOf<Long>()
        for (id in newIds) {
            if (id <= 0 || !present.add(id)) continue
            if (merged.size < limit) {
                merged += id
                added += id
            } else {
                rejected += id
            }
        }
        return AppendPlan(merged, added, rejected)
    }

    /**
     * Whether a playlist read from SoundCloud carries its whole track list.
     *
     * A list shorter than the count SoundCloud gives for it was cut short somewhere, and writing it
     * back would delete every track it is missing. A missing list (null) is never complete.
     */
    fun isComplete(trackCount: Int?, tracks: List<*>?): Boolean =
        tracks != null && tracks.size >= (trackCount ?: 0)

    /**
     * Local track refs of an owned playlist that SoundCloud no longer holds, and so should go.
     *
     * [protectedIds] are tracks an edit on this device is adding right now: the list the caller read
     * may predate the write that puts them there.
     */
    fun staleLocalRefs(localIds: Collection<Long>, remoteIds: Collection<Long>, protectedIds: Set<Long>): Set<Long> {
        val remote = remoteIds.toHashSet()
        return localIds.filterTo(HashSet()) { it > 0 && it !in remote && it !in protectedIds }
    }

    private val locks = ConcurrentHashMap<Long, Mutex>()
    private val lastEditAt = ConcurrentHashMap<Long, Long>()
    private val pending = ConcurrentHashMap<Long, MutableSet<Long>>()

    /** Runs one read-modify-write of [playlistId], never at the same time as another one. */
    suspend fun <T> withPlaylistLock(playlistId: Long, block: suspend () -> T): T =
        locks.getOrPut(playlistId) { Mutex() }.withLock {
            lastEditAt[playlistId] = System.currentTimeMillis()
            try {
                block()
            } finally {
                lastEditAt[playlistId] = System.currentTimeMillis()
            }
        }

    /** Whether an edit of [playlistId] ran, or is running, at or after [sinceMs]. */
    fun editedSince(playlistId: Long, sinceMs: Long): Boolean =
        (lastEditAt[playlistId] ?: 0L) >= sinceMs || locks[playlistId]?.isLocked == true

    /** Marks [trackIds] as being added to [playlistId] until [finishAdding]. */
    fun startAdding(playlistId: Long, trackIds: Collection<Long>) {
        pending.getOrPut(playlistId) { ConcurrentHashMap.newKeySet() }.addAll(trackIds)
        lastEditAt[playlistId] = System.currentTimeMillis()
    }

    fun finishAdding(playlistId: Long, trackIds: Collection<Long>) {
        pending[playlistId]?.removeAll(trackIds.toSet())
        lastEditAt[playlistId] = System.currentTimeMillis()
    }

    fun pendingAdds(playlistId: Long): Set<Long> = pending[playlistId]?.toSet().orEmpty()
}
