package com.alananasss.kittytune.data.artist

import android.util.Log
import com.alananasss.kittytune.data.StreamResolver
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/** A music video on YouTube. */
data class Clip(
    val url: String,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val durationSec: Long,
    val viewCount: Long,
    val publishedAtMs: Long = 0L,
)

/**
 * An artist's music videos from YouTube, for watching on their page without leaving the app (tester's list,
 * ported from desktop).
 *
 * A search for the artist's videos returns everyone who sings with them, covers them or reacts to them, so only
 * videos the artist uploaded, or whose title starts with their name, are kept. Lyric videos, audio uploads and
 * teasers are left out: they are not clips.
 *
 * A duo's page is named for both ("Kai Angel & 9mice", "A / B", "A + B"), and a search for that name finds only
 * what they made together. Each member is looked for too, and the clips of all are taken in turn, so neither
 * member's own videos are missing.
 */
object ArtistClips {

    const val HOME_CLIP_ARTISTS = 4
    const val HOME_CLIPS_EACH = 3
    const val HOME_CLIPS_MAX = 12

    private val _homeClips = MutableStateFlow<List<Clip>>(emptyList())
    val homeClips = _homeClips.asStateFlow()

    private const val MAX_CLIPS = 10
    private const val MAX_CLIPS_DUO = 14
    private const val ENOUGH_CLIPS = 6
    private const val MIN_CLIP_SEC = 90L
    private const val MAX_CLIP_SEC = 15 * 60L
    private const val CACHE_SIZE = 32

    /** Names in credits are separated by any of these: "A & B", "A, B", "A x B", "A ft. B", "A and B". */
    private val NAME_SEPARATOR =
        Regex("""\s*(?:&|,|\s+x\s+|\s+и\s+|\s+and\s+|\s*\+\s*|\s+feat\.?\s+|\s+ft\.?\s+|\s+with\s+)\s*""", RegexOption.IGNORE_CASE)

    internal fun splitNames(credit: String): List<String> =
        credit.split(NAME_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }

    suspend fun loadHomeClips(likes: List<Track>): List<Clip> {
        val artists = likes.mapNotNull { it.displayArtist.takeIf { name -> name.isNotBlank() } }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(HOME_CLIP_ARTISTS).map { it.key }
        if (artists.isEmpty()) return emptyList()
        val clips = withContext(Dispatchers.IO) {
            coroutineScope { artists.map { async { clipsFor(it).take(HOME_CLIPS_EACH) } }.awaitAll().flatten() }
        }.distinctBy { it.url }
            .let(::orderHomeClipsByDate)
            .take(HOME_CLIPS_MAX)
        if (clips.isNotEmpty()) {
            _homeClips.value = clips
        }
        return clips
    }

    /** Newest clip on the left, oldest on the far right; undated entries stay at the end. */
    internal fun orderHomeClipsByDate(clips: List<Clip>): List<Clip> =
        clips.sortedWith(compareByDescending<Clip> { it.publishedAtMs })

