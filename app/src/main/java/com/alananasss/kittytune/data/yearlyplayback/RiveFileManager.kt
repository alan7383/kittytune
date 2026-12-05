package com.alananasss.kittytune.data.yearlyplayback

import android.content.Context
import android.util.Log
import app.rive.runtime.kotlin.core.Rive
import com.alananasss.kittytune.data.network.ProxyManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * Manages downloading, disk-caching, and Rive C++ engine loading of SoundCloud's
 * authentic Wrapped vector animation file (ysc2025-fan-v1.riv / ysc2025-creator-v1.riv).
 */
class RiveFileManager(
    private val context: Context,
    val imageAssetStore: ImageAssetStore
) {
    suspend fun loadRiveFile(
        target: YearlyPlaybackTarget,
        year: Int,
        riveUrl: String?
    ): app.rive.runtime.kotlin.core.File? = withContext(Dispatchers.IO) {
        runCatching {
            Rive.init(context)
            val candidatePaths = listOf(
                "/system/fonts/NotoSansCJK-Regular.ttc",
                "/system/fonts/NotoSansArabic-Regular.ttf"
            )
            for (path in candidatePaths) {
                val f = File(path)
                if (f.exists() && f.canRead()) {
                    val registered = Rive.setFallbackFont(f.readBytes())
                    Log.d(TAG, "Registered fallback font '$path': $registered")
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Rive.init or fallback font registration error", err)
        }

        val slug = if (target == YearlyPlaybackTarget.FAN) "fans" else "creators"
        val fallback = when {
            year == 2026 && target == YearlyPlaybackTarget.FAN -> FALLBACK_RIVE_2026
            year == 2025 -> "https://assets.web.soundcloud.cloud/n/animations/ysc2025-$slug-v1.riv"
            else -> null
        }
        val candidates = listOfNotNull(riveUrl?.takeIf { it.isNotBlank() }, fallback).distinct()
        val dir = File(context.cacheDir, "yearly_playback").apply { mkdirs() }
        val client = ProxyManager.getOkHttpClient(context)
        for (url in candidates) {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
            val cache = File(dir, "$year-$slug-$digest.riv")
            try {
                val bytes = if (cache.isFile) cache.readBytes() else {
                    val request = Request.Builder().url(url).build()
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) null else response.body?.bytes()
                    } ?: continue
                }
                val rive = app.rive.runtime.kotlin.core.File(
                    bytes = bytes,
                    fileAssetLoader = DefaultFileAssetLoader(imageAssetStore),
                )
                if (!cache.isFile) {
                    // A second story can read the cache while this one is still downloading.
                    try {
                        val pending = File.createTempFile("wrapped-", ".riv", dir)
                        try {
                            pending.writeBytes(bytes)
                            pending.renameTo(cache)
                        } finally {
                            pending.delete()
                        }
                    } catch (_: Throwable) {}
                }
                return@withContext rive
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                cache.delete()
                Log.w(TAG, "Could not load the $year Wrapped animation ($target)", error)
            }
        }
        null
    }

    companion object {
        private const val TAG = "RiveFileManager"
        private const val FALLBACK_RIVE_2026 =
            "https://assets.web.soundcloud.cloud/n/animations/fans2026-2026.11.30-90ec78.riv"
    }
}
