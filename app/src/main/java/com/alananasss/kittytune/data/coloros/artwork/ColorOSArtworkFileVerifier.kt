package com.alananasss.kittytune.data.coloros.artwork

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Verifies cached MP4 files against ColorOS Bridge's exact `ArtworkFileVerifier` rules
 * before declaring `READY` over Binder.
 */
object ColorOSArtworkFileVerifier {

    private const val MAX_TRACKS = 16
    private const val MAX_SAMPLES = 10_000
    private const val MAX_SAMPLE_BUFFER_BYTES = 4 * 1024 * 1024
    private const val VERIFY_DEADLINE_MS = 3_000L

    fun inspect(
        descriptor: ParcelFileDescriptor,
        assetId: String,
        version: String,
        maxBytes: Long,
        validForMs: Long = ColorOSArtworkContract.LEASE_MS,
    ): ColorOSArtworkContract.ArtworkAsset {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw IllegalStateException("verification_on_main_thread")
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            throw IOException("unsupported_fd_platform")
        }

        val fd = descriptor.fileDescriptor
        val stat = Os.fstat(fd)
        val flags = Os.fcntlInt(fd, OsConstants.F_GETFL, 0)
        val byteLimit = minOf(maxBytes, ColorOSArtworkContract.MAX_FILE_BYTES)
        if (!OsConstants.S_ISREG(stat.st_mode) ||
            (flags and OsConstants.O_ACCMODE) != OsConstants.O_RDONLY ||
            stat.st_size <= 0L ||
            stat.st_size > byteLimit
        ) {
            throw IOException("invalid_fd")
        }
        Os.lseek(fd, 0L, OsConstants.SEEK_SET)

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(fd, 0L, stat.st_size)
            val containerMime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            if (containerMime != ColorOSArtworkContract.MIME) {
                throw IOException("unsupported_container")
            }
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            if (rotation != null && rotation != "0") {
                throw IOException("unsupported_rotation")
            }
        } finally {
            retriever.release()
        }

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(fd, 0L, stat.st_size)
            if (extractor.trackCount > MAX_TRACKS) {
                throw IOException("track_budget")
            }
            var videoFormat: MediaFormat? = null
            for (index in 0 until extractor.trackCount) {
                val track = extractor.getTrackFormat(index)
                val mime = track.getString(MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("video/")) {
                    if (videoFormat != null) throw IOException("multiple_video_tracks")
                    videoFormat = track
                    extractor.selectTrack(index)
                }
            }
            if (videoFormat == null || !videoFormat.containsKey(MediaFormat.KEY_DURATION)) {
                throw IOException("missing_video")
            }
            if (videoFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                val fps = try {
                    videoFormat.getInteger(MediaFormat.KEY_FRAME_RATE).toDouble()
                } catch (_: ClassCastException) {
                    videoFormat.getFloat(MediaFormat.KEY_FRAME_RATE).toDouble()
                }
                if (!fps.isFinite() || fps <= 0.0 || fps > 60.0) {
                    throw IOException("unsupported_frame_rate")
                }
            }

            val codec = videoFormat.getString(MediaFormat.KEY_MIME) ?: throw IOException("missing_codec")
            val width = videoFormat.getInteger(MediaFormat.KEY_WIDTH)
            val height = videoFormat.getInteger(MediaFormat.KEY_HEIGHT)
            val durationMs = videoFormat.getLong(MediaFormat.KEY_DURATION) / 1_000L

            val asset = ColorOSArtworkContract.ArtworkAsset(
                assetId = assetId,
                version = version,
                codec = codec,
                width = width,
                height = height,
                durationMs = durationMs,
                fileBytes = stat.st_size,
                validForMs = validForMs.coerceIn(1L, ColorOSArtworkContract.LEASE_MS),
            )
            verifySamples(extractor, stat.st_size, asset.durationMs)
            return asset
        } finally {
            extractor.release()
            Os.lseek(fd, 0L, OsConstants.SEEK_SET)
        }
    }

    private fun verifySamples(extractor: MediaExtractor, fileBytes: Long, durationMs: Long) {
        val buffer = ByteBuffer.allocate(MAX_SAMPLE_BUFFER_BYTES)
        val deadline = SystemClock.elapsedRealtime() + VERIFY_DEADLINE_MS
        var total = 0L
        var samples = 0

        while (extractor.sampleTime >= 0L) {
            if (++samples > MAX_SAMPLES ||
                SystemClock.elapsedRealtime() >= deadline ||
                Thread.currentThread().isInterrupted
            ) {
                throw IOException("sample_budget")
            }
            if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED) != 0 ||
                extractor.sampleTime > (durationMs + 1_000L) * 1_000L
            ) {
                throw IOException("invalid_sample")
            }
            val expected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) extractor.sampleSize else -1L
            if (expected > buffer.capacity()) {
                throw IOException("sample_too_large")
            }
            buffer.clear()
            val read = extractor.readSampleData(buffer, 0)
            if (read <= 0 || (expected >= 0L && read.toLong() != expected)) {
                throw IOException("incomplete_sample")
            }
            total += read
            if (total > fileBytes) {
                throw IOException("invalid_sample_bytes")
            }
            if (!extractor.advance()) break
        }
        if (samples == 0) {
            throw IOException("missing_samples")
        }
    }
}
