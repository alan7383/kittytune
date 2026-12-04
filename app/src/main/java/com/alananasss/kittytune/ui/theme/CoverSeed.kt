package com.alananasss.kittytune.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The colour the whole palette is seeded from, taken off the cover that is playing (issue #33).
 *
 * The desktop app has done this for a while and this side had not: `rememberDynamicColorScheme` was already
 * in place, and `rememberDominantColor` already existed — but nothing joined them, so the theme followed the
 * wallpaper or the key colour and never the music. One swatch was all that was missing.
 *
 * Which swatch matters. `vibrantSwatch` is the one a palette is worth seeding from: it is the colour a person
 * would name if asked what colour the cover is. `dominantSwatch` is frequently the background — a sleeve that
 * is mostly black seeds a grey theme from a cover nobody would call grey. So vibrant first, then its muted
 * cousins, and dominant only as a last resort.
 */
internal data class ArtworkColors(
    val seedColor: Int?,
    val meshColors: List<Int> = emptyList(),
    val lightPlayerColor: Int = 0xFF1E1E1E.toInt(),
    val darkPlayerColor: Int = 0xFF1E1E1E.toInt(),
)

internal object CoverSeed {

    private const val MAX_CACHE_ENTRIES = 256
    private val locks = Array(16) { Mutex() }
    private val cache = object : LinkedHashMap<String, ArtworkColors>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArtworkColors>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    fun cachedColors(url: String?): ArtworkColors? {
        if (url.isNullOrBlank() || url.contains("picsum.photos")) return null
        return synchronized(cache) { cache[url] }
    }

    suspend fun prefetch(context: Context, url: String?) {
        if (cachedColors(url) != null) return
        extractColors(context, url)
    }

    /**
     * @return the seed as an ARGB int, or null when there is nothing worth seeding from.
     */
    suspend fun extract(context: Context, url: String?): Int? {
        return extractColors(context, url).seedColor
    }

    /**
     * Extracts both the primary dynamic theme seed color and the multi-shade mesh palette for the lyrics background.
     */
    suspend fun extractColors(context: Context, url: String?): ArtworkColors {
        if (url.isNullOrBlank() || url.contains("picsum.photos")) return ArtworkColors(null)
        cachedColors(url)?.let { return it }

        val lock = locks[(url.hashCode() and Int.MAX_VALUE) % locks.size]
        return lock.withLock {
            cachedColors(url)?.let { return@withLock it }
            val bitmap = withContext(Dispatchers.IO) { loadBitmap(context, url) }
                ?: return@withLock ArtworkColors(null)
            val colors = withContext(Dispatchers.Default) {
                runCatching { paletteFrom(bitmap) }.getOrNull()
            } ?: return@withLock ArtworkColors(null)
            synchronized(cache) { cache[url] = colors }
            colors
        }
    }

    private suspend fun loadBitmap(context: Context, url: String): Bitmap? = runCatching {
        val request = ImageRequest.Builder(context)
            .data(url)
            // Palette reads pixels back, which a hardware bitmap will not allow.
            .allowHardware(false)
            // Small on purpose: few enough pixels to be fast, enough for stable color histogram & palette
            .size(SAMPLE_PX)
            .build()
        (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
    }.onFailure { if (it is CancellationException) throw it }.getOrNull()

    private fun paletteFrom(bitmap: Bitmap): ArtworkColors {
        val palette = Palette.from(bitmap).generate()
        val seedPalette = Palette.from(bitmap).clearFilters().generate()
        val seed = seedPalette.vibrantSwatch ?: seedPalette.lightVibrantSwatch
            ?: seedPalette.darkVibrantSwatch ?: seedPalette.mutedSwatch ?: seedPalette.dominantSwatch
        val light = palette.darkVibrantSwatch ?: palette.vibrantSwatch ?: palette.dominantSwatch
        val dark = palette.lightVibrantSwatch ?: palette.lightMutedSwatch ?: palette.vibrantSwatch
        val dominant = palette.getDominantColor(0xFF1E1E1E.toInt())
        val luminance = (0.299 * android.graphics.Color.red(dominant) +
            0.587 * android.graphics.Color.green(dominant) +
            0.114 * android.graphics.Color.blue(dominant)) / 255
        return ArtworkColors(
            seedColor = seed?.rgb,
            meshColors = ArtworkPalette.meshPalette(bitmap),
            lightPlayerColor = light?.rgb ?: 0xFF1E1E1E.toInt(),
            darkPlayerColor = dark?.rgb ?: if (luminance <= 0.5) 0xFF424242.toInt() else dominant,
        )
    }

    /** Enough pixels for a stable answer, few enough to be free. */
    private const val SAMPLE_PX = 96
}
