package com.alananasss.kittytune.audio.automix

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.alananasss.kittytune.data.SoundCloudDrmCallback
import com.alananasss.kittytune.data.local.ExoCacheManager
import com.alananasss.kittytune.utils.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max

@UnstableApi
object FullTrackWaveformDecoder {

    private const val TAG = "FullWaveformDecoder"

    private val decodeGate = Semaphore(2, true)

    private const val GATE_WAIT_MS = 30_000L

    const val PEAKS_PER_SECOND = 50

    const val MAX_DURATION_MS = 15 * 60_000L

    class DecodedWaveform(
        val peaks: FloatArray,
        val durationMs: Long,
        val peaksPerSecond: Int,
        
        
        val complete: Boolean = true,
    )

     
    fun decodePeaks(
        context: Context,
        streamUrl: String,
        licenseAuthToken: String? = null,
        durationHintMs: Long = 0L,
        timeoutMs: Long = 90_000L,
        shouldCancel: () -> Boolean = { false },
        onProgress: ((Float) -> Unit)? = null,
    ): DecodedWaveform? {
        if (streamUrl.isBlank() || shouldCancel()) return null

        try {
            val deadline = SystemClock.elapsedRealtime() + GATE_WAIT_MS
            while (!decodeGate.tryAcquire(200, TimeUnit.MILLISECONDS)) {
                if (shouldCancel() || SystemClock.elapsedRealtime() >= deadline) {
                    Log.w(TAG, "Waveform decode gate busy; giving up")
                    return null
                }
            }
        } catch (_: InterruptedException) {
            return null
        }

        try {
            val isLocalSource = streamUrl.startsWith("/") ||
                streamUrl.startsWith("file://", ignoreCase = true) ||
                streamUrl.startsWith("content://", ignoreCase = true)
            if (isLocalSource && licenseAuthToken.isNullOrEmpty()) {
                val fast = decodeLocalMediaExtractor(
                    context = context,
                    sourceUrl = streamUrl,
                    durationHintMs = durationHintMs,
                    shouldCancel = shouldCancel,
                    onProgress = onProgress,
                )
                if (fast != null) return fast
                if (shouldCancel()) return null
            }

            return decodeInternal(
                context = context,
                streamUrl = streamUrl,
                licenseAuthToken = licenseAuthToken,
                durationHintMs = durationHintMs,
                timeoutMs = timeoutMs,
                shouldCancel = shouldCancel,
                onProgress = onProgress,
            )
        } finally {
            decodeGate.release()
        }
    }

    private const val PCM_24BIT_PACKED = 21
    private const val PCM_32BIT = 22

    private fun readFormatInt(format: MediaFormat, key: String, fallback: Int): Int =
        if (format.containsKey(key)) {
            runCatching { format.getInteger(key) }.getOrDefault(fallback)
        } else fallback

