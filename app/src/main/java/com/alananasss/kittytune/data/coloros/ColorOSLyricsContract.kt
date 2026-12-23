package com.alananasss.kittytune.data.coloros

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock

/**
 * Public integration constants for ColorOS Live Lyrics Bridge (v5.1+).
 *
 * Strictly uses Bridge's documented public metadata, manifest, and PlaybackState contracts.
 */
object ColorOSLyricsContract {
    /** MediaMetadata key carrying the JSON lyric payload consumed by ColorOS SystemUI and Bridge. */
    const val METADATA_KEY_LYRIC_INFO = "lyricInfo"

    /** OPlus SystemUI native lyric-support gate flag (must be String "1"). */
    const val METADATA_KEY_OPLUS_MEDIA_CONFIG = "oplus.media.config"
    const val OPLUS_MEDIA_CONFIG_ENABLED = "1"

    /** Application manifest meta-data opt-in for OPlus media history / blacklist bypass. */
    const val MANIFEST_METADATA_OPLUS_MEDIA_HISTORY =
        "io.github.andrealtb.lockscreenlyrics.OPLUS_MEDIA_HISTORY"

    /** Public lock-screen translation toggle CustomAction intercepted by Bridge in SystemUI. */
    const val ACTION_TOGGLE_TRANSLATION =
        "io.github.andrealtb.lockscreenlyrics.action.TOGGLE_TRANSLATION"

    /** Bridge companion / LSPosed module package name. */
    const val BRIDGE_PACKAGE = "io.github.andrealtb.lockscreenlyrics"

    /** Player identity fields inside lyricInfo JSON. */
    const val PROVIDER_ID = "com.alananasss.kittytune"
    const val SOURCE_ID = "com.alananasss.kittytune-v5"

    /** Maximum TTML document size emitted inside lyricInfo (Bridge cap is 512 KiB). */
    const val MAX_TTML_CHARS = 160_000

    /** Hard UTF-8 byte ceiling for the entire lyricInfo JSON to protect Android Binder transactions. */
    const val MAX_PAYLOAD_UTF8_BYTES = 256 * 1024

    private const val INSTALL_CHECK_CACHE_TTL_MS = 15_000L

    @Volatile
    private var cachedBridgeInstalled: Boolean? = null

    @Volatile
    private var cachedBridgeCheckElapsedMs: Long = 0L

    /**
     * Checks whether ColorOS Live Lyrics Bridge is installed on the device.
     * Result is cached briefly to avoid repeated PackageManager IPC on frequent state refreshes.
     */
    fun isBridgeInstalled(context: Context): Boolean {
        val now = SystemClock.elapsedRealtime()
        val cached = cachedBridgeInstalled
        if (cached != null && now - cachedBridgeCheckElapsedMs < INSTALL_CHECK_CACHE_TTL_MS) {
            return cached
        }
        val installed = try {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(BRIDGE_PACKAGE, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(BRIDGE_PACKAGE, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Throwable) {
            false
        }
        cachedBridgeInstalled = installed
        cachedBridgeCheckElapsedMs = now
        return installed
    }

    internal fun invalidateInstallCache() {
        cachedBridgeInstalled = null
        cachedBridgeCheckElapsedMs = 0L
    }
}
