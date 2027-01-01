package com.alananasss.kittytune.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import com.alananasss.kittytune.data.network.ProxyManager
import com.alananasss.kittytune.utils.PlayerArtworkCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min

/**
 * Loads, caches, downscales, and shapes artwork/avatar bitmaps for Glance app widgets.
 *
 * Pre-shaping bitmaps (squircle corners, circular avatars, vinyl-behind-sleeve) ensures
 * Material 3 Expressive geometry renders crisply on every Android API level (26–37) and stays
 * well within Android AppWidgetBinder IPC limits.
 */
object WidgetArtworkLoader {

    private const val CACHE_DIR = "widget_art"
    private const val CACHE_TTL_MS = 7L * 24 * 60 * 60 * 1000L
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    suspend fun loadTrackBitmap(
        context: Context,
        trackId: Long,
        artworkUrl: String?,
        maxSizePx: Int = 240,
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (trackId > 0L) {
            PlayerArtworkCache.pathOrNull(context, trackId)?.let { localPath ->
                decodeSampledFile(localPath, maxSizePx)?.let { return@withContext it }
            }
        }
        loadBitmap(context, artworkUrl, maxSizePx)
    }

    /**
     * Decodes a local artwork file path downsampled cleanly to stay well under Binder limits,
     * pre-rounding its corners for crisp Material 3 Expressive squircle rendering.
     */
    fun loadLocalCoverRounded(
        path: String?,
        outputSizePx: Int = 220,
        cornerRadiusFraction: Float = 0.20f,
    ): Bitmap? {
        val clean = path?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val sampled = decodeSampledFile(clean.removePrefix("file://"), outputSizePx) ?: return null
        return roundCorners(sampled, outputSizePx = outputSizePx, cornerRadiusFraction = cornerRadiusFraction)
    }

    /**
     * Decodes a local artwork file path and renders the Material 3 Expressive vinyl-behind-sleeve
     * composition matching the player and community widgets.
     */
    fun loadLocalVinylSleeve(
        path: String?,
        sleeveSizePx: Int = 220,
        labelColorArgb: Int = 0xFFFF5500.toInt(),
    ): Bitmap? {
        val clean = path?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val sampled = decodeSampledFile(clean.removePrefix("file://"), sleeveSizePx) ?: return null
        return composeVinylSleeve(artwork = sampled, sleeveSizePx = sleeveSizePx, labelColorArgb = labelColorArgb)
    }