    private val cache = object : LinkedHashMap<String, List<Clip>>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Clip>>) = size > CACHE_SIZE
    }

    suspend fun clipsFor(artistName: String): List<Clip> {
        val key = normalize(artistName)
        if (key.isEmpty()) return emptyList()
        synchronized(cache) { cache[key] }?.let { return it }
        val clips = withContext(Dispatchers.IO) {
            runCatching {
                StreamResolver.ensureExtractorReady()
                val names = namesOf(artistName)
                var found = searchAll(names, "official music video")
                var clips = pickClips(names, found)
                // Artists who sing in Russian rarely title anything "official music video"; their clips are "клип".
                if (clips.size < ENOUGH_CLIPS) {
                    found = found + searchAll(names, "клип")
                    clips = pickClips(names, found)
                }
                clips
            }.onFailure { Log.w("ArtistClips", "Clip search failed for $artistName: ${it.message}") }.getOrNull()
        } ?: return emptyList()
        synchronized(cache) { cache[key] = clips }
        return clips
    }

    /** The name as written, then each member of a duo: "A & B", "A / B", "A + B", "A, B", "A x B". */
    internal fun namesOf(artistName: String): List<String> {
        val whole = artistName.trim()
        val members = splitNames(whole.replace('/', '&')).filter { it.isNotBlank() }
        return (listOf(whole) + members).distinctBy { normalize(it) }.filter { normalize(it).isNotEmpty() }
    }

    /** One search per name, side by side; what comes back is the searches' results in turn, one from each. */
    private suspend fun searchAll(names: List<String>, suffix: String): List<Clip> = coroutineScope {
        val perName = names.map { name -> async { runCatching { search("$name $suffix") }.getOrDefault(emptyList()) } }.awaitAll()
        interleave(perName)
    }

    private fun <T> interleave(lists: List<List<T>>): List<T> {
        val longest = lists.maxOfOrNull { it.size } ?: return emptyList()
        return (0 until longest).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
    }

    private fun search(query: String): List<Clip> {
        val youtube = ServiceList.YouTube
        val handler = youtube.searchQHFactory.fromQuery(query, listOf("videos"), "")
        return SearchInfo.getInfo(youtube, handler).relatedItems.filterIsInstance<StreamInfoItem>().map { item ->
            Clip(
                url = item.url,
                title = item.name,
                uploader = item.uploaderName.orEmpty(),
                thumbnailUrl = item.thumbnails.maxByOrNull { it.height }?.url,
                durationSec = item.duration,
                viewCount = item.viewCount,
                publishedAtMs = resolvePublishedAtMs(item),
            )
        }
    }

    private fun resolvePublishedAtMs(item: StreamInfoItem): Long {
        runCatching { item.uploadDate?.offsetDateTime()?.toInstant()?.toEpochMilli() }.getOrNull()
            ?.takeIf { it > 0L }
            ?.let { return it }
        return parseTextualUploadDateMs(item.textualUploadDate) ?: 0L
    }

    internal fun parseTextualUploadDateMs(raw: String?, nowMs: Long = System.currentTimeMillis()): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        runCatching { return java.time.Instant.parse(text).toEpochMilli() }
        runCatching { return java.time.OffsetDateTime.parse(text).toInstant().toEpochMilli() }
        runCatching { return java.time.LocalDate.parse(text).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() }
        val match = RELATIVE_AGE.find(text) ?: return null
        val amount = match.groupValues[1].toLongOrNull() ?: return null
        val unitMs = when (match.groupValues[2].lowercase()) {
            "second", "seconds" -> 1_000L
            "minute", "minutes" -> 60_000L
            "hour", "hours" -> 3_600_000L
            "day", "days" -> 86_400_000L
            "week", "weeks" -> 7 * 86_400_000L
            "month", "months" -> 30 * 86_400_000L
            "year", "years" -> 365 * 86_400_000L
            else -> return null
        }
        return (nowMs - amount * unitMs).coerceAtLeast(1L)
    }

    private val RELATIVE_AGE = Regex("""(\d+)\s+(second|seconds|minute|minutes|hour|hours|day|days|week|weeks|month|months|year|years)\b""", RegexOption.IGNORE_CASE)

    internal data class ClipStream(val videoUrl: String, val height: Int, val audioUrl: String? = null)

    internal fun playbackOrder(streams: List<ClipStream>, maxHeight: Int): List<ClipStream> =
        streams.filter { it.height in 1..maxHeight }
            .distinctBy { it.videoUrl to it.audioUrl }
            .sortedWith(compareByDescending<ClipStream> { it.height }.thenBy { it.audioUrl != null })

    /** Resolves fresh URLs each time the dialog is opened, or when the user retries. */
    internal suspend fun streams(clip: Clip): List<ClipStream> = withContext(Dispatchers.IO) {
        try {
            StreamResolver.ensureExtractorReady()
            val extractor = ServiceList.YouTube.getStreamExtractor(clip.url)
            extractor.fetchPage()
            val audio = extractor.audioStreams
                .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl }
                .sortedWith(compareByDescending<org.schabi.newpipe.extractor.stream.AudioStream> {
                    it.format?.mimeType == "audio/mp4"
                }.thenByDescending { it.averageBitrate })
                .firstNotNullOfOrNull { it.content.takeIf { url -> url.startsWith("https://") } }
            val video = extractor.videoStreams + if (audio == null) emptyList() else extractor.videoOnlyStreams
            val candidates = video.mapNotNull { stream ->
                val height = stream.resolution.substringBefore('p').toIntOrNull() ?: return@mapNotNull null
                if (stream.deliveryMethod != DeliveryMethod.PROGRESSIVE_HTTP ||
                    !stream.isUrl || !stream.content.startsWith("https://")
                ) return@mapNotNull null
                ClipStream(stream.content, height, if (stream.isVideoOnly) audio else null)
            }
            playbackOrder(candidates, 2160)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ArtistClips", "Could not resolve a clip", e)
            emptyList()
        }
    }

    /**
     * The clips among [found], for [names] (the whole name, then each member): one that an artist uploaded, or whose
     * title starts with one of them. Ones the title says are a video go first, since a clip is what is wanted
     * and a lyric card or a stretched audio upload is not.
     */
    internal fun pickClips(names: List<String>, found: List<Clip>): List<Clip> {
        val wanted = names.map { normalize(it) }.filter { it.isNotEmpty() }.toSet()
        val seenSongs = mutableSetOf<String>()
        val seenUrls = mutableSetOf<String>()
        val picked = found.filter { clip ->
            val title = clip.title.lowercase()
            // "Artist - Topic" is YouTube's own channel of audio uploads over a still cover, never a clip.
            val isTheirs = !TOPIC_CHANNEL.containsMatchIn(clip.uploader) &&
                (isTheirChannel(wanted, clip.uploader) || namesIn(clip.title.substringBefore(" - ", missingDelimiterValue = "")).any { it in wanted })
            isTheirs &&
                clip.durationSec in MIN_CLIP_SEC..MAX_CLIP_SEC &&
                NOT_CLIPS.none { it in title } &&
                seenUrls.add(clip.url) &&
                seenSongs.add(songOf(clip.title))
        }
        val limit = if (wanted.size > 2) MAX_CLIPS_DUO else MAX_CLIPS
        return picked.sortedByDescending { isMarkedAsVideo(it.title) }.take(limit)
    }

    /**
     * The clips among [clips] of a song in [trackTitles], for an account whose name may be a homonym's: the clips
     * are found by name, and "ginius", an account of Russian rap uploads, showed the British singer's videos. Only
     * a video of one of the account's own songs says it is theirs.
     */
    internal fun ofOwnSongs(clips: List<Clip>, trackTitles: Collection<String>): List<Clip> {
        val songs = trackTitles.map(::songOf).filter { it.length >= MIN_SONG_KEY }.toSet()
        if (songs.isEmpty()) return emptyList()
        return clips.filter { clip ->
            val song = songOf(clip.title)
            song.length >= MIN_SONG_KEY && songs.any { own ->
                own == song || (own.length >= MIN_CONTAINED_SONG && song.contains(own)) ||
                    (song.length >= MIN_CONTAINED_SONG && own.contains(song))
            }
        }
    }

    private const val MIN_SONG_KEY = 2
    private const val MIN_CONTAINED_SONG = 5

    private fun isMarkedAsVideo(title: String): Boolean = VIDEO_MARKS.any { it in title.lowercase() }

    /** The artists named in the part of a title before the dash: "A ft. B", "A & B", "A, B". */
    private fun namesIn(artistsPart: String): List<String> =
        splitNames(artistsPart.replace('/', '&')).map { normalize(it) }.filter { it.isNotEmpty() } + normalize(artistsPart)

    private fun isTheirChannel(wanted: Set<String>, uploader: String): Boolean {
        val channel = normalize(uploader)
        return wanted.any { channel == it || channel == it + "vevo" || channel == it + "official" }
    }

    /** The song a video is of, so two versions of one video count once. */
    private fun songOf(title: String): String =
        normalize(title.substringAfter(" - ").replace(BRACKETS, "").split(FEATURING).first())

    private fun normalize(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

    private val NOT_CLIPS = listOf(
        "lyric", "official audio", "(audio)", "[audio]", "audio only", "visualizer", "visualiser", "teaser", "trailer",
        "#shorts", "текст", "караоке", "karaoke", "slowed", "sped up", "speed up", "nightcore", "reverb", "8d audio",
        "instrumental", "type beat", "reaction", "реакция", "cover", "кавер",
    )

    /** Words a title carries when it is a video, not just a song on a still picture. */
    private val VIDEO_MARKS = listOf("official video", "music video", "(video)", "[video]", "клип", "(mv)", "[mv]", "official clip")
    private val FEATURING = Regex("""(?i)\s(ft\.?|feat\.?|featuring)\s""")
    private val BRACKETS = Regex("""\(.*?\)|\[.*?]""")
    private val TOPIC_CHANNEL = Regex("""(?i)\s-\stopic$""")
}
