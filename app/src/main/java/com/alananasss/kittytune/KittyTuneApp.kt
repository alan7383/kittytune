package com.alananasss.kittytune

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.map.Mapper
import coil.size.pxOrElse
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.youtubeArtworkUpgrades
import com.alananasss.kittytune.utils.Config
import com.alananasss.kittytune.utils.LocaleUtils
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.YouTubeLocale
import kotlinx.coroutines.launch
import java.io.File

class KittyTuneApp : Application(), ImageLoaderFactory {

    // The playback service and Connect session outlive the activity's task.
    private val playbackViewModels = ViewModelStore()
    private val playerDependencies = com.alananasss.kittytune.core.ProcessInitializer()
    internal val playerViewModel: PlayerViewModel
        get() = ViewModelProvider.create(playbackViewModels, ViewModelProvider.AndroidViewModelFactory.getInstance(this))[PlayerViewModel::class]

    internal fun clearPlaybackViewModels() = playbackViewModels.clear()

    /**
     * Initializes the persistence stores required by [PlayerViewModel] once per process.
     * Safe to invoke from [MainActivity] or off the main thread before Connect spins up the renderer.
     */
    internal fun ensurePlayerDependencies() {
        playerDependencies.initialize {
            com.alananasss.kittytune.data.LikeRepository.init(this)
            com.alananasss.kittytune.data.SocialProofRepository.init(this)
            com.alananasss.kittytune.data.DownloadManager.init(this)
            com.alananasss.kittytune.data.HistoryRepository.init(this)
            com.alananasss.kittytune.data.RecognitionHistoryRepository.init(this)
            com.alananasss.kittytune.data.QueueHistoryRepository.init(this)
            com.alananasss.kittytune.data.ListeningStatsRepository.init(this)
            com.alananasss.kittytune.data.AchievementManager.init(this)
            com.alananasss.kittytune.data.RepostRepository.init(this)
        }
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(LocaleUtils.updateBaseContextLocale(com.alananasss.kittytune.data.alarm.BeforeUnlock.storage(base)))
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Only there to ring an alarm on a phone nobody has unlocked yet: nothing else can run.
        if (com.alananasss.kittytune.data.alarm.BeforeUnlock.isThisProcess) {
            LocaleUtils.applyAppLanguage(this)
            com.alananasss.kittytune.data.alarm.AlarmCenter.init(this)
            return
        }
        com.alananasss.kittytune.audio.haptics.HapticUtil.initialize(this)
        com.alananasss.kittytune.utils.AppLogManager.init(this)
        LocaleUtils.applyAppLanguage(this)
        Config.init(applicationContext)

        try {
            app.rive.runtime.kotlin.core.Rive.init(this)
        } catch (_: Throwable) {}

        val activeLocale = LocaleUtils.getLocale(this)
        YouTube.locale = YouTubeLocale(
            gl = activeLocale.country.ifBlank { "US" },
            hl = activeLocale.language.ifBlank { "en" }
        )

        com.alananasss.kittytune.data.network.ProxyManager.init(this)
        com.alananasss.kittytune.data.ytmusic.YtmSession.init(this)
        com.alananasss.kittytune.data.SessionManager.start(this)

        // In-app DPI bypass (zapret): no folder, no VPN, no proxy. Installs the fragmenting
        // socket factories and restores the bypass domain list into the dynamic policy.
        com.alananasss.kittytune.data.zapret.ZapretManager.init(this)
        coil.Coil.setImageLoader(this)
        com.zionhuang.innertube.YouTube.okHttpClient =
            com.alananasss.kittytune.data.network.ProxyManager.getOkHttpClient(this)
        com.zionhuang.innertube.YouTube.socketFactory =
            com.alananasss.kittytune.data.zapret.ZapretManager.bypassSocketFactory()
        // Recognition (Shazam) and KuGou lyrics run on their own Ktor engines in library
        // modules: same dynamic factory, set once, follows toggles without rebuilds.
        com.metrolist.shazamkit.Shazam.socketFactory =
            com.alananasss.kittytune.data.zapret.ZapretManager.bypassSocketFactory()
        com.zionhuang.kugou.KuGou.socketFactory =
            com.alananasss.kittytune.data.zapret.ZapretManager.bypassSocketFactory()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                com.alananasss.kittytune.data.zapret.ZapretManager.autoConfigureOnce(this@KittyTuneApp)
            } catch (_: Throwable) {}
        }

        // Paired once, in step from then on. Costs nothing until something is paired: no port is opened
        // and no timer runs on an install that has never paired (issue #33).
        if (!com.alananasss.kittytune.data.sync.SyncPeers.isEmpty()) {
            com.alananasss.kittytune.data.sync.SyncScheduler.start()
            // The half that used to be missing. Without a listener here the computer could never start an
            // exchange, so its "sync now" button could not fetch anything and sync looked one-way — which
            // it was.
            com.alananasss.kittytune.data.sync.SyncService.startIfWanted()
        }
        com.alananasss.kittytune.data.alarm.AlarmCenter.init(this)
        com.alananasss.kittytune.data.notifications.ReleaseCheckJob.arrange(this)
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            ensurePlayerDependencies()
            com.alananasss.kittytune.data.AutoDownloadLibrary.start()
        }
        com.alananasss.kittytune.ui.widget.PetWidget.observeConnectIfPresent(this)
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            com.alananasss.kittytune.ui.common.LauncherShortcuts.publish(this@KittyTuneApp)
        }
        // The journal can recover listens even with the other device disconnected or unpaired.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching { com.alananasss.kittytune.data.sync.SyncApply.reconcile() }
                .onFailure { android.util.Log.e("SyncApply", "Could not recover listening statistics", it) }
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { com.alananasss.kittytune.data.network.ProxyManager.getOkHttpClient(this) }
            .components {
                // A track with no cover is given a picsum address by the models, which drew a random photo from
                // the web. It shows the app's own picture for a missing cover instead.
                add(Mapper<String, Int> { data, _ ->
                    if (data.startsWith("https://picsum.photos")) R.drawable.missing_artwork else null
                })
                add(Mapper<String, File> { data, _ ->
                    if (data.startsWith("/") && !data.startsWith("http")) File(data) else null
                })
                // Animated image support (animated playlist covers etc.). Decoders sniff
                // the actual bytes, so a GIF stored with a .jpg extension still animates.
                // ImageDecoderDecoder (API 28+) covers animated GIF/WebP/AVIF via the
                // platform AnimatedImageDrawable; GifDecoder is the software fallback
                // for API 26-27 (app minSdk).
                if (Build.VERSION.SDK_INT >= 28) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                // Data saver & CDN header support: ensures browser User-Agent / Referer
                // so CDNs (SoundCloud CloudFront, Google, picsum) do not block requests.
                add(object : coil.intercept.Interceptor {
                    override suspend fun intercept(chain: coil.intercept.Interceptor.Chain): coil.request.ImageResult {
                        var req = chain.request
                        var urlStr = (req.data as? String)?.takeIf { it.startsWith("http") }
                        if (urlStr != null) {
                            var modifiedUrl = urlStr
                            if (modifiedUrl.contains("default_avatar") && modifiedUrl.contains("t500x500")) {
                                modifiedUrl = modifiedUrl.replace("t500x500", "large")
                            }
                            if (modifiedUrl.contains("{size}")) {
                                modifiedUrl = modifiedUrl.replace("{size}", "t500x500")
                            }
                            if (modifiedUrl.contains("{format}")) {
                                modifiedUrl = modifiedUrl.replace("{format}", "t500x500")
                            }

                            val headersBuilder = req.headers.newBuilder()
                            var headersChanged = false
                            if (req.headers["User-Agent"].isNullOrBlank()) {
                                headersBuilder.set("User-Agent", "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
                                headersChanged = true
                            }
                            if (modifiedUrl.contains("sndcdn.com") && req.headers["Referer"].isNullOrBlank()) {
                                headersBuilder.set("Referer", "https://soundcloud.com/")
                                headersChanged = true
                            }
                            if (modifiedUrl.contains("scdn.co") && req.headers["Referer"].isNullOrBlank()) {
                                headersBuilder.set("Referer", "https://open.spotify.com/")
                                headersChanged = true
                            }
                            if (headersChanged || modifiedUrl != urlStr) {
                                req = req.newBuilder()
                                    .headers(headersBuilder.build())
                                    .data(modifiedUrl)
                                    .build()
                                urlStr = modifiedUrl
                            }
                        }

                        if (com.alananasss.kittytune.data.DataSaver.isActive(this@KittyTuneApp)) {
                            val data = req.data
                            if (data is String) {
                                val light = com.alananasss.kittytune.data.DataSaver.lightArtwork(data)
                                if (light != null && light != data) {
                                    req = req.newBuilder().data(light).build()
                                }
                            }
                        } else if (urlStr != null) {
                            val displayPixels = minOf(
                                chain.size.width.pxOrElse { 0 },
                                chain.size.height.pxOrElse { 0 }
                            )
                            for (url in youtubeArtworkUpgrades(urlStr, displayPixels)) {
                                val upgraded = chain.proceed(req.newBuilder().data(url).build())
                                if (upgraded is coil.request.SuccessResult) return upgraded
                            }
                        }

                        val result = chain.proceed(req)
                        if (result is coil.request.ErrorResult && urlStr != null && urlStr.contains("-t500x500.")) {
                            val fallbackUrl = urlStr.replace("-t500x500.", "-large.")
                            val fallbackReq = req.newBuilder().data(fallbackUrl).build()
                            val fallbackResult = chain.proceed(fallbackReq)
                            if (fallbackResult is coil.request.SuccessResult) {
                                return fallbackResult
                            }
                        }
                        return result
                    }
                })
            }
            .diskCache {
                coil.disk.DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(250L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .allowRgb565(true)
            .crossfade(true)
            .build()
    }

    companion object {
        lateinit var instance: KittyTuneApp
            private set
    }
}
