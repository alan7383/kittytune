package com.alananasss.kittytune.data

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.alananasss.kittytune.data.local.LocalTrack
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Which downloads cannot be played, so that playback stops insisting on them.
 *
 * A damaged file used to be tried again and again and then stopped the queue, although the same song plays
 * from its service. Once a download fails it is left aside for this session: the song is streamed, and the file
 * is downloaded again behind it. Protected downloads have their own record in [OfflineDrmLicenses].
 */
internal object DownloadHealth {
    private val broken: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    private val repairs: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    fun markBroken(trackId: Long) { broken.add(trackId) }

    fun isBroken(trackId: Long): Boolean = trackId in broken

    fun onDownloaded(trackId: Long) { broken.remove(trackId) }

    /** True the first time only: a download that comes out damaged twice is not fetched in a loop. */
    fun claimRepair(trackId: Long): Boolean = repairs.add(trackId)

    /**
     * The saved audio of [track] when it can be played, else null: the song is then streamed. An `exo_cache://`
     * path comes back as it is, for [OfflineDrmLicenses.resolve] to check.
     */
    fun playablePath(context: Context, track: LocalTrack): String? {
        val path = track.localAudioPath
        if (path.isEmpty()) return null
        if (path.startsWith(HlsDownload.SCHEME)) return path
        if (track.isUserLocalMedia) return path.takeIf { it.startsWith("content://") || File(it.removePrefix("file://")).exists() }
        if (isBroken(track.id)) return null
        // Missing may only mean a removed memory card: nothing is marked, the file can come back.
        return path.takeIf { hasContent(context, it) }
    }

    private fun hasContent(context: Context, path: String): Boolean =
        if (path.startsWith("content://")) runCatching {
            // An unknown length is negative and says nothing.
            context.contentResolver.openAssetFileDescriptor(Uri.parse(path), "r")?.use { it.length != 0L } == true
        }.getOrDefault(false)
        else File(path).let { it.isFile && it.length() > 0L }

    /** Opens the audio at [path] and reads its first samples. */
    fun canPlay(context: Context, path: String): Boolean {
        val extractor = MediaExtractor()
        return try {
            if (path.startsWith("content://")) extractor.setDataSource(context, Uri.parse(path), null)
            else extractor.setDataSource(path)
            val audio = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
            if (audio == null) false else {
                extractor.selectTrack(audio)
                extractor.readSampleData(ByteBuffer.allocate(1024 * 1024), 0) > 0
            }
        } catch (_: Exception) {
            false
        } finally {
            extractor.release()
        }
    }
}
