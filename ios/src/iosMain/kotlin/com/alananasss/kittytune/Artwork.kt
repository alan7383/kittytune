package com.alananasss.kittytune

import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.intercept.Interceptor
import coil3.network.httpHeaders
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.request.crossfade
import coil3.size.pxOrElse
import com.alananasss.kittytune.data.DataSaver
import com.alananasss.kittytune.ui.youtubeArtworkUpgrades
import okio.Path.Companion.toPath

/** The image rules of the Android application, for Coil 3. */
internal fun artworkLoader(context: Context): ImageLoader = ImageLoader.Builder(PlatformContext.INSTANCE)
    .components { add(ArtworkRules(context)) }
    // By default 15 % of a phone's memory, twice over with the copies on the graphics side. The disk is close.
    .memoryCache { MemoryCache.Builder().maxSizeBytes(40L * 1024 * 1024).build() }
    .diskCache { DiskCache.Builder().directory("${context.cacheDir.path}/image_cache".toPath()).maxSizeBytes(250L * 1024 * 1024).build() }
    .crossfade(true)
    .build()

private class ArtworkRules(private val context: Context) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val given = chain.request.data as? String
        if (given == null || !given.startsWith("http")) return chain.proceed()
        var url: String = given
        if (url.contains("default_avatar")) url = url.replace("t500x500", "large")
        url = url.replace("{size}", "t500x500").replace("{format}", "t500x500")
        val headers = chain.request.httpHeaders.newBuilder()
        // Image servers turn down what does not look like a browser.
        if (chain.request.httpHeaders["User-Agent"].isNullOrBlank()) headers["User-Agent"] = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        if (chain.request.httpHeaders["Referer"].isNullOrBlank()) {
            if (url.contains("sndcdn.com")) headers["Referer"] = "https://soundcloud.com/"
            if (url.contains("scdn.co")) headers["Referer"] = "https://open.spotify.com/"
        }
        val sent = headers.build()
        suspend fun load(address: String) = chain.withRequest(chain.request.newBuilder().data(address).httpHeaders(sent).build()).proceed()
        if (DataSaver.isActive(context)) url = DataSaver.lightArtwork(url) ?: url
        else for (better in youtubeArtworkUpgrades(url, minOf(chain.size.width.pxOrElse { 0 }, chain.size.height.pxOrElse { 0 }))) load(better).let { if (it is SuccessResult) return it }
        val result = load(url)
        if (result is ErrorResult && url.contains("-t500x500.")) load(url.replace("-t500x500.", "-large.")).let { if (it is SuccessResult) return it }
        return result
    }
}
