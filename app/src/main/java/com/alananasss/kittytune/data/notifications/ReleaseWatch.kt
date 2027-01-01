package com.alananasss.kittytune.data.notifications

import com.alananasss.kittytune.domain.StreamItem
import com.alananasss.kittytune.domain.StreamResponse
import com.alananasss.kittytune.ui.profile.ReleaseNotices
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Reader

/** Something a followed artist put out: a track, or a playlist or album. */
data class Release(
    val key: String,
    val atMs: Long,
    val artistId: Long,
    val artist: String,
    val avatarUrl: String?,
    val title: String,
    val id: Long,
    val isPlaylist: Boolean,
)

/** What one artist put out since the last look: one notification, whatever the number of tracks. */
data class ReleaseNews(val releases: List<Release>) {
    val newest: Release = releases.maxBy { it.atMs }

    /** An album that came with its tracks is told by its own name. */
    val lead: Release = releases.singleOrNull { it.isPlaylist } ?: newest
    val alone: Boolean = releases.size == 1 || releases.count { it.isPlaylist } == 1

    /** Where a click goes, in the ids the player's navigation understands. */
    val destination: String = when {
        !alone -> "profile:${lead.artistId}"
        lead.isPlaylist -> lead.id.toString()
        else -> "track_detail:${lead.id}"
    }
}

/** Null for a repost, which is nobody's release, and for a row without what is needed to tell of it. */
internal fun StreamItem.release(): Release? {
    val at = createdAt?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() } ?: return null
    fun of(kind: String, id: Long, title: String?, by: com.alananasss.kittytune.domain.User?): Release? {
        if (by == null || by.id <= 0L || by.username.isNullOrBlank() || id <= 0L || title.isNullOrBlank()) return null
        return Release("$kind:$id", at, by.id, by.username, by.avatarUrl, title, id, kind == "playlist")
    }
    return when (type) {
        "track" -> track?.let { of("track", it.id, it.title, it.user ?: user) }
        "playlist" -> playlist?.let { of("playlist", it.id, it.title, it.user ?: user) }
        else -> null
    }
}

/** The artists in SoundCloud's listening history, read as it comes: the answer holds hundreds of whole tracks. */
internal fun listenedArtists(json: Reader): Set<Long> {
    val artists = HashSet<Long>()
    JsonReader(json).use { r ->
        fun fields(wanted: String, read: () -> Unit) {
            if (r.peek() != JsonToken.BEGIN_OBJECT) return r.skipValue()
            r.beginObject()
            while (r.hasNext()) if (r.nextName() == wanted) read() else r.skipValue()
            r.endObject()
        }
        fields("collection") {
            r.beginArray()
            while (r.hasNext()) fields("track") {
                fields("user_id") { if (r.peek() == JsonToken.NUMBER) artists += r.nextLong() else r.skipValue() }
            }
            r.endArray()
        }
    }
    return artists
}

/**
 * Tells of the releases of followed artists. SoundCloud's own app is sent these by SoundCloud's servers, through a
 * push service only that app can register with, so they are looked for in the listener's feed instead, and sorted
 * by the level chosen for each artist, which SoundCloud keeps:
 *
 *   NEW_RELEASES   all of them
 *   PERSONALIZED   "most relevant based on your listening history": artists who are in that history. SoundCloud
 *                  does not publish its own choice, so this one is the app's.
 *   NONE           nothing
 */
class ReleaseWatch(
    private val page: suspend (next: String?) -> StreamResponse,
    /** Null when SoundCloud could not be asked. */
    private val level: suspend (artistId: Long) -> ReleaseNotices?,
    private val listened: suspend () -> Set<Long>?,
    private val load: () -> String?,
    private val save: (String?) -> Unit,
) {
    private class Seen(val me: Long, val upTo: Long, val keys: List<String>)

    private val turn = Mutex()

    /** Notifications are off: what comes out meanwhile is not told of in one burst when they are back on. */
    suspend fun forget() = turn.withLock { if (load() != null) save(null) }

    suspend fun check(me: Long, now: Long = System.currentTimeMillis()): List<ReleaseNews> = turn.withLock {
        if (me <= 0L) return@withLock emptyList()
        val seen = read()?.takeIf { it.me == me }
        // The feed fills in with a delay, so each look goes back a little before the last one.
        val from = if (seen == null) now - OVERLAP_MS else maxOf(seen.upTo - OVERLAP_MS, now - OLDEST_MS)
        val found = newerThan(from)
        // The first look only learns where the feed is.
        if (seen == null) {
            save(Seen(me, maxOf(now, found.maxOfOrNull { it.atMs } ?: 0L), found.map { it.key }.takeLast(KEYS)).written())
            return@withLock emptyList()
        }
        val known = seen.keys.toHashSet()
        val fresh = found.filter { it.key !in known && it.atMs > from && it.artistId != me }
        val news = mutableListOf<ReleaseNews>()
        val done = mutableListOf<Release>()
        var retryFrom = Long.MAX_VALUE
        var history: Set<Long>? = null
        fresh.groupBy { it.artistId }.forEach { (artist, releases) ->
            val wanted = when (level(artist)) {
                ReleaseNotices.NEW_RELEASES -> true
                ReleaseNotices.NONE -> false
                ReleaseNotices.PERSONALIZED -> (history ?: listened()?.also { history = it })?.contains(artist)
                null -> null
            }
            // Not known this time: left for the next look.
            if (wanted == null) retryFrom = minOf(retryFrom, releases.minOf { it.atMs }) else done += releases
            if (wanted == true) news += ReleaseNews(releases)
        }
        val upTo = minOf(maxOf(seen.upTo, found.maxOfOrNull { it.atMs } ?: 0L), retryFrom)
        if (done.isNotEmpty() || upTo != seen.upTo) {
            save(Seen(me, upTo, (seen.keys + done.map { it.key }).takeLast(KEYS)).written())
        }
        news.sortedBy { it.newest.atMs }.takeLast(AT_ONCE)
    }

    private suspend fun newerThan(from: Long): List<Release> {
        val found = LinkedHashMap<String, Release>()
        var next: String? = null
        repeat(PAGES) {
            val answer = page(next)
            answer.collection.forEach { item -> item.release()?.let { found.putIfAbsent(it.key, it) } }
            val oldest = answer.collection.mapNotNull { it.createdAt }.minOrNull()
                ?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() } ?: return found.values.toList()
            next = answer.next_href
            if (oldest <= from || next.isNullOrBlank()) return found.values.toList()
        }
        return found.values.toList()
    }

    private fun Seen.written() = "$me|$upTo|${keys.joinToString(",")}"

    private fun read(): Seen? {
        val parts = load()?.split('|') ?: return null
        if (parts.size != 3) return null
        return Seen(parts[0].toLongOrNull() ?: return null, parts[1].toLongOrNull() ?: return null, parts[2].split(',').filter { it.isNotEmpty() })
    }

    private companion object {
        const val OVERLAP_MS = 60 * 60_000L

        /** A computer or phone left off for a week does not come back to a week of releases. */
        const val OLDEST_MS = 3 * 24 * 60 * 60_000L
        const val PAGES = 6
        const val KEYS = 300
        const val AT_ONCE = 5
    }
}