    suspend fun loadBitmap(
        context: Context,
        source: String?,
        maxSizePx: Int = 240,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val raw = source?.trim()?.takeIf { it.isNotEmpty() } ?: return@withContext null
        if (!raw.startsWith("http://") && !raw.startsWith("https://")) {
            val path = raw.removePrefix("file://")
            return@withContext decodeSampledFile(path, maxSizePx)
        }
        if (raw.startsWith("https://picsum.photos")) return@withContext null

        val sizedUrl = normalizeArtworkUrl(raw, if (maxSizePx >= 320) "t500x500" else "t300x300")
        val cacheDir = File(context.cacheDir, CACHE_DIR).apply { mkdirs() }
        val file = File(cacheDir, "${sha256(sizedUrl)}.jpg")
        val now = System.currentTimeMillis()
        if (file.isFile && file.length() > 0L && now - file.lastModified() < CACHE_TTL_MS) {
            decodeSampledFile(file.absolutePath, maxSizePx)?.let { return@withContext it }
        }

        val candidates = buildList {
            add(sizedUrl)
            if (sizedUrl.contains("-t500x500.")) add(sizedUrl.replace("-t500x500.", "-large."))
            else if (sizedUrl.contains("-t300x300.")) add(sizedUrl.replace("-t300x300.", "-large."))
            if (sizedUrl != raw) add(raw)
        }.distinct()

        val client = ProxyManager.getOkHttpClient(context)
        for (url in candidates) {
            val downloaded = runCatching {
                val requestBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                if (url.contains("sndcdn.com")) {
                    requestBuilder.header("Referer", "https://soundcloud.com/")
                }
                client.newCall(requestBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful) return@use false
                    val bytes = response.body.bytes()
                    if (bytes.isEmpty()) return@use false
                    val tmp = File.createTempFile("w_art_", ".tmp", cacheDir)
                    try {
                        tmp.writeBytes(bytes)
                        tmp.renameTo(file)
                    } finally {
                        tmp.delete()
                    }
                    true
                }
            }.getOrDefault(false)

            if (downloaded) {
                decodeSampledFile(file.absolutePath, maxSizePx)?.let { return@withContext it }
            }
        }
        null
    }

    internal fun normalizeArtworkUrl(url: String, sizeToken: String): String {
        var resolved = url
        if (resolved.contains("{size}")) resolved = resolved.replace("{size}", sizeToken)
        if (resolved.contains("{format}")) resolved = resolved.replace("{format}", sizeToken)
        if (resolved.contains("default_avatar") && resolved.contains("t500x500")) {
            resolved = resolved.replace("t500x500", "large")
        }
        if (resolved.contains("-large.")) {
            resolved = resolved.replace("-large.", "-$sizeToken.")
        } else if (resolved.contains("-t500x500.") && sizeToken != "t500x500") {
            resolved = resolved.replace("-t500x500.", "-$sizeToken.")
        }
        return resolved
    }

    fun roundCorners(
        source: Bitmap,
        outputSizePx: Int,
        cornerRadiusFraction: Float = 0.22f,
    ): Bitmap {
        val size = outputSizePx.coerceAtLeast(32)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val shader = centerCropShader(source, size, size)
        paint.shader = shader
        val radius = size * cornerRadiusFraction.coerceIn(0f, 0.5f)
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), radius, radius, paint)
        return output
    }

    fun circularAvatar(
        source: Bitmap,
        outputSizePx: Int = 128,
        ringColorArgb: Int? = null,
        ringStrokePx: Float = 4f,
    ): Bitmap {
        val size = outputSizePx.coerceAtLeast(32)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val half = size / 2f
        val inset = if (ringColorArgb != null) ringStrokePx else 0f

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = centerCropShader(source, size, size)
        }
        canvas.drawCircle(half, half, (half - inset).coerceAtLeast(1f), paint)

        if (ringColorArgb != null && ringStrokePx > 0f) {
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = ringStrokePx
                color = ringColorArgb
            }
            canvas.drawCircle(half, half, half - ringStrokePx / 2f, ringPaint)
        }
        return output
    }

    /**
     * Composes a square rounded-corner sleeve on the left with a grooved vinyl disc peeking out
     * on the right (echoing SoundCloud's Community widget portrait visual with crisp Material 3
     * Expressive anti-aliasing and dynamic label tint).
     */
    fun composeVinylSleeve(
        artwork: Bitmap?,
        sleeveSizePx: Int = 240,
        labelColorArgb: Int = 0xFFFF5500.toInt(),
        surfaceFallbackArgb: Int = 0xFF2B2930.toInt(),
        onSurfaceFallbackArgb: Int = 0xFFE6E1E5.toInt(),
    ): Bitmap {
        val sleeve = sleeveSizePx.coerceAtLeast(96)
        val totalWidth = (sleeve * 1.44f).toInt()
        val output = Bitmap.createBitmap(totalWidth, sleeve, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        // 1. Vinyl disc peeking out to the right
        val discRadius = sleeve * 0.44f
        val discCx = sleeve * 0.96f
        val discCy = sleeve * 0.5f

        val vinylPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        vinylPaint.color = 0xFF141416.toInt()
        canvas.drawCircle(discCx, discCy, discRadius, vinylPaint)

        // Subtle vinyl grooves
        val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1f, sleeve / 180f)
            color = 0x2EFFFFFF
        }
        for (factor in floatArrayOf(0.92f, 0.82f, 0.72f, 0.62f, 0.52f)) {
            canvas.drawCircle(discCx, discCy, discRadius * factor, groovePaint)
        }

        // Dynamic M3 center label + spindle hole
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = labelColorArgb }
        canvas.drawCircle(discCx, discCy, discRadius * 0.34f, labelPaint)

        val innerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1.5f, sleeve / 120f)
            color = 0x44FFFFFF
        }
        canvas.drawCircle(discCx, discCy, discRadius * 0.24f, innerRingPaint)

        val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF141416.toInt() }
        canvas.drawCircle(discCx, discCy, discRadius * 0.10f, holePaint)

        // 2. Soft sleeve shadow cast onto the vinyl
        val sleeveRadius = sleeve * 0.16f
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44000000 }
        canvas.drawRoundRect(
            RectF(sleeve * 0.04f, sleeve * 0.02f, sleeve * 1.04f, sleeve.toFloat()),
            sleeveRadius,
            sleeveRadius,
            shadowPaint,
        )

        // 3. Track sleeve artwork (or clean tonal placeholder)
        val sleeveRect = RectF(0f, 0f, sleeve.toFloat(), sleeve.toFloat())
        if (artwork != null) {
            val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                shader = centerCropShader(artwork, sleeve, sleeve)
            }
            canvas.drawRoundRect(sleeveRect, sleeveRadius, sleeveRadius, artPaint)
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = surfaceFallbackArgb }
            canvas.drawRoundRect(sleeveRect, sleeveRadius, sleeveRadius, bgPaint)
            val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = onSurfaceFallbackArgb }
            val r = sleeve * 0.09f
            canvas.drawCircle(sleeve * 0.42f, sleeve * 0.62f, r, notePaint)
            canvas.drawRoundRect(
                RectF(sleeve * 0.47f, sleeve * 0.30f, sleeve * 0.54f, sleeve * 0.62f),
                r * 0.3f,
                r * 0.3f,
                notePaint,
            )
            canvas.drawRoundRect(
                RectF(sleeve * 0.47f, sleeve * 0.30f, sleeve * 0.66f, sleeve * 0.38f),
                r * 0.3f,
                r * 0.3f,
                notePaint,
            )
        }

        // Subtle crisp outline around sleeve
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1f, sleeve / 140f)
            color = 0x22FFFFFF
        }
        canvas.drawRoundRect(sleeveRect, sleeveRadius, sleeveRadius, borderPaint)

        return output
    }

    private fun centerCropShader(source: Bitmap, targetWidth: Int, targetHeight: Int): BitmapShader {
        val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val scale = max(
            targetWidth.toFloat() / source.width.coerceAtLeast(1),
            targetHeight.toFloat() / source.height.coerceAtLeast(1),
        )
        val dx = (targetWidth - source.width * scale) / 2f
        val dy = (targetHeight - source.height * scale) / 2f
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(dx, dy)
        }
        shader.setLocalMatrix(matrix)
        return shader
    }

    private fun decodeSampledFile(path: String, maxSizePx: Int): Bitmap? {
        val file = File(path)
        if (!file.isFile || file.length() <= 0L) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var inSampleSize = 1
        val target = maxSizePx.coerceAtLeast(64)
        while (bounds.outWidth / (inSampleSize * 2) >= target &&
            bounds.outHeight / (inSampleSize * 2) >= target
        ) {
            inSampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching { BitmapFactory.decodeFile(path, opts) }.getOrNull()
    }

    private fun sha256(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray())
            .joinToString("") { "%02x".format(it) }
}
