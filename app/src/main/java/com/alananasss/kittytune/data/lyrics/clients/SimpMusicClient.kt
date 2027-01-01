package com.alananasss.kittytune.data.lyrics.clients

import com.alananasss.kittytune.data.LyricsMatcher
import com.alananasss.kittytune.data.lyrics.models.LyricsData
import com.alananasss.kittytune.data.lyrics.models.SimpMusicApiResponse
import com.alananasss.kittytune.data.zapret.withDpiBypass
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

object SimpMusicClient {
    private const val BASE_URL = "https://api-lyrics.simpmusic.org/v1/"
    // The official APK names its lyrics client exactly this. The read gate answers 403 to any other UA.
    private const val CLIENT_USER_AGENT = "SimpMusicLyrics/1.0"
    private const val CACHE_TTL_MS = 10 * 60 * 1000L
    private const val CACHE_LIMIT = 256
    private const val RATE_LIMIT_COOLDOWN_MS = 60 * 1000L

    private data class Cached(val value: List<LyricsData>, val expiresAt: Long)

    private val cache = ConcurrentHashMap<String, Cached>()
    private val requestLock = Mutex()
    @Volatile
    private var rateLimitedUntil = 0L

    private val client by lazy {
        HttpClient(OkHttp) {
            withDpiBypass()
            install(ContentNegotiation) {
                json(
                    Json {
                        isLenient = true
                        ignoreUnknownKeys = true
                        explicitNulls = false
                    },
                )
            }

            install(HttpTimeout) {
                requestTimeoutMillis = 15000
                connectTimeoutMillis = 10000
                socketTimeoutMillis = 15000
            }

            defaultRequest {
                url(BASE_URL)
                header(HttpHeaders.Accept, "application/json")
                header(HttpHeaders.UserAgent, CLIENT_USER_AGENT)
                header(HttpHeaders.ContentType, "application/json")
            }

            expectSuccess = false
        }
    }

    suspend fun search(query: String): List<LyricsData> {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return emptyList()
        return fetch("search", query = cleanQuery).orEmpty()
    }

    suspend fun getLyricsByVideoId(videoId: String): List<LyricsData> {
        val cleanId = videoId.trim()
        if (cleanId.isBlank()) return emptyList()
        return fetch(cleanId).orEmpty()
    }

