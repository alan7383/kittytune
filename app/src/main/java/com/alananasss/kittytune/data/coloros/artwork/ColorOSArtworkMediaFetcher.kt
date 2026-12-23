package com.alananasss.kittytune.data.coloros.artwork

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.alananasss.kittytune.data.DataSaver
import com.alananasss.kittytune.data.cover.AppleMusicCanvasProvider
import com.alananasss.kittytune.data.cover.TidalAnimatedCoverProvider
import com.alananasss.kittytune.data.zapret.ZapretManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Resolves, downloads/remuxes, verifies, and caches square MP4 motion artwork for
 * ColorOS Live Lyrics Bridge using KittyTune's TIDAL and Apple Music artwork providers.
 */
internal class ColorOSArtworkMediaFetcher(
    private val context: Context,
    private val cache: ColorOSArtworkCache,
) {
    sealed class FetchOutcome {
        data class Ready(
            val fileId: String,
            val asset: ColorOSArtworkContract.ArtworkAsset,
            val reason: String,
        ) : FetchOutcome()

        data class Failure(
            val status: ColorOSArtworkContract.ArtworkResult.Status,
            val reason: String,
            val retryAfterMs: Long = 0L,
        ) : FetchOutcome()
    }

    private val httpClient = ZapretManager.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun fetch(
        query: ColorOSArtworkContract.ArtworkQuery,
        isCancelled: () -> Boolean,
    ): FetchOutcome {
        val fileId = cache.cacheKeyFor(query)
        val byteLimit = minOf(query.maxFileBytes, ColorOSArtworkContract.MAX_FILE_BYTES)

        // 1. Instant verified cache hit.
        if (cache.pinIfExists(fileId)) {
            val cachedAsset = inspectFile(cache.fileFor(fileId), fileId, byteLimit)
            if (cachedAsset != null && cachedAsset.fits(query)) {
                return FetchOutcome.Ready(fileId = fileId, asset = cachedAsset, reason = "cache_hit")
            }
            cache.unpin(fileId)
        }

        if (isCancelled()) {
            return FetchOutcome.Failure(ColorOSArtworkContract.ArtworkResult.Status.ERROR, "cancelled")
        }

        if (DataSaver.isActive(context)) {
            return FetchOutcome.Failure(
                ColorOSArtworkContract.ArtworkResult.Status.NETWORK_BLOCKED,
                "data_saver",
            )
        }

        val durationSec = (query.durationMs / 1_000L).toInt().takeIf { it > 0 }
        val maxDim = minOf(query.maxWidth, query.maxHeight, ColorOSArtworkContract.MAX_RESOLUTION)
        var sawVideoCandidate = false

        // 2. Direct Apple Music URL lookup when supplied by caller.
        if (query.appleMusicUrl.isNotEmpty()) {
            val directAppleUrl = resolveAppleMusicUrlDirect(query.appleMusicUrl)
            if (directAppleUrl != null) {
                sawVideoCandidate = true
                materializeCandidate(directAppleUrl, fileId, query, byteLimit, "apple_url", isCancelled)?.let {
                    return it
                }
            }
        }

        if (isCancelled()) {
            return FetchOutcome.Failure(ColorOSArtworkContract.ArtworkResult.Status.ERROR, "cancelled")
        }

        // 3. TIDAL animated square covers (native progressive MP4: 1280x1280 / 640x640 / 320x320).
        val tidalUrl = TidalAnimatedCoverProvider.resolveAnimatedArtwork(
            title = query.title,
            artist = query.artist.takeIf { it.isNotBlank() },
            album = query.album.takeIf { it.isNotBlank() },
            durationSeconds = durationSec,
        )
        if (!tidalUrl.isNullOrBlank()) {
            sawVideoCandidate = true
            val sizedVariants = buildTidalSizeVariants(tidalUrl, maxDim)
            for (variantUrl in sizedVariants) {
                if (isCancelled()) {
                    return FetchOutcome.Failure(ColorOSArtworkContract.ArtworkResult.Status.ERROR, "cancelled")
                }
                materializeCandidate(variantUrl, fileId, query, byteLimit, "tidal_square", isCancelled)?.let {
                    return it
                }
            }
        }

        if (isCancelled()) {
            return FetchOutcome.Failure(ColorOSArtworkContract.ArtworkResult.Status.ERROR, "cancelled")
        }

        // 4. Apple Music square motion cover search (MP4 or HLS remuxed to video-only MP4).
        val appleCanvas = AppleMusicCanvasProvider.getBySongArtist(
            song = query.title,
            artist = query.artist,
            album = query.album.takeIf { it.isNotBlank() },
            durationSeconds = durationSec,
            preferredAspect = AppleMusicCanvasProvider.CanvasAspectPreference.SQUARE,
        )
        val appleUrl = appleCanvas?.animated
        if (!appleUrl.isNullOrBlank()) {
            sawVideoCandidate = true
            materializeCandidate(appleUrl, fileId, query, byteLimit, "apple_square", isCancelled)?.let {
                return it
            }
        }

        return if (sawVideoCandidate) {
            FetchOutcome.Failure(ColorOSArtworkContract.ArtworkResult.Status.UNSUPPORTED, "no_compliant_mp4")
        } else {
            FetchOutcome.Failure(ColorOSArtworkContract.ArtworkResult.Status.NO_MOTION, "no_motion_artwork")
        }
    }

    private suspend fun materializeCandidate(
        url: String,
        fileId: String,
        query: ColorOSArtworkContract.ArtworkQuery,
        byteLimit: Long,
        reason: String,
        isCancelled: () -> Boolean,
    ): FetchOutcome.Ready? {
        val tempFile = cache.createTempFile()
        try {
            val isHls = url.contains(".m3u8", ignoreCase = true)
            val downloaded = if (isHls) {
                val chosenPlaylist = selectSquareHlsVariant(url, query) ?: url
                remuxHlsToMp4(chosenPlaylist, tempFile, isCancelled)
            } else {
                downloadDirectMp4(url, tempFile, byteLimit, isCancelled)
            }
            if (!downloaded || isCancelled() || !tempFile.isFile || tempFile.length() <= 0L || tempFile.length() > byteLimit) {
                tempFile.delete()
                return null
            }

            val asset = inspectFile(tempFile, fileId, byteLimit)
            if (asset == null || !asset.fits(query)) {
                tempFile.delete()
                return null
            }

            cache.commitAndPin(fileId, tempFile)
            return FetchOutcome.Ready(fileId = fileId, asset = asset, reason = reason)
        } catch (_: Exception) {
            tempFile.delete()
            return null
        }
    }

    private fun inspectFile(
        file: File,
        version: String,
        byteLimit: Long,
    ): ColorOSArtworkContract.ArtworkAsset? {
        if (!file.isFile || file.length() <= 0L || file.length() > byteLimit) return null
        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                ColorOSArtworkFileVerifier.inspect(
                    descriptor = fd,
                    assetId = UUID.randomUUID().toString(),
                    version = version,
                    maxBytes = byteLimit,
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun downloadDirectMp4(
        url: String,
        target: File,
        byteLimit: Long,
        isCancelled: () -> Boolean,
    ): Boolean {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", BROWSER_USER_AGENT)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return false
            val contentLength = resp.body.contentLength()
            if (contentLength > byteLimit) return false
            val stream = resp.body.byteStream()
            FileOutputStream(target).use { out ->
                val buf = ByteArray(32 * 1024)
                var total = 0L
                while (true) {
                    if (isCancelled()) return false
                    val read = stream.read(buf)
                    if (read < 0) break
                    total += read
                    if (total > byteLimit) return false
                    out.write(buf, 0, read)
                }
                out.flush()
            }
            return target.length() in 1L..byteLimit
        }
    }

    /**
     * Parses an HLS master playlist and selects the highest-resolution square H.264/HEVC variant
     * within `query.maxWidth x query.maxHeight` and `<= 60 fps`.
     */
    private fun selectSquareHlsVariant(
        masterUrl: String,
        query: ColorOSArtworkContract.ArtworkQuery,
    ): String? {
        val baseUrl = masterUrl.toHttpUrlOrNull() ?: return null
        val playlistText = runCatching {
            val req = Request.Builder()
                .url(baseUrl)
                .get()
                .header("User-Agent", BROWSER_USER_AGENT)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body.string()
            }
        }.getOrNull() ?: return null

        val lines = playlistText.lines()
        if (lines.none { it.startsWith("#EXT-X-STREAM-INF:") }) {
            return masterUrl
        }

        val maxW = minOf(query.maxWidth, ColorOSArtworkContract.MAX_RESOLUTION)
        val maxH = minOf(query.maxHeight, ColorOSArtworkContract.MAX_RESOLUTION)

        data class Variant(
            val uri: String,
            val width: Int,
            val height: Int,
            val bandwidth: Long,
            val isAvc: Boolean,
        )

        var best: Variant? = null
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                val attrs = line.removePrefix("#EXT-X-STREAM-INF:")
                var nextIdx = i + 1
                while (nextIdx < lines.size && (lines[nextIdx].isBlank() || lines[nextIdx].startsWith("#"))) {
                    nextIdx++
                }
                val uriLine = lines.getOrNull(nextIdx)?.trim().orEmpty()
                if (uriLine.isNotEmpty()) {
                    val resMatch = RESOLUTION_REGEX.find(attrs)
                    val w = resMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    val h = resMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0
                    val fps = FRAME_RATE_REGEX.find(attrs)?.groupValues?.get(1)?.toDoubleOrNull() ?: 30.0
                    val codecs = CODECS_REGEX.find(attrs)?.groupValues?.get(1).orEmpty().lowercase()
                    val bw = BANDWIDTH_REGEX.find(attrs)?.groupValues?.get(1)?.toLongOrNull() ?: 0L

                    val codecSupported = codecs.isEmpty() ||
                        codecs.contains("avc1") ||
                        codecs.contains("hvc1") ||
                        codecs.contains("hev1")
                    val isAvc = codecs.contains("avc1")
                    val fitsBounds = w in 1..maxW &&
                        h in 1..maxH &&
                        ColorOSArtworkContract.isSquareWithinTolerance(w, h) &&
                        fps > 0.0 && fps <= 60.0

                    if (codecSupported && fitsBounds) {
                        val resolved = baseUrl.resolve(uriLine)?.toString()
                        if (resolved != null) {
                            val candidate = Variant(resolved, w, h, bw, isAvc)
                            val better = best == null ||
                                candidate.width > best.width ||
                                (candidate.width == best.width && candidate.isAvc && !best.isAvc) ||
                                (candidate.width == best.width && candidate.isAvc == best.isAvc && candidate.bandwidth > best.bandwidth)
                            if (better) best = candidate
                        }
                    }
                }
                i = nextIdx + 1
            } else {
                i++
            }
        }
        return best?.uri
    }

    @OptIn(UnstableApi::class)
    private suspend fun remuxHlsToMp4(
        hlsUrl: String,
        outputFile: File,
        isCancelled: () -> Boolean,
    ): Boolean {
        if (isCancelled()) return false
        val deferred = CompletableDeferred<ExportException?>()
        val dataSourceFactory = OkHttpDataSource.Factory(httpClient)
            .setUserAgent(BROWSER_USER_AGENT)
        val mediaItem = MediaItem.Builder()
            .setUri(hlsUrl)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .build()
        val edited = EditedMediaItem.Builder(mediaItem)
            .setRemoveAudio(true)
            .build()

        var transformer: Transformer? = null
        try {
            withContext(Dispatchers.Main) {
                val built = Transformer.Builder(context.applicationContext)
                    .setAssetLoaderFactory(
                        DefaultAssetLoaderFactory(
                            context.applicationContext,
                            DefaultDecoderFactory.Builder(context.applicationContext).build(),
                            androidx.media3.common.util.Clock.DEFAULT,
                            DefaultMediaSourceFactory(context.applicationContext).setDataSourceFactory(dataSourceFactory),
                            androidx.media3.datasource.DataSourceBitmapLoader(context.applicationContext),
                        )
                    )
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            deferred.complete(null)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException,
                        ) {
                            deferred.complete(exportException)
                        }
                    })
                    .build()
                transformer = built
                built.start(edited, outputFile.absolutePath)
            }

            val error = withTimeoutOrNull(REMUX_TIMEOUT_MS) {
                deferred.await()
            }
            if (!deferred.isCompleted || error != null || isCancelled()) {
                withContext(Dispatchers.Main) {
                    runCatching { transformer?.cancel() }
                }
                return false
            }
            return outputFile.isFile && outputFile.length() > 0L
        } catch (_: Exception) {
            withContext(Dispatchers.Main) {
                runCatching { transformer?.cancel() }
            }
            return false
        }
    }

    private suspend fun resolveAppleMusicUrlDirect(appleMusicUrl: String): String? = runCatching {
        val uri = URI(appleMusicUrl)
        val segments = uri.path.split('/').filter { it.isNotBlank() }
        if (segments.size < 3) return@runCatching null
        val storefront = segments[0].lowercase()
        val kind = segments[1].lowercase()
        val trailingId = segments.last().takeIf { it.all(Char::isDigit) }
        val songParam = uri.query?.split('&')
            ?.firstOrNull { it.startsWith("i=") }
            ?.removePrefix("i=")
            ?.takeIf { it.all(Char::isDigit) }

        val (endpointType, resourceId) = when {
            !songParam.isNullOrEmpty() -> "songs" to songParam
            kind == "song" && !trailingId.isNullOrEmpty() -> "songs" to trailingId
            kind == "album" && !trailingId.isNullOrEmpty() -> "albums" to trailingId
            else -> return@runCatching null
        }

        val token = AppleMusicCanvasProvider.getToken()
        val ampUrl = AppleMusicCanvasProvider.buildAmpUrl(
            "https://amp-api.music.apple.com/v1/catalog/$storefront/$endpointType/$resourceId"
        )
        val body = httpClient.newCall(AppleMusicCanvasProvider.ampRequest(ampUrl, token)).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            resp.body.string()
        } ?: return@runCatching null

        val root = JSONObject(body)
        val firstData = root.optJSONArray("data")?.optJSONObject(0)
        AppleMusicCanvasProvider.searchItem(firstData, AppleMusicCanvasProvider.CanvasAspectPreference.SQUARE)
            ?: root.optJSONObject("resources")?.optJSONObject("albums")?.let { albums ->
                albums.keys().asSequence().mapNotNull { key ->
                    AppleMusicCanvasProvider.searchItem(
                        albums.optJSONObject(key),
                        AppleMusicCanvasProvider.CanvasAspectPreference.SQUARE,
                    )
                }.firstOrNull()
            }
    }.getOrNull()

    private fun buildTidalSizeVariants(url: String, maxDim: Int): List<String> {
        val preferredSizes = when {
            maxDim >= 1280 -> listOf("1280x1280", "640x640", "320x320")
            maxDim >= 640 -> listOf("640x640", "320x320")
            else -> listOf("320x320")
        }
        val match = TIDAL_SIZE_SUFFIX_REGEX.find(url) ?: return listOf(url)
        val prefix = url.substring(0, match.range.first)
        return preferredSizes.map { size -> "$prefix/$size.mp4" }.distinct()
    }

    companion object {
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"
        private const val REMUX_TIMEOUT_MS = 22_000L

        private val RESOLUTION_REGEX = Regex("""RESOLUTION=(\d+)x(\d+)""")
        private val FRAME_RATE_REGEX = Regex("""FRAME-RATE=([0-9.]+)""")
        private val CODECS_REGEX = Regex("""CODECS="([^"]+)"""")
        private val BANDWIDTH_REGEX = Regex("""BANDWIDTH=(\d+)""")
        private val TIDAL_SIZE_SUFFIX_REGEX = Regex("""/\d+x\d+\.mp4$""", RegexOption.IGNORE_CASE)
    }
}
