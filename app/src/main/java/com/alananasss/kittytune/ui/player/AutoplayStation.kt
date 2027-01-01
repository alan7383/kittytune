package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.data.local.RadioEligibility
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What autoplay adds to a queue of SoundCloud songs. SoundCloud's stations are built around one song, so a queue is
 * continued by the stations of several of its songs put together: seeded by the last one alone, one odd song at the
 * end decided everything that followed. The songs autoplay added are no seeds, as in SoundCloud's own app: each batch
 * built on the one before it drifted further from what the listener had picked.
 */
internal object AutoplayStation {
    /** How many songs are kept ready after the one playing, and up to how many a refill goes. */
    const val AHEAD = 10
    const val AHEAD_REFILL = 20

    private const val SEEDS = 5
    private const val SIZE = 50
    private const val STATION_TIMEOUT_MS = 8_000L

    /** How slowly a song's place in a station counts against it: enough that being in two of them beats leading one. */
    private const val RANK_SOFTENING = 20.0

    /** The station of the last song leads a little: what follows it should still sound like what it follows. */
    private const val LAST_SONG_WEIGHT = 1.25

    /** The last SoundCloud song of [songs], then others spread evenly over everything before it. */
    fun seeds(songs: List<Track>): List<Track> {
        val usable = songs.asReversed()
            .filter { RadioEligibility.radioKind(it) == RadioEligibility.Kind.SOUND_CLOUD }
            .distinctBy { it.id }
        if (usable.size <= SEEDS) return usable
        val others = usable.drop(1)
        return listOf(usable.first()) + List(SEEDS - 1) { others[it * (others.size - 1) / (SEEDS - 2)] }
    }

    /** The picked song that [playing], a song autoplay added, follows on from; null when [playing] was picked. */
    fun followedFrom(queue: List<Track>, playing: Long, added: Set<Long>): Track? {
        if (playing !in added) return null
        val at = queue.indexOfFirst { it.id == playing }
        return queue.take(at.coerceAtLeast(0)).lastOrNull { it.id !in added }
    }

    /** Where a song added to the end of the queue goes: after what the listener picked, before what autoplay did. */
    fun endOfPicked(queue: List<Track>, current: Int, added: Set<Long>): Int {
        var end = queue.size
        while (end > current + 1 && end > 0 && queue[end - 1].id in added) end--
        return end
    }

    /** One list out of several stations: songs that more of them agree on first, the rest taken from each in turn. */
    fun blend(stations: List<List<Track>>, exclude: Set<Long>): List<Track> {
        val songs = LinkedHashMap<Long, Track>()
        val scores = HashMap<Long, Double>()
        stations.forEachIndexed { place, station ->
            val weight = if (place == 0) LAST_SONG_WEIGHT else 1.0
            station.filter { it.id !in exclude }.distinctBy { it.id }.forEachIndexed { rank, track ->
                songs.putIfAbsent(track.id, track)
                scores[track.id] = (scores[track.id] ?: 0.0) + weight / (RANK_SOFTENING + rank)
            }
        }
        return songs.values.sortedByDescending { scores.getValue(it.id) }.take(SIZE)
    }

    /**
     * Songs to go on with after [queue], of which autoplay had already [added] some. Once the picked songs have
     * nothing new left to suggest, everything in the queue is asked about.
     */
    suspend fun fetch(queue: List<Track>, added: Set<Long>, station: suspend (Track) -> List<Track>, related: suspend (Track) -> List<Track>): List<Track> {
        val known = queue.mapTo(HashSet()) { it.id }
        val picked = seeds(queue.filter { it.id !in added })
        val everything = seeds(queue)
        return listOf(picked, everything).distinct().firstNotNullOfOrNull { seeds ->
            blend(stationsOf(seeds, station, related), known).ifEmpty { null }
        }.orEmpty()
    }

    /** Asks for the station of every seed at once. One that fails or takes too long is left out. */
    private suspend fun stationsOf(seeds: List<Track>, station: suspend (Track) -> List<Track>, related: suspend (Track) -> List<Track>) = coroutineScope {
        seeds.map { seed ->
            async {
                withTimeoutOrNull(STATION_TIMEOUT_MS) { orEmpty { station(seed) }.ifEmpty { orEmpty { related(seed) } } }.orEmpty()
            }
        }.awaitAll()
    }

    private suspend fun orEmpty(load: suspend () -> List<Track>): List<Track> = try {
        load()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    /** The video a YouTube link plays, null for anything else: a mix asked for with another link comes back empty. */
    fun youtubeVideoId(url: String?): String? =
        url?.let { Regex("""(?:[?&]v=|youtu\.be/)([\w-]{11})(?![\w-])""").find(it)?.groupValues?.get(1) }
}
