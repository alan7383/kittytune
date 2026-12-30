package com.alananasss.kittytune.data

import android.content.Context
import android.util.Log
import android.util.LruCache
import com.alananasss.kittytune.audio.automix.FullTrackWaveformDecoder
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.network.fetchTrackByIdMobile
import com.alananasss.kittytune.domain.Track
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.math.floor

object WaveformRepository {
    private const val TAG = "WaveformRepository"

    private val memoryCache = LruCache<Long, FloatArray>(150)

    private val decodedCache = LruCache<Long, FullTrackWaveformDecoder.DecodedWaveform>(12)

    private val inFlightRequests = ConcurrentHashMap<Long, Boolean>()

    private val decodeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val detachedDecodes = ConcurrentHashMap<Long, Deferred<FullTrackWaveformDecoder.DecodedWaveform?>>()
    private val progressListeners = ConcurrentHashMap<Long, CopyOnWriteArrayList<(Float) -> Unit>>()

    private const val DECODED_CACHE_VERSION = 4

    private val baseHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    private val httpClient: OkHttpClient
        get() = com.alananasss.kittytune.data.network.ProxyManager.configureOkHttpClient(baseHttpClient.newBuilder())
            .build()

    fun getCachedWaveform(trackId: Long): FloatArray? {
        return memoryCache.get(trackId)
    }

