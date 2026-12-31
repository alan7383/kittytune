package com.alananasss.kittytune.data.sync

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.data.PlaylistTrackEdits
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Covers for a queue shown from another device.
 *
 * A peer sends each track as it holds it, and a track it downloaded carries its cover as a file path
 * there ("/data/user/0/…", "/home/…"), which this device cannot open. The queue of the phone showed
 * blank covers on the desktop until a track played, when the phone fetched that one track again.
 * SoundCloud tracks without a usable cover get theirs from the API here, a batch at a time, once.
 */
object RemoteQueueArtwork {
    private const val BATCH = 50
    private const val AHEAD = 300
    private const val BEHIND = 50

    private val known = ConcurrentHashMap<Long, String>()
    private val tried: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    private val fetching = Mutex()
    private var version by mutableIntStateOf(0)

    /**
     * Creates this object, and the state in it, ahead of the first remote queue. Created by [fill] while a screen
     * was already being composed, that state was too new for the composition to read, which ended it with an error.
     */
    fun prepare() = Unit

    private var cachedSource: List<Track>? = null
    private var cachedVersion = -1
    private var cachedResult: List<Track> = emptyList()

    fun isUsable(url: String?): Boolean =
        url != null && (url.startsWith("https://") || url.startsWith("http://"))

    fun needsCover(track: Track): Boolean =
        PlaylistTrackEdits.isSoundCloudTrack(track.id, track.source) && !isUsable(track.artworkUrl)

    fun withCover(track: Track?): Track? {
        if (track == null) return null
        @Suppress("UNUSED_VARIABLE") val observed = version
        if (!needsCover(track)) return track
        return known[track.id]?.let { track.copy(artworkUrl = it) } ?: track
    }

    /** [queue] with every cover found so far; the same list back while nothing changed. */
    fun withCovers(queue: List<Track>): List<Track> {
        val current = version
        synchronized(this) {
            if (cachedSource === queue && cachedVersion == current) return cachedResult
            val result = if (known.isEmpty() || queue.none(::needsCover)) queue else queue.map { track ->
                if (needsCover(track)) known[track.id]?.let { track.copy(artworkUrl = it) } ?: track else track
            }
            cachedSource = queue
            cachedVersion = current
            cachedResult = result
            return result
        }
    }

    /**
     * Fetches the covers [queue] is missing near [currentIndex], nearest first. [fetch] takes ids
     * joined with commas, as SoundCloud's /tracks?ids= does. A batch that fails is tried again on
     * the next queue the peer sends.
     */
    suspend fun fill(queue: List<Track>, currentIndex: Int, fetch: suspend (String) -> List<Track>) {
        if (queue.isEmpty()) return
        // The tracks around the one playing; the rest as playback gets there (a queue can hold 5000).
        val from = currentIndex.coerceIn(0, queue.lastIndex)
        val ordered = queue.subList(from, minOf(queue.size, from + AHEAD)) + queue.subList(maxOf(0, from - BEHIND), from)
        if (ordered.none { needsCover(it) && !known.containsKey(it.id) && it.id !in tried }) return
        fetching.withLock {
            val missing = ordered.asSequence()
                .filter { needsCover(it) && !known.containsKey(it.id) && it.id !in tried }
                .map { it.id }.distinct().toList()
            for (chunk in missing.chunked(BATCH)) {
                tried.addAll(chunk)
                val fetched = try {
                    fetch(chunk.joinToString(","))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    tried.removeAll(chunk.toSet()); throw e
                } catch (_: Exception) {
                    tried.removeAll(chunk.toSet()); return
                }
                var found = false
                fetched.forEach { track ->
                    val cover = track.artworkUrl?.takeIf(::isUsable) ?: track.user?.avatarUrl?.takeIf(::isUsable)
                    if (cover != null) { known[track.id] = cover; found = true }
                }
                if (found) version++
            }
        }
    }
}
