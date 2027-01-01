package com.alananasss.kittytune

import android.app.Application
import com.alananasss.kittytune.utils.Config
import com.alananasss.kittytune.utils.LocaleUtils
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.YouTubeLocale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The process-wide object the shared code reaches for when it has no context at hand. */
class KittyTuneApp private constructor() : Application() {
    private val playerDependencies = com.alananasss.kittytune.core.ProcessInitializer()
    /** One player for every screen, made after what it reads is ready. */
    internal val playerViewModel by lazy { ensurePlayerDependencies(); com.alananasss.kittytune.ui.player.PlayerViewModel(this) }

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

    private var started = false

    /** What the Android application does before its first screen. */
    fun start() {
        if (started) return
        started = true
        calmCollector()
        android.Manifest.refresh()
        com.alananasss.kittytune.utils.AppLogManager.init(this)
        androidx.activity.result.contract.Folders.reopen()
        com.alananasss.kittytune.audio.haptics.HapticUtil.initialize(this)
        LocaleUtils.applyAppLanguage(this)
        Config.init(applicationContext)
        val locale = LocaleUtils.getLocale(this)
        YouTube.locale = YouTubeLocale(gl = locale.country.ifBlank { "US" }, hl = locale.language.ifBlank { "en" })
        com.alananasss.kittytune.data.network.ProxyManager.init(this)
        com.alananasss.kittytune.data.SessionManager.start(this)
        com.alananasss.kittytune.data.zapret.ZapretManager.init(this)
        CoroutineScope(Dispatchers.Default).launch { runCatching { com.alananasss.kittytune.data.zapret.ZapretManager.autoConfigureOnce(this@KittyTuneApp) } }
        coil3.SingletonImageLoader.setSafe { artworkLoader(this) }
        YouTube.okHttpClient = com.alananasss.kittytune.data.network.ProxyManager.getOkHttpClient(this)
        if (!com.alananasss.kittytune.data.sync.SyncPeers.isEmpty()) {
            com.alananasss.kittytune.data.sync.SyncScheduler.start()
            com.alananasss.kittytune.data.sync.SyncService.startIfWanted()
        }
        com.alananasss.kittytune.data.PlaybackService.start(this)
        com.alananasss.kittytune.data.LikeRepository.preload(applicationContext)
        CoroutineScope(Dispatchers.Default).launch {
            ensurePlayerDependencies()
            com.alananasss.kittytune.data.AutoDownloadLibrary.start()
        }
        CoroutineScope(Dispatchers.Default).launch {
            runCatching { com.alananasss.kittytune.data.sync.SyncApply.reconcile() }
                .onFailure { android.util.Log.e("SyncApply", "Could not recover listening statistics", it) }
        }
    }

    /**
     * Kotlin's collector starts from a heap of a few megabytes and holds every thread, the screen's included, when songs are
     * decoded faster than it cleans up. Here it runs less often, and what it missed waits for its next turn.
     */
    @OptIn(kotlin.native.runtime.NativeRuntimeApi::class)
    private fun calmCollector() {
        kotlin.native.runtime.GC.minHeapBytes = 40L * 1024 * 1024
        kotlin.native.runtime.GC.pauseOnTargetHeapOverflow = false
        // Pictures live outside the heap and are only let go by a collection, which the heap alone does not ask for.
        fun tidy(name: String?) = platform.Foundation.NSNotificationCenter.defaultCenter.addObserverForName(name, null, null) {
            coil3.SingletonImageLoader.get(coil3.PlatformContext.INSTANCE).memoryCache?.clear()
            CoroutineScope(Dispatchers.Default).launch { kotlin.native.runtime.GC.collect() }
        }
        tidy(platform.UIKit.UIApplicationDidEnterBackgroundNotification); tidy(platform.UIKit.UIApplicationDidReceiveMemoryWarningNotification)
    }

    companion object { val instance: KittyTuneApp by lazy { KittyTuneApp() } }
}