    suspend fun getDecodedWaveform(
        context: Context,
        track: Track,
        onProgress: ((Float) -> Unit)? = null,
    ): FullTrackWaveformDecoder.DecodedWaveform? {
        val trackId = track.id
        if (trackId == 0L) return null

        decodedCache.get(trackId)?.let { return it }

        val diskFile = getDecodedCacheFile(context, trackId)
        if (diskFile.exists() && diskFile.length() > 0) {
            try {
                val decoded = withContext(Dispatchers.IO) { readDecodedFromDisk(diskFile) }
                if (decoded != null && decoded.peaks.isNotEmpty()) {
                    decodedCache.put(trackId, decoded)
                    return decoded
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed reading decoded waveform cache for track $trackId", e)
            }
        }

        val cloud = runCatching { soundCloudSamples(context, track, null) }.getOrNull()
        if (cloud != null && cloud.isNotEmpty()) {
            val durationMs = track.actualDurationMs.takeIf { it > 0L } ?: track.durationMs ?: 0L
            if (durationMs > 0L) {
                val decoded = FullTrackWaveformDecoder.DecodedWaveform(
                    peaks = cloud,
                    durationMs = durationMs,
                    peaksPerSecond = ((cloud.size * 1000f) / durationMs).toInt().coerceAtLeast(1),
                    complete = true,
                )
                decodedCache.put(trackId, decoded)
                return decoded
            }
        }

        return decodeAndCache(context, track, onProgress)
    }

    suspend fun getWaveform(context: Context, track: Track, api: SoundCloudApi? = null): FloatArray? {
        val trackId = track.id
        if (trackId == 0L) return null

        soundCloudSamples(context, track, api)?.let { return it }

        val decoded = runCatching {
            getDecodedWaveform(
                context,
                track,
                onProgress = null,
            )
        }.getOrNull() ?: return null
        val overview = downsampleMax(decoded.peaks, 2000)
        if (overview.isEmpty()) return null
        memoryCache.put(trackId, overview)
        val diskFile = getDiskCacheFile(context, trackId)
        withContext(Dispatchers.IO) { saveSamplesToDisk(diskFile, overview) }
        return overview
    }

    suspend fun prefetchWaveform(context: Context, track: Track, api: SoundCloudApi? = null) {
        if (track.id == 0L || memoryCache.get(track.id) != null) return
        if (inFlightRequests.putIfAbsent(track.id, true) != null) return

        try {
            soundCloudSamples(context, track, api)
        } finally {
            inFlightRequests.remove(track.id)
        }
    }

    private suspend fun soundCloudSamples(context: Context, track: Track, api: SoundCloudApi?): FloatArray? {
        val trackId = track.id
        if (trackId == 0L) return null

        memoryCache.get(trackId)?.let { return it }

        val diskFile = getDiskCacheFile(context, trackId)
        if (diskFile.exists() && diskFile.length() > 0) {
            try {
                val samples = withContext(Dispatchers.IO) { readSamplesFromDisk(diskFile) }
                if (samples != null && samples.isNotEmpty()) {
                    memoryCache.put(trackId, samples)
                    return samples
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed reading disk cache for track $trackId", e)
            }
        }

        return fetchAndCache(context, track, api)
    }

    @UnstableApi
    private suspend fun decodeAndCache(
        context: Context,
        track: Track,
        onProgress: ((Float) -> Unit)?,
    ): FullTrackWaveformDecoder.DecodedWaveform? {
        val trackId = track.id
        decodedCache.get(trackId)?.let { return it }
        val appContext = context.applicationContext

        val listeners = progressListeners.computeIfAbsent(trackId) { CopyOnWriteArrayList() }
        if (onProgress != null) listeners.add(onProgress)

        val deferred = detachedDecodes.compute(trackId) { _, existing ->
            if (existing != null && existing.isActive) {
                existing
            } else {
                decodeScope.async {
                    try {
                        decodedCache.get(trackId)?.let { return@async it }
                        var best: FullTrackWaveformDecoder.DecodedWaveform? = null
                        var attempts = 0
                        while (attempts < 3 && isActive) {
                            attempts++
                            if (attempts > 1) kotlinx.coroutines.delay(1_500L)

                            var stream = StreamResolver.resolveStreamWithDrm(appContext, track)
                            if (stream == null || stream.url.isBlank()) {
                                val local = runCatching { DownloadManager.getLocalTrack(trackId) }.getOrNull()
                                val lp = local?.localAudioPath.orEmpty()
                                if (lp.isNotEmpty()) {
                                    stream = if (lp.startsWith("exo_cache://")) {
                                        OfflineDrmLicenses.resolve(appContext, lp)?.let { dl ->
                                            ResolvedStream(dl.url, licenseAuthToken = dl.license, source = "local")
                                        }
                                    } else if (lp.startsWith("content://") || File(lp).exists()) {
                                        ResolvedStream(lp, source = "local")
                                    } else null
                                }
                            }
                            if (stream == null || stream.url.isBlank()) {
                                Log.w(TAG, "No stream to decode a waveform from for track $trackId (attempt $attempts)")
                                if (attempts >= 3) {
                                    com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag(
                                        'W',
                                        "WAVEFORM_FAIL id=$trackId reason=no_stream src=${track.source}",
                                    )
                                }
                                continue
                            }
                            val durationHintMs = track.actualDurationMs.takeIf { it > 0L }
                                ?: track.durationMs.takeIf { (it ?: 0L) > 0L }
                                ?: 0L
                            val decoded = FullTrackWaveformDecoder.decodePeaks(
                                context = appContext,
                                streamUrl = stream.url,
                                licenseAuthToken = stream.licenseAuthToken,
                                durationHintMs = durationHintMs,
                                shouldCancel = { !isActive },
                                onProgress = { p ->
                                    progressListeners[trackId]?.forEach { cb ->
                                        runCatching { cb(p) }
                                    }
                                },
                            ) ?: continue

                            if (decoded.complete) {
                                best = decoded
                                break
                            }
                            if (best == null || decoded.durationMs > best.durationMs) best = decoded
                        }

                        if (best != null && best.complete) {
                            decodedCache.put(trackId, best)
                            val diskFile = getDecodedCacheFile(appContext, trackId)
                            saveDecodedToDisk(diskFile, best)
                            com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag(
                                'I',
                                "WAVEFORM_OK id=$trackId buckets=${best.peaks.size} durMs=${best.durationMs} pps=${best.peaksPerSecond}",
                            )
                        } else if (best != null) {
                            Log.w(
                                TAG,
                                "Waveform decode still incomplete for track $trackId; " +
                                    "showing partial wave without caching it",
                            )
                            com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag(
                                'W',
                                "WAVEFORM_PARTIAL id=$trackId buckets=${best.peaks.size} durMs=${best.durationMs}",
                            )
                        } else {
                            com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag(
                                'W',
                                "WAVEFORM_FAIL id=$trackId reason=decode_null src=${track.source}",
                            )
                        }
                        best
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Waveform decode failed for track $trackId: ${e.message}")
                        null
                    }
                }.also { job ->
                    job.invokeOnCompletion {
                        detachedDecodes.remove(trackId, job)
                        progressListeners.remove(trackId)
                    }
                }
            }
        }!!

        return try {
            deferred.await()
        } finally {
            if (onProgress != null) {
                progressListeners[trackId]?.remove(onProgress)
            }
        }
    }

    private suspend fun fetchAndCache(context: Context, track: Track, api: SoundCloudApi?): FloatArray? =
        withContext(Dispatchers.IO) {
            try {
                if (track.id < 0L && track.waveformUrl.isNullOrBlank()) return@withContext null
                var url = track.waveformUrl
                if (url.isNullOrBlank() && track.source == "soundcloud" && track.isSoundCloudCatalogTrack) {
                    try {
                        val effectiveApi = api ?: RetrofitClient.create(context)
                        url = effectiveApi.fetchTrackByIdMobile(track.id, track.secretToken)?.waveformUrl
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed fetching waveformUrl for ${track.id}: ${e.message}")
                    }
                }

                if (url.isNullOrBlank()) return@withContext null

                val request = Request.Builder().url(url).build()
                val responseBody =
                    httpClient.newCall(request).execute().use { it.body?.string() } ?: return@withContext null

                val json = JSONObject(responseBody)
                val height = json.optDouble("height", 140.0)
                val arr = json.optJSONArray("samples") ?: return@withContext null
                val count = arr.length()
                if (count == 0) return@withContext null

                val samples = FloatArray(count) { i ->
                    Math.pow((arr.getDouble(i) / height).coerceIn(0.0, 1.0), 1.5).toFloat().coerceIn(0.02f, 1f)
                }

                memoryCache.put(track.id, samples)

                val diskFile = getDiskCacheFile(context, track.id)
                saveSamplesToDisk(diskFile, samples)

                samples
            } catch (e: Exception) {
                Log.e(TAG, "Error fetching waveform for ${track.id}: ${e.message}")
                null
            }
        }

    private fun getDiskCacheFile(context: Context, trackId: Long): File {
        val dir = File(context.cacheDir, "waveforms").apply { if (!exists()) mkdirs() }
        val prefix = if (trackId < 0L) "wf3_" else "wf_"
        return File(dir, "$prefix$trackId.bin")
    }

    private fun getDecodedCacheFile(context: Context, trackId: Long): File {
        val dir = File(context.cacheDir, "waveforms").apply { if (!exists()) mkdirs() }
        return File(dir, "wfdec_$trackId.bin")
    }

    private fun saveSamplesToDisk(file: File, samples: FloatArray) {
        try {
            DataOutputStream(FileOutputStream(file).buffered()).use { out ->
                out.writeInt(samples.size)
                for (s in samples) {
                    out.writeFloat(s)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving waveform to disk", e)
        }
    }

    private fun readSamplesFromDisk(file: File): FloatArray? {
        return try {
            DataInputStream(FileInputStream(file).buffered()).use { input ->
                val size = input.readInt()
                if (size in 10..5000) {
                    val array = FloatArray(size)
                    for (i in 0 until size) {
                        array[i] = input.readFloat()
                    }
                    array
                } else null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun saveDecodedToDisk(file: File, decoded: FullTrackWaveformDecoder.DecodedWaveform) {
        try {
            DataOutputStream(FileOutputStream(file).buffered()).use { out ->
                out.writeInt(DECODED_CACHE_VERSION)
                out.writeInt(decoded.peaks.size)
                out.writeLong(decoded.durationMs)
                out.writeInt(decoded.peaksPerSecond)
                out.writeBoolean(decoded.complete)
                for (v in decoded.peaks) {
                    out.writeFloat(v)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving decoded waveform to disk", e)
        }
    }

    private fun readDecodedFromDisk(file: File): FullTrackWaveformDecoder.DecodedWaveform? {
        return try {
            DataInputStream(FileInputStream(file).buffered()).use { input ->
                val version = input.readInt()
                if (version != DECODED_CACHE_VERSION) return null
                val size = input.readInt()
                if (size !in 10..100_000) return null
                val durationMs = input.readLong()
                val pps = input.readInt()
                val complete = input.readBoolean()
                if (durationMs <= 0L || pps <= 0) return null
                if (!complete) return null
                val peaks = FloatArray(size)
                for (i in 0 until size) {
                    peaks[i] = input.readFloat()
                }
                FullTrackWaveformDecoder.DecodedWaveform(
                    peaks = peaks,
                    durationMs = durationMs,
                    peaksPerSecond = pps,
                    complete = true,
                )
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun downsampleMax(samples: FloatArray, buckets: Int): FloatArray {
        if (buckets <= 0 || samples.isEmpty()) return FloatArray(0)
        if (samples.size <= buckets) return samples
        val out = FloatArray(buckets)
        val perBucket = samples.size.toFloat() / buckets
        for (b in 0 until buckets) {
            val from = floor(b * perBucket).toInt()
            val to = floor((b + 1) * perBucket).toInt().coerceAtLeast(from + 1)
            var peak = 0f
            for (i in from until minOf(to, samples.size)) {
                if (samples[i] > peak) peak = samples[i]
            }
            out[b] = peak.coerceIn(0f, 1f)
        }
        return out
    }
}
