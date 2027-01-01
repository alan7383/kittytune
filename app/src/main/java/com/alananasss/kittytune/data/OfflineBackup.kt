package com.alananasss.kittytune.data

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UriUtil
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import com.alananasss.kittytune.data.local.ExoCacheManager
import com.alananasss.kittytune.domain.Track
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A song and the address it was streamed from, which is also the name its audio has in the playback cache. */
internal data class HeardStream(
    val track: Track,
    val url: String,
    val mimeType: String? = null,
    val source: String? = null,
    val soundCloudPreset: String? = null,
)

/**
 * Songs streamed lately whose audio is still whole in the playback cache, to be played when the network is down.
 *
 * The cache only knows addresses, and a song gets a new one each time it is played, so the address of every
 * stream is written down here. Protected streams are left out: their licence is not kept, so they need the network.
 */
object OfflineBackup {
    private const val TAG = "OfflineBackup"
    private const val LIMIT = 200
    private val gson = Gson()
    private val listType = object : TypeToken<List<HeardStream>>() {}.type
    private var streams: List<HeardStream>? = null

    // Beside the audio, in the directory Android empties: one is of no use without the other.
    private fun file(context: Context) = File(context.cacheDir, "heard_streams.json")

    @Synchronized
    private fun all(context: Context): List<HeardStream> = streams ?: run {
        runCatching { gson.fromJson<List<HeardStream>>(file(context).readText(), listType) }.getOrNull().orEmpty()
    }.also { streams = it }

    @Synchronized
    internal fun remember(context: Context, track: Track, stream: ResolvedStream) {
        if (!canKeep(stream)) return
        val slim = track.copy(media = null, description = null)
        val next = withNewest(all(context), HeardStream(slim, stream.url, stream.mimeType, stream.source, stream.soundCloudPreset), LIMIT)
        streams = next
        runCatching {
            val target = file(context)
            val partial = File(target.path + ".part")
            partial.writeText(gson.toJson(next, listType))
            if (!partial.renameTo(target)) partial.delete()
        }.onFailure { Log.w(TAG, "Could not write the list of streams", it) }
    }

    internal fun canKeep(stream: ResolvedStream): Boolean =
        stream.url.startsWith("http") && !stream.isDrmProtected && stream.source != "local" &&
            stream.mimeType != MimeTypes.APPLICATION_MPD && !stream.url.contains("mpd")

    /** Older addresses of the same song stay: its new stream may be left before the end, the old one is whole. */
    internal fun withNewest(known: List<HeardStream>, new: HeardStream, limit: Int): List<HeardStream> =
        (listOf(new) + known.filterNot { it.url == new.url }).take(limit)

    /** The kept stream of [track], when all of its audio is there. */
    internal suspend fun stream(context: Context, track: Track): ResolvedStream? = withContext(Dispatchers.IO) {
        val key = track.playbackKey()
        val cache = ExoCacheManager.getPlaybackCache(context)
        all(context).firstOrNull { it.track.playbackKey() == key && isWhole(cache, it) }
            ?.let { ResolvedStream(it.url, mimeType = it.mimeType, source = it.source, soundCloudPreset = it.soundCloudPreset) }
    }

    /** The songs that play without a network though they were never downloaded, last heard first. */
    suspend fun tracks(context: Context): List<Track> = withContext(Dispatchers.IO) {
        val cache = ExoCacheManager.getPlaybackCache(context)
        val whole = all(context).filter { isWhole(cache, it) }.map { it.track }.distinctBy { it.playbackKey() }
        BlockManager.filterBlocked(whole).filterNot { track ->
            DownloadManager.getLocalTrack(track.id)?.takeIf { it.matchesPlayback(track) }
                ?.let { DownloadHealth.playablePath(context, it) } != null
        }
    }

    private fun isWhole(cache: SimpleCache, stream: HeardStream): Boolean = runCatching {
        val isHls = stream.mimeType == MimeTypes.APPLICATION_M3U8 || stream.url.contains("m3u8")
        if (!holds(cache, HlsPart(stream.url))) return@runCatching false
        if (!isHls) return@runCatching true
        val source = CacheDataSource(cache, null)
        val playlist = try {
            source.open(DataSpec(Uri.parse(stream.url)))
            String(DataSourceUtil.readToEnd(source), Charsets.UTF_8)
        } finally {
            source.close()
        }
        HlsParts.of(playlist) { UriUtil.resolve(stream.url, it) }?.all { holds(cache, it) } == true
    }.getOrDefault(false)

    private fun holds(cache: SimpleCache, part: HlsPart): Boolean {
        val length = if (part.length > 0L) part.length else ContentMetadata.getContentLength(cache.getContentMetadata(part.url))
        return length > 0L && cache.isCached(part.url, part.offset, length)
    }
}