    /**
     * Reads go through one cache and one lock: the API applies a tiny per-IP quota (429), so a lyric
     * lookup must not turn into a burst of search requests and per-candidate fetches.
     */
    private suspend fun fetch(path: String, query: String? = null): List<LyricsData>? {
        val key = if (query != null) "search:${query.lowercase()}" else "video:$path"
        val now = System.currentTimeMillis()
        cache[key]?.takeIf { it.expiresAt > now }?.let { return it.value }
        if (now < rateLimitedUntil) return null

        return requestLock.withLock {
            val current = System.currentTimeMillis()
            cache[key]?.takeIf { it.expiresAt > current }?.let { return@withLock it.value }
            if (current < rateLimitedUntil) return@withLock null

            try {
                val response = client.get(BASE_URL + path) {
                    if (query != null) parameter("q", query)
                }
                when (response.status) {
                    HttpStatusCode.OK -> {
                        val apiResponse = response.body<SimpMusicApiResponse>()
                        if (!apiResponse.success) return@withLock null
                        if (cache.size >= CACHE_LIMIT) cache.clear()
                        cache[key] = Cached(apiResponse.data, current + CACHE_TTL_MS)
                        apiResponse.data
                    }
                    HttpStatusCode.TooManyRequests -> {
                        val retryAfter = response.headers["Retry-After"]
                            ?.toLongOrNull()
                            ?.takeIf { it > 0 }
                            ?.times(1000L)
                            ?: RATE_LIMIT_COOLDOWN_MS
                        rateLimitedUntil = current + retryAfter
                        null
                    }
                    else -> null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }

    internal fun lyricsText(track: LyricsData?): String? =
        track?.richSyncLyrics?.takeIf { it.isNotBlank() }
            ?: track?.syncedLyrics?.takeIf { it.isNotBlank() }
            ?: track?.plainLyrics?.takeIf { it.isNotBlank() }

    private fun selectBestTrack(tracks: List<LyricsData>, duration: Int): LyricsData? {
        if (tracks.isEmpty()) return null
        return if (duration > 0 && tracks.size > 1) {
            tracks.minByOrNull { track ->
                abs((track.duration ?: 0) - duration)
            }
        } else {
            tracks.firstOrNull()
        }
    }

    suspend fun getLyrics(
        videoId: String? = null,
        title: String? = null,
        artist: String? = null,
        duration: Int = 0,
    ): Result<String> =
        try {
            // The official client resolves a song by its YouTube video ID and calls /v1/{id} once.
            val cleanVideoId = videoId?.trim().orEmpty()
            val isValidYoutubeId = cleanVideoId.length == 11 && cleanVideoId.matches(Regex("^[a-zA-Z0-9_-]{11}$"))
            if (isValidYoutubeId) {
                val text = lyricsText(selectBestTrack(getLyricsByVideoId(cleanVideoId), duration))
                if (!text.isNullOrBlank()) {
                    return Result.success(text)
                }
            }

            val cleanTitle = title?.trim().orEmpty()
            val cleanArtist = artist?.trim().orEmpty()
            if (cleanTitle.isBlank() && cleanArtist.isBlank()) {
                return Result.failure(IllegalStateException("Lyrics unavailable from SimpMusic"))
            }

            val target = LyricsMatcher.Target(
                title = cleanTitle,
                artist = cleanArtist,
                durationMs = duration * 1000L,
                alternativeTitles = listOfNotNull(cleanTitle, LyricsMatcher.cleanNoiseAndBrackets(cleanTitle)).filter { it.isNotBlank() }.distinct(),
                alternativeArtists = listOfNotNull(cleanArtist, LyricsMatcher.cleanArtist(cleanArtist)).filter { it.isNotBlank() }.distinct(),
            )

            val query = LyricsMatcher.generateCandidatePairs(cleanTitle, cleanArtist)
                .map { (candidateTitle, candidateArtist) ->
                    listOf(candidateTitle, candidateArtist).filter { it.isNotBlank() }.joinToString(" ").trim()
                }
                .firstOrNull { it.isNotBlank() }
                ?: listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ").trim()
            val searchResults = search(query)
            val bestCandidate = searchResults.mapNotNull { item ->
                val candidateVideoId = item.videoId?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val itemTitle = item.title.orEmpty()
                val itemArtist = item.artist.orEmpty()
                val itemDuration = (item.duration ?: 0).toDouble()
                val score = LyricsMatcher.score(itemTitle, itemArtist, itemDuration, target)
                val titleSim = LyricsMatcher.titleSimilarity(itemTitle, target)
                val durDiff = if (duration > 0 && item.duration != null && item.duration > 0) {
                    abs(item.duration - duration)
                } else {
                    0
                }
                var totalScore = score * 0.6f + titleSim * 0.4f
                if (duration > 0 && durDiff > 20) {
                    totalScore -= 0.3f
                } else if (duration > 0 && durDiff <= 5) {
                    totalScore += 0.1f
                }
                candidateVideoId to totalScore
            }.maxByOrNull { it.second }

            if (bestCandidate != null && bestCandidate.second >= 0.35f) {
                val text = lyricsText(selectBestTrack(getLyricsByVideoId(bestCandidate.first), duration))
                if (!text.isNullOrBlank()) {
                    return Result.success(text)
                }
            }

            Result.failure(IllegalStateException("Lyrics unavailable from SimpMusic"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun getAllLyrics(
        videoId: String,
        duration: Int = 0,
        callback: (String) -> Unit,
    ) {
        val tracks = getLyricsByVideoId(videoId)
        var count = 0
        var plain = 0

        val sortedTracks =
            if (duration > 0) {
                tracks.sortedBy { abs((it.duration ?: 0) - duration) }
            } else {
                tracks
            }

        sortedTracks.forEach { track ->
            if (count <= 4) {
                if (track.syncedLyrics != null && abs((track.duration ?: 0) - duration) <= 5) {
                    count++
                    callback(track.syncedLyrics)
                }
                if (track.plainLyrics != null && abs((track.duration ?: 0) - duration) <= 5 && plain == 0) {
                    count++
                    plain++
                    callback(track.plainLyrics)
                }
            }
        }
    }
}
