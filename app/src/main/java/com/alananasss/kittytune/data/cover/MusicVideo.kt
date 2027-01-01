package com.alananasss.kittytune.data.cover

import com.alananasss.kittytune.data.PlaybackTrackKey
import com.alananasss.kittytune.data.StreamResolver
import com.alananasss.kittytune.data.YoutubeFallbackMatcher
import com.alananasss.kittytune.data.artist.ArtistClips
import com.alananasss.kittytune.data.artist.Clip
import com.alananasss.kittytune.data.playbackKey
import com.alananasss.kittytune.domain.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import kotlin.math.abs

/** A track's music video, ready to be shown without its sound. */
internal data class MusicVideo(val url: String, val lengthMs: Long)

/** Finds the music video shown behind the player. The sound always stays the track's own. */
internal object MusicVideoFinder {
    private class Entry(val clip: Clip?)

    /** What was found for a track, "no video" included, so replaying a song does not search again. */
    private val found = object : LinkedHashMap<PlaybackTrackKey, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<PlaybackTrackKey, Entry>) = size > 64
    }

    /** [fresh] asks for new stream links, for when the ones handed out stopped working. */
    suspend fun find(track: Track, maxHeight: Int, fresh: Boolean = false): MusicVideo? = try {
        clipOf(track)?.let { clip ->
            pickStream(ArtistClips.streams(clip, fresh), maxHeight)
                ?.let { MusicVideo(it.videoUrl, clip.durationSec * 1000) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend fun clipOf(track: Track): Clip? {
        val title = track.title?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val artist = track.displayArtist.trim().takeIf(String::isNotEmpty) ?: return null
        val seconds = ((track.actualDurationMs ?: 0L) / 1000L).takeIf { it > 0 }
        val key = track.playbackKey()
        synchronized(found) { found[key] }?.let { return it.clip }
        val clip = runInterruptible(Dispatchers.IO) { search(title, artist, seconds) }
        synchronized(found) { found[key] = Entry(clip) }
        return clip
    }

    private fun search(title: String, artist: String, seconds: Long?): Clip? {
        StreamResolver.ensureExtractorReady()
        val youtube = ServiceList.YouTube
        val query = youtube.searchQHFactory.fromQuery("$artist $title official music video", listOf("videos"), "")
        val items = SearchInfo.getInfo(youtube, query).relatedItems.filterIsInstance<StreamInfoItem>()
        return pickVideo(title, artist, seconds, items)?.let {
            Clip(it.url, it.name, it.uploaderName.orEmpty(), null, it.duration, it.viewCount)
        }
    }

    /**
     * The song's video among [items]: the artist's own upload first, then one the length of the song, then YouTube's
     * own order. A longer cut is welcome, since an excerpt of it can loop, but lyrics, audio uploads and other recordings are not videos of it.
     */
    internal fun pickVideo(title: String, artist: String, seconds: Long?, items: List<StreamInfoItem>): StreamInfoItem? {
        // The length only ranks: a video often has an intro or a story the song does not.
        val recording = YoutubeFallbackMatcher.Recording(title, artist, durationSec = 0)
        val names = (listOf(artist) + artist.split(NAME_SEPARATOR)).map(::channelKey).filter { it.isNotEmpty() }.toSet()
        fun isTheirs(item: StreamInfoItem) = channelKey(item.uploaderName.orEmpty().replace(CHANNEL_SUFFIX, "")) in names
        return items.filter { item ->
            val uploader = item.uploaderName.orEmpty()
            item.duration in 30..900 &&
                (seconds == null || abs(item.duration - seconds) <= MAX_LENGTH_GAP_SEC) &&
                !TOPIC_CHANNEL.containsMatchIn(uploader) &&
                NOT_A_VIDEO.findAll(item.name).all { title.contains(it.value, ignoreCase = true) } &&
                (isTheirs(item) || VIDEO_MARK.containsMatchIn(item.name)) &&
                YoutubeFallbackMatcher.match(
                    recording,
                    listOf(YoutubeFallbackMatcher.Candidate(item.url, item.name.replace(PICTURE_LABEL, " "), listOf(uploader), 0)),
                ) != null
        }.minWithOrNull(compareBy({ !isTheirs(it) }, { seconds != null && !followsSong(it.duration * 1000, seconds * 1000) }))
    }

    private fun channelKey(name: String) = name.lowercase().filter { it.isLetterOrDigit() }

    /** H.264 first, since every device decodes it cheaply, then the tallest within [maxHeight]. */
    internal fun pickStream(streams: List<ArtistClips.ClipStream>, maxHeight: Int): ArtistClips.ClipStream? =
        streams.filter { it.height in 144..maxHeight }
            .maxWithOrNull(
                compareBy<ArtistClips.ClipStream> { it.isH264 }
                    .thenBy { !it.mimeType.contains("av01", ignoreCase = true) }
                    .thenBy { it.height }
                    // A picture-only stream spares the sound nobody will hear.
                    .thenBy { it.audioUrl != null }
            )

    private const val MAX_LENGTH_GAP_SEC = 240L
    private val NAME_SEPARATOR = Regex("""\s*[,&+]\s*|\s+(?:x|and|feat\.?|ft\.?)\s+""", RegexOption.IGNORE_CASE)
    private val TOPIC_CHANNEL = Regex("""\s-\stopic$""", RegexOption.IGNORE_CASE)
    private val CHANNEL_SUFFIX = Regex("""\s*(?:vevo|official)$""", RegexOption.IGNORE_CASE)
    private val VIDEO_MARK = Regex("""\b(?:video|clip|mv|m/v)\b|клип""", RegexOption.IGNORE_CASE)
    private val NOT_A_VIDEO = Regex(
        """lyrics?|\baudio\b|visuali[sz]er|karaoke|teaser|trailer|reaction|#shorts|behind the scenes|making of|текст|караоке|реакция""",
        RegexOption.IGNORE_CASE,
    )

    /** What a title says of the picture and not of the recording: "(4K Remaster)" is the same song, better scanned. */
    private val PICTURE_LABEL = Regex(
        """[\[(]\s*(?:(?:official|music|video|clip|mv|m/v|4k|hd|hq|uhd|remaster(?:ed)?|upscaled?|explicit|uncensored)\s*)*(?:video|clip|mv|m/v|4k|hd|hq|uhd|explicit|uncensored)(?:\s*(?:official|video|remaster(?:ed)?|version|upscaled?))*\s*[\])]""",
        RegexOption.IGNORE_CASE,
    )
}
