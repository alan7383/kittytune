package androidx.media3.exoplayer.hls.offline

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import kotlin.coroutines.cancellation.CancellationException
import java.util.concurrent.Executor
import kotlin.concurrent.Volatile

/** Puts a stream's playlists and pieces in the cache, under their own addresses. */
class HlsDownloader(private val item: MediaItem, private val cache: CacheDataSource.Factory, executor: Executor) {
    fun interface ProgressListener { fun onProgress(contentLength: Long, bytesDownloaded: Long, percentDownloaded: Float) }
    @Volatile private var cancelled = false
    @Volatile private var current: DataSource? = null
    fun cancel() { cancelled = true }

    fun download(listener: ProgressListener?) {
        var bytes = 0L
        fun fetch(url: String): ByteArray {
            var failures = 0
            while (true) {
                if (cancelled) throw CancellationException("Download cancelled")
                try { return read(url) } catch (e: java.io.IOException) { if (++failures > 3) throw e; platform.posix.usleep((failures * 500_000).toUInt()) }
            }
        }
        fun playlist(url: String): HlsPlaylist = HlsPlaylistParser().parse(Uri.parse(url), java.io.ByteArrayInputStream(fetch(url)))
        val root = playlist(item.localConfiguration?.uri?.toString() ?: error("No address"))
        val media = (if (root is HlsMultivariantPlaylist) playlist((root.variants.maxByOrNull { it.bitrate } ?: throw java.io.IOException("Empty playlist")).url.toString()) else root) as? HlsMediaPlaylist
            ?: throw java.io.IOException("No playable list")
        val pieces = (media.segments.mapNotNull { it.initializationUrl } + media.segments.map { it.url }).distinct()
        if (pieces.isEmpty()) throw java.io.IOException("Empty playlist")
        pieces.forEachIndexed { i, url -> bytes += fetch(url).size; listener?.onProgress(-1, bytes, (i + 1) * 100f / pieces.size) }
    }

    private fun read(url: String): ByteArray {
        val source = cache.createDataSource(); current = source
        try {
            source.open(DataSpec(Uri.parse(url)))
            val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(65536)
            while (true) { if (cancelled) throw CancellationException("Download cancelled"); val n = source.read(buffer, 0, buffer.size); if (n < 0) break; out.write(buffer, 0, n) }
            return out.toByteArray()
        } finally { source.close(); current = null }
    }
}