    private fun decodeLocalMediaExtractor(
        context: Context,
        sourceUrl: String,
        durationHintMs: Long,
        shouldCancel: () -> Boolean,
        onProgress: ((Float) -> Unit)?,
    ): DecodedWaveform? {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        val t0 = SystemClock.elapsedRealtime()
        try {
            when {
                sourceUrl.startsWith("content://", ignoreCase = true) -> {
                    extractor.setDataSource(context, Uri.parse(sourceUrl), null)
                }
                sourceUrl.startsWith("file://", ignoreCase = true) -> {
                    val fPath = Uri.parse(sourceUrl).path ?: sourceUrl.removePrefix("file://")
                    if (!File(fPath).exists()) return null
                    extractor.setDataSource(fPath)
                }
                else -> {
                    if (!File(sourceUrl).exists()) return null
                    extractor.setDataSource(sourceUrl)
                }
            }

            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            var mime = ""
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val m = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (m.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = fmt
                    mime = m
                    break
                }
            }
            if (audioTrackIndex < 0 || trackFormat == null) return null

            extractor.selectTrack(audioTrackIndex)
            var sampleRate = readFormatInt(trackFormat, MediaFormat.KEY_SAMPLE_RATE, 44100).coerceAtLeast(8000)
            var channels = readFormatInt(trackFormat, MediaFormat.KEY_CHANNEL_COUNT, 2).coerceIn(1, 8)
            var pcmEnc = readFormatInt(trackFormat, MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            val metaDurationUs = if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
                runCatching { trackFormat.getLong(MediaFormat.KEY_DURATION) }.getOrDefault(0L)
            } else 0L
            val estDurMs = when {
                metaDurationUs > 0L -> (metaDurationUs / 1000L).coerceAtMost(MAX_DURATION_MS)
                durationHintMs > 0L -> durationHintMs.coerceAtMost(MAX_DURATION_MS)
                else -> 240_000L
            }
            val maxFrames = (MAX_DURATION_MS * sampleRate) / 1000L

            var peaks = FloatArray(((estDurMs / 1000f) * PEAKS_PER_SECOND).toInt().coerceAtLeast(64) + 64)
            var framesPerBucket = max(1, sampleRate / PEAKS_PER_SECOND)
            var totalFrames = 0L
            var usedBuckets = 0

            fun foldPeak(value: Float, frameOffset: Int) {
                val bucket = ((totalFrames + frameOffset) / framesPerBucket).toInt()
                if (bucket >= peaks.size) {
                    val newCap = max(bucket + 256, peaks.size * 2)
                    val grown = FloatArray(newCap)
                    peaks.copyInto(grown)
                    peaks = grown
                }
                if (value > peaks[bucket]) peaks[bucket] = value
                if (bucket + 1 > usedBuckets) usedBuckets = bucket + 1
            }

            fun ingestBuffer(buf: ByteBuffer, offset: Int, size: Int) {
                if (size <= 0) return
                val dup = buf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                dup.limit((offset + size).coerceAtMost(dup.capacity()))
                dup.position(offset.coerceIn(0, dup.limit()))
                val rem = dup.remaining()
                if (rem <= 0) return
                val ch = channels
                val frames = when (pcmEnc) {
                    AudioFormat.ENCODING_PCM_FLOAT -> {
                        val fb = dup.asFloatBuffer()
                        val fr = fb.remaining() / ch
                        for (f in 0 until fr) {
                            var acc = 0f
                            for (c in 0 until ch) acc += fb.get(f * ch + c)
                            foldPeak(abs(acc / ch), f)
                        }
                        fr
                    }
                    PCM_24BIT_PACKED -> {
                        val fbBytes = ch * 3
                        val fr = rem / fbBytes
                        val startPos = dup.position()
                        val inv = 1f / 8388608f
                        for (f in 0 until fr) {
                            val fOff = startPos + f * fbBytes
                            var acc = 0f
                            for (c in 0 until ch) {
                                val cOff = fOff + c * 3
                                val vInt = (dup.get(cOff).toInt() and 0xFF) or
                                    ((dup.get(cOff + 1).toInt() and 0xFF) shl 8) or
                                    (dup.get(cOff + 2).toInt() shl 16)
                                acc += vInt * inv
                            }
                            foldPeak(abs(acc / ch), f)
                        }
                        fr
                    }
                    PCM_32BIT -> {
                        val ib = dup.asIntBuffer()
                        val fr = ib.remaining() / ch
                        val inv = 1f / 2147483648f
                        for (f in 0 until fr) {
                            var acc = 0f
                            for (c in 0 until ch) acc += ib.get(f * ch + c) * inv
                            foldPeak(abs(acc / ch), f)
                        }
                        fr
                    }
                    else -> {
                        val sb = dup.asShortBuffer()
                        val fr = sb.remaining() / ch
                        val inv = 1f / 32768f
                        for (f in 0 until fr) {
                            var acc = 0f
                            for (c in 0 until ch) acc += sb.get(f * ch + c) * inv
                            foldPeak(abs(acc / ch), f)
                        }
                        fr
                    }
                }
                totalFrames += frames
            }

            var reachedNaturalEnd = false
            if (mime == MimeTypes.AUDIO_RAW) {
                val rawBuf = ByteBuffer.allocate(65_536)
                var lastProgMs = 0L
                while (!shouldCancel() && totalFrames < maxFrames) {
                    rawBuf.clear()
                    val n = extractor.readSampleData(rawBuf, 0)
                    if (n < 0) {
                        reachedNaturalEnd = true
                        break
                    }
                    ingestBuffer(rawBuf, 0, n)
                    extractor.advance()
                    val curMs = totalFrames * 1000L / sampleRate
                    if (curMs - lastProgMs >= 500L) {
                        lastProgMs = curMs
                        if (estDurMs > 0L) onProgress?.invoke((curMs.toFloat() / estDurMs.toFloat()).coerceIn(0f, 1f))
                    }
                }
                if (totalFrames >= maxFrames) reachedNaturalEnd = true
            } else {
                val codec = MediaCodec.createDecoderByType(mime)
                decoder = codec
                codec.configure(trackFormat, null, null, 0)
                codec.start()

                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                var lastProgMs = 0L
                var idlePolls = 0
                val deadline = t0 + 30_000L

                while (!outputDone && !shouldCancel() && totalFrames < maxFrames && SystemClock.elapsedRealtime() < deadline) {
                    var progressed = false
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(5_000L)
                        if (inIdx >= 0) {
                            progressed = true
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val size = extractor.readSampleData(inBuf, 0)
                                if (size < 0) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    val pts = extractor.sampleTime.coerceAtLeast(0L)
                                    codec.queueInputBuffer(inIdx, 0, size, pts, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 5_000L)
                    when {
                        outIdx >= 0 -> {
                            progressed = true
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0) {
                                ingestBuffer(outBuf, info.offset, info.size)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                            val curMs = totalFrames * 1000L / sampleRate
                            if (curMs - lastProgMs >= 500L) {
                                lastProgMs = curMs
                                if (estDurMs > 0L) onProgress?.invoke((curMs.toFloat() / estDurMs.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            progressed = true
                            val outFmt = codec.outputFormat
                            val newSr = readFormatInt(outFmt, MediaFormat.KEY_SAMPLE_RATE, sampleRate).coerceAtLeast(8000)
                            val newCh = readFormatInt(outFmt, MediaFormat.KEY_CHANNEL_COUNT, channels).coerceIn(1, 8)
                            val newEnc = readFormatInt(outFmt, MediaFormat.KEY_PCM_ENCODING, pcmEnc)
                            if (totalFrames == 0L) {
                                sampleRate = newSr
                                channels = newCh
                                pcmEnc = newEnc
                                framesPerBucket = max(1, sampleRate / PEAKS_PER_SECOND)
                            }
                        }
                    }
                    if (progressed) {
                        idlePolls = 0
                    } else if (++idlePolls >= 200) {
                        Log.w(TAG, "Local MediaExtractor stalled after $idlePolls idle polls (inputDone=$inputDone, frames=$totalFrames)")
                        break
                    }
                }
                reachedNaturalEnd = outputDone || totalFrames >= maxFrames
            }

            if (shouldCancel() || totalFrames <= 0L || usedBuckets < 10) return null

            val durationMs = totalFrames * 1000L / sampleRate
            var maxPeak = 0f
            for (i in 0 until usedBuckets) {
                if (peaks[i] > maxPeak) maxPeak = peaks[i]
            }
            val safeMax = if (maxPeak > 0.02f) maxPeak else 1f
            val out = FloatArray(usedBuckets) { i ->
                val norm = (peaks[i] / safeMax).coerceIn(0f, 1f)
                val shaped = Math.pow(norm.toDouble(), 0.75).toFloat()
                if (shaped < 0.02f) 0.02f else shaped
            }
            onProgress?.invoke(1f)
            val elapsedMs = SystemClock.elapsedRealtime() - t0
            Log.d(TAG, "Local MediaExtractor decoded $usedBuckets buckets (${durationMs}ms) in ${elapsedMs}ms (enc=$pcmEnc)")
            return DecodedWaveform(
                peaks = out,
                durationMs = durationMs,
                peaksPerSecond = PEAKS_PER_SECOND,
                complete = reachedNaturalEnd,
            )
        } catch (e: Exception) {
            Log.w(TAG, "Local MediaExtractor waveform decode failed ($sourceUrl): ${e.message}")
            return null
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun decodeInternal(
        context: Context,
        streamUrl: String,
        licenseAuthToken: String?,
        durationHintMs: Long,
        timeoutMs: Long,
        shouldCancel: () -> Boolean,
        onProgress: ((Float) -> Unit)?,
    ): DecodedWaveform? {
        val targetMs = if (durationHintMs > 0L) durationHintMs.coerceAtMost(MAX_DURATION_MS) else MAX_DURATION_MS
        val targetDurationUs = targetMs * 1_000L

        val latch = CountDownLatch(1)
        val sink = PeakCollectingAudioSink(
            targetDurationUs = targetDurationUs,
            shouldCancel = shouldCancel,
            onProgress = onProgress,
            onComplete = { latch.countDown() },
        )

        val thread = HandlerThread("FullWaveformDecoder").apply { start() }
        val handler = Handler(thread.looper)

        var player: ExoPlayer? = null
        var playerListener: Player.Listener? = null
        var decodeFailed = false

        var offlineKeySetId: ByteArray? = null
        if (!licenseAuthToken.isNullOrEmpty() && !licenseAuthToken.contains(".") && licenseAuthToken.length < 120) {
            try {
                offlineKeySetId = android.util.Base64.decode(licenseAuthToken, android.util.Base64.NO_WRAP)
            } catch (_: Exception) {}
        }

        handler.post {
            try {
                val httpFactory = DefaultHttpDataSource.Factory()
                    .setUserAgent(Config.USER_AGENT)
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(15_000)
                    .setReadTimeoutMs(15_000)

                val defaultDataSourceFactory = androidx.media3.datasource.DefaultDataSource.Factory(context, httpFactory)
                val deezerAwareFactory = com.alananasss.kittytune.audio.providers.deezer.DeezerAudioAwareDataSourceFactory(defaultDataSourceFactory)
                val cacheFactory = ExoCacheManager.getAnalysisCacheFactory(context, deezerAwareFactory)

                val drmProvider = DrmSessionManagerProvider {
                    if (!licenseAuthToken.isNullOrEmpty()) {
                        if (offlineKeySetId != null && offlineKeySetId.isNotEmpty()) {
                            val manager = DefaultDrmSessionManager.Builder()
                                .setUuidAndExoMediaDrmProvider(C.WIDEVINE_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                                .build(androidx.media3.exoplayer.drm.LocalMediaDrmCallback(ByteArray(0)))
                            manager.setMode(DefaultDrmSessionManager.MODE_PLAYBACK, offlineKeySetId)
                            manager
                        } else {
                            DefaultDrmSessionManager.Builder()
                                .setUuidAndExoMediaDrmProvider(C.WIDEVINE_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                                .setMultiSession(true)
                                .build(SoundCloudDrmCallback(licenseAuthToken))
                        }
                    } else {
                        DrmSessionManager.DRM_UNSUPPORTED
                    }
                }

                val mediaSourceFactory = DefaultMediaSourceFactory(context)
                    .setDataSourceFactory(cacheFactory)
                    .setDrmSessionManagerProvider(drmProvider)

                val renderersFactory = object : DefaultRenderersFactory(context) {
                    override fun buildAudioSink(
                        context: Context,
                        enableFloatOutput: Boolean,
                        enableAudioTrackPlaybackParams: Boolean,
                    ): AudioSink = sink
                }

                val p = ExoPlayer.Builder(context)
                    .setLooper(thread.looper)
                    .setMediaSourceFactory(mediaSourceFactory)
                    .setRenderersFactory(renderersFactory)
                    .build()
                player = p
                p.volume = 0f

                val listener = object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        Log.w(TAG, "Waveform decode error: ${error.message}")
                        decodeFailed = true
                        latch.countDown()
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            latch.countDown()
                        }
                    }
                }
                playerListener = listener
                p.addListener(listener)

                val isDeezerCustom = streamUrl.startsWith("metrofuse-deezer://", ignoreCase = true)
                val isDrm = !isDeezerCustom && (!licenseAuthToken.isNullOrEmpty() || streamUrl.contains("cenc") || streamUrl.contains("encrypted"))
                val normalizedUri = if (streamUrl.startsWith("/")) {
                    android.net.Uri.fromFile(java.io.File(streamUrl)).toString()
                } else streamUrl
                val mediaItem = MediaItem.Builder()
                    .setUri(normalizedUri)
                    .apply {
                        if (!isDeezerCustom && (streamUrl.contains(".m3u8") || streamUrl.contains("hls") || isDrm)) {
                            setMimeType(MimeTypes.APPLICATION_M3U8)
                        }
                        if (isDrm) {
                            val drmBuilder = MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                            if (offlineKeySetId != null && offlineKeySetId.isNotEmpty()) {
                                drmBuilder.setKeySetId(offlineKeySetId)
                            }
                            setDrmConfiguration(drmBuilder.build())
                        }
                    }
                    .build()
                p.setMediaItem(mediaItem)
                p.prepare()
                p.play()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to start waveform decode", e)
                decodeFailed = true
                latch.countDown()
            }
        }

        val startTime = SystemClock.elapsedRealtime()
        while (latch.count > 0) {
            if (shouldCancel() || decodeFailed || SystemClock.elapsedRealtime() - startTime > timeoutMs) {
                break
            }
            try {
                latch.await(100, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                break
            }
        }

        val captured = sink.getWaveform()

        val releaseLatch = CountDownLatch(1)
        handler.post {
            try {
                playerListener?.let { player?.removeListener(it) }
                player?.stop()
                player?.clearMediaItems()
                player?.release()
            } catch (_: Exception) {
            } finally {
                releaseLatch.countDown()
                handler.postDelayed({
                    try {
                        thread.quitSafely()
                    } catch (_: Exception) {
                    }
                }, 300)
            }
        }
        try {
            releaseLatch.await(1, TimeUnit.SECONDS)
        } catch (_: Exception) {
        }

        val peaks = captured?.peaks
        if (peaks == null || peaks.isEmpty() || captured.durationMs <= 0L) {
            Log.w(TAG, "Waveform decode produced nothing (failed=$decodeFailed)")
            return null
        }
        if (decodeFailed) {
            val coveredFraction = captured.durationMs.toFloat() / targetMs.toFloat()
            if (coveredFraction < 0.5f && captured.durationMs < 30_000L) {
                Log.w(TAG, "Waveform decode failed after ${captured.durationMs} ms; discarding partial peaks")
                return null
            }
            Log.w(TAG, "Waveform decode failed after ${captured.durationMs} ms of ${targetMs} ms; keeping partial wave")
            return DecodedWaveform(
                peaks = peaks,
                durationMs = captured.durationMs,
                peaksPerSecond = captured.peaksPerSecond,
                complete = false,
            )
        }

        Log.d(TAG, "Decoded waveform: ${peaks.size} buckets over ${captured.durationMs} ms (complete=${captured.complete})")
        return DecodedWaveform(
            peaks = peaks,
            durationMs = captured.durationMs,
            peaksPerSecond = captured.peaksPerSecond,
            complete = captured.complete,
        )
    }
}

 
@UnstableApi
private class PeakCollectingAudioSink(
    private val targetDurationUs: Long,
    private val shouldCancel: () -> Boolean,
    private val onProgress: ((Float) -> Unit)?,
    private val onComplete: () -> Unit,
) : AudioSink {

    class Captured(val peaks: FloatArray, val durationMs: Long, val peaksPerSecond: Int, val complete: Boolean)

    private var listener: AudioSink.Listener? = null
    private var sampleRate: Int = 44100
    private var channelCount: Int = 2
    private var pcmEncoding: Int = C.ENCODING_PCM_16BIT

    private var peaks: FloatArray = FloatArray(0)
    private var usedBuckets: Int = 0
    private var framesPerBucket: Int = 0
    private var totalFrames: Long = 0L
    private var capturedDurationUs: Long = 0L
    private var lastPositionUs: Long = 0L
    @Volatile private var streamOffsetUs: Long = 0L
    private var isEndedFlag: Boolean = false
    private var endedNaturally: Boolean = false
    private var cutAtTarget: Boolean = false
    private var lastProgressAtUs: Long = -10_000_000L

    @Synchronized
    fun getWaveform(): Captured? {
        val count = usedBuckets.coerceAtMost(peaks.size)
        if (count <= 0 || totalFrames <= 0L || sampleRate <= 0) return null
        val durationMs = totalFrames * 1_000L / max(1, sampleRate)
        var maxPeak = 0f
        for (i in 0 until count) {
            if (peaks[i] > maxPeak) maxPeak = peaks[i]
        }
        val safeMax = if (maxPeak > 0.02f) maxPeak else 1f
        val out = FloatArray(count) { i ->
            val norm = (peaks[i] / safeMax).coerceIn(0f, 1f)
            val shaped = Math.pow(norm.toDouble(), 0.75).toFloat()
            if (shaped < 0.02f) 0.02f else shaped
        }
        return Captured(
            peaks = out,
            durationMs = durationMs,
            peaksPerSecond = FullTrackWaveformDecoder.PEAKS_PER_SECOND,
            complete = endedNaturally || cutAtTarget,
        )
    }

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        streamOffsetUs = outputStreamOffsetUs
    }

    override fun supportsFormat(format: Format): Boolean =
        MimeTypes.AUDIO_RAW == format.sampleMimeType && (
            format.pcmEncoding == C.ENCODING_PCM_16BIT ||
                format.pcmEncoding == C.ENCODING_PCM_24BIT ||
                format.pcmEncoding == C.ENCODING_PCM_32BIT ||
                format.pcmEncoding == C.ENCODING_PCM_FLOAT
        )

    override fun getFormatSupport(format: Format): Int =
        if (supportsFormat(format)) {
            AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        } else {
            AudioSink.SINK_FORMAT_UNSUPPORTED
        }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long = lastPositionUs

    override fun configure(
        inputFormat: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?,
    ) {
        sampleRate = if (inputFormat.sampleRate > 0) inputFormat.sampleRate else 44100
        channelCount = if (inputFormat.channelCount > 0) inputFormat.channelCount else 2
        pcmEncoding = if (inputFormat.pcmEncoding != C.ENCODING_INVALID) inputFormat.pcmEncoding else C.ENCODING_PCM_16BIT
        framesPerBucket = max(1, sampleRate / FullTrackWaveformDecoder.PEAKS_PER_SECOND)
        val expectedBuckets = ((targetDurationUs / 1_000_000f) * FullTrackWaveformDecoder.PEAKS_PER_SECOND).toInt() + 16
        if (peaks.size < expectedBuckets) {
            val grown = FloatArray(expectedBuckets)
            peaks.copyInto(grown)
            peaks = grown
        }
    }

    override fun play() {}

    override fun pause() {}

    @Synchronized
    override fun flush() {
        if (!endedNaturally && !cutAtTarget) {
            peaks.fill(0f)
            usedBuckets = 0
            totalFrames = 0L
            capturedDurationUs = 0L
            lastPositionUs = 0L
            isEndedFlag = false
            lastProgressAtUs = -10_000_000L
        }
    }

    override fun reset() {}

    override fun release() {}

    override fun handleDiscontinuity() {}

    private fun foldPeak(value: Float, frameOffset: Int, perBucket: Int) {
        val globalFrame = totalFrames + frameOffset
        val bucket = (globalFrame / perBucket).toInt()
        if (bucket >= peaks.size) {
            val grown = FloatArray(max(bucket + 256, peaks.size * 2))
            peaks.copyInto(grown)
            peaks = grown
        }
        if (value > peaks[bucket]) {
            peaks[bucket] = value
        }
        if (bucket + 1 > usedBuckets) {
            usedBuckets = bucket + 1
        }
    }

    @Synchronized
    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        if (shouldCancel() || capturedDurationUs >= targetDurationUs) {
            buffer.position(buffer.limit())
            if (capturedDurationUs >= targetDurationUs) cutAtTarget = true
            isEndedFlag = true
            onComplete()
            return true
        }

        val remainingBytes = buffer.remaining()
        if (remainingBytes <= 0) return true

        val channels = max(1, channelCount)
        val rate = max(1, sampleRate)
        buffer.order(ByteOrder.LITTLE_ENDIAN)

        val perBucket = framesPerBucket
        var frames = 0
        val dup = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        when (pcmEncoding) {
            C.ENCODING_PCM_FLOAT -> {
                val fb = dup.asFloatBuffer()
                frames = fb.remaining() / channels
                for (f in 0 until frames) {
                    var acc = 0f
                    for (c in 0 until channels) acc += fb.get(f * channels + c)
                    foldPeak(abs(acc / channels), f, perBucket)
                }
            }
            C.ENCODING_PCM_24BIT -> {
                val frameBytes = channels * 3
                frames = remainingBytes / frameBytes
                val startPos = dup.position()
                val inv = 1f / 8388608f
                for (f in 0 until frames) {
                    val fOff = startPos + f * frameBytes
                    var acc = 0f
                    for (c in 0 until channels) {
                        val cOff = fOff + c * 3
                        val vInt = (dup.get(cOff).toInt() and 0xFF) or
                            ((dup.get(cOff + 1).toInt() and 0xFF) shl 8) or
                            (dup.get(cOff + 2).toInt() shl 16)
                        acc += vInt * inv
                    }
                    foldPeak(abs(acc / channels), f, perBucket)
                }
            }
            C.ENCODING_PCM_32BIT -> {
                val ib = dup.asIntBuffer()
                frames = ib.remaining() / channels
                val inv = 1f / 2147483648f
                for (f in 0 until frames) {
                    var acc = 0f
                    for (c in 0 until channels) acc += ib.get(f * channels + c) * inv
                    foldPeak(abs(acc / channels), f, perBucket)
                }
            }
            C.ENCODING_PCM_16BIT -> {
                val sb = dup.asShortBuffer()
                frames = sb.remaining() / channels
                val inv = 1f / 32768f
                for (f in 0 until frames) {
                    var acc = 0f
                    for (c in 0 until channels) acc += sb.get(f * channels + c) * inv
                    foldPeak(abs(acc / channels), f, perBucket)
                }
            }
            else -> frames = 0
        }

        totalFrames += frames
        val addedUs = frames * 1_000_000L / rate
        capturedDurationUs += addedUs
        lastPositionUs = (presentationTimeUs - streamOffsetUs).coerceAtLeast(0L) + addedUs

        buffer.position(buffer.limit())

        if (capturedDurationUs - lastProgressAtUs >= 1_000_000L || capturedDurationUs >= targetDurationUs) {
            lastProgressAtUs = capturedDurationUs
            val progress = if (targetDurationUs > 0L) {
                (capturedDurationUs.toFloat() / targetDurationUs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            onProgress?.invoke(progress)
        }

        if (capturedDurationUs >= targetDurationUs) {
            cutAtTarget = true
            isEndedFlag = true
            onComplete()
        }

        return true
    }

    override fun playToEndOfStream() {
        endedNaturally = true
        isEndedFlag = true
        onComplete()
    }

    override fun isEnded(): Boolean = isEndedFlag

    override fun hasPendingData(): Boolean = false

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {}

    override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {}

    override fun getSkipSilenceEnabled(): Boolean = false

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {}

    override fun getAudioAttributes(): AudioAttributes? = null

    override fun setAudioSessionId(audioSessionId: Int) {}

    override fun setAuxEffectInfo(auxEffectInfo: androidx.media3.common.AuxEffectInfo) {}

    override fun enableTunnelingV21() {}

    override fun disableTunneling() {}

    override fun setVolume(volume: Float) {}

    override fun getAudioTrackBufferSizeUs(): Long = 0L
}
