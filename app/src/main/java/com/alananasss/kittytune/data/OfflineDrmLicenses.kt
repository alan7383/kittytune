package com.alananasss.kittytune.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DrmInitData
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionEventListener
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.OfflineLicenseHelper
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.ExoCacheManager
import com.alananasss.kittytune.utils.Config
import com.alananasss.kittytune.utils.NetworkUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** An HLS download as stored in `LocalTrack.localAudioPath`: `exo_cache://<track>::<manifest>::<license>`. */
internal data class HlsDownload(val trackId: Long?, val url: String, val license: String?) {

    /**
     * Whether [license] can name a stored Widevine license. Downloads made while the license server
     * was refusing used to keep the streaming token (a JWT) in its place, which opens nothing.
     */
    val hasStoredLicense: Boolean get() = license != null && '.' !in license

    val isEncrypted: Boolean get() = license != null

    fun toPath(): String = "$SCHEME${trackId ?: ""}::$url::${license.orEmpty()}"

    companion object {
        const val SCHEME = "exo_cache://"

        fun parse(path: String?): HlsDownload? {
            if (path == null || !path.startsWith(SCHEME)) return null
            val parts = path.removePrefix(SCHEME).split("::", limit = 3)
            val url = parts.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: return null
            return HlsDownload(parts[0].toLongOrNull(), url, parts.getOrNull(2)?.takeIf { it.isNotEmpty() })
        }
    }
}

/**
 * Keeps downloaded Widevine tracks playable.
 *
 * A persistable license has an end date. The official app stores it, renews a week ahead, and renews
 * at playback when that was missed. Without this a download plays until its license runs out and never
 * again. Renewal is a normal license request: SoundCloud decides, with the account's current rights.
 */
@OptIn(UnstableApi::class)
internal object OfflineDrmLicenses {
    private const val TAG = "OfflineDrmLicenses"
    private const val PREFS = "offline_drm_licenses"
    private const val KEY_LAST_SWEEP = "last_sweep"
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val RENEWAL_WINDOW_MS = 7 * DAY_MS
    private const val MAX_CONSECUTIVE_FAILURES = 10
    private const val BATCH_SIZE = 75
    private const val BATCH_PAUSE_MS = 5 * 60 * 1000L
    private const val PLAYBACK_RENEWAL_TIMEOUT_MS = 10_000L
    private const val NEVER = Long.MAX_VALUE

    internal enum class State { VALID, EXPIRING, EXPIRED }

    private class License(val keySetId: String, val expiresAt: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val renewal = Mutex()
    private val sweeping = AtomicBoolean(false)

    /** Licenses the player could not use, whatever their end date says. */
    private val refusedLicenses: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Downloads to leave alone until the app restarts: the track is streamed instead. */
    private val unplayable: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    private val renewedTracks: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    internal fun stateOf(expiresAt: Long, now: Long): State = when {
        expiresAt <= now -> State.EXPIRED
        expiresAt - now <= RENEWAL_WINDOW_MS -> State.EXPIRING
        else -> State.VALID
    }

    /** End date from the seconds MediaDrm says are left; negative when the license sets no limit. */
    internal fun expiryFrom(remainingSec: Long, now: Long): Long =
        if (remainingSec < 0 || remainingSec >= (NEVER - now) / 1000) NEVER else now + remainingSec * 1000

    /**
     * What to play for the download at [path], with a license that works, or null when the download
     * cannot be played right now and the track has to be streamed. With [waitForRenewal] off, an
     * expired license is renewed in the background: for callers holding the main thread.
     */
    suspend fun resolve(
        context: Context,
        path: String?,
        waitForRenewal: Boolean = true,
    ): HlsDownload? = withContext(Dispatchers.IO) {
        val download = HlsDownload.parse(path) ?: return@withContext null
        val trackId = download.trackId
        if (trackId != null && trackId in unplayable) return@withContext null
        if (!isManifestStored(context, download.url)) {
            Log.w(TAG, "Download of $trackId has no manifest in the cache, streaming it")
            return@withContext null
        }
        if (!download.isEncrypted) return@withContext download

        when (licenseState(context, download)) {
            State.VALID -> download
            State.EXPIRING -> {
                scope.launch { attemptRenewal(context, download) }
                download
            }
            State.EXPIRED -> {
                if (!NetworkUtils.isInternetAvailable(context)) return@withContext null
                // MediaDrm calls cannot be interrupted: past the delay the track is streamed, and the
                // renewal finishes on its own for the next time.
                val renewal = scope.async { attemptRenewal(context, download) }
                if (waitForRenewal) withTimeoutOrNull(PLAYBACK_RENEWAL_TIMEOUT_MS) { renewal.await() } else null
            }
        }
    }

    /**
     * Remembers that the player failed on this track, so that the next attempt does something else. True when the
     * download itself is given up: the track is streamed, and has to be downloaded again.
     */
    suspend fun onPlaybackError(context: Context, trackId: Long, isDrmError: Boolean) = withContext(Dispatchers.IO) {
        val path = AppDatabase.getDatabase(context).downloadDao().getTrack(trackId)?.localAudioPath
        val download = HlsDownload.parse(path) ?: return@withContext false
        val license = download.license
        // One renewal per license is worth trying. If the new one fails too, the license was not the problem.
        val alreadyRenewed = trackId in renewedTracks
        // Nor is it when this device cannot play the rendition: another one has to be downloaded.
        val unplayableRendition = ProtectedRenditions.isBest(download.url) && !ProtectedRenditions.canPlayBest(context)
        if (isDrmError && license != null && !alreadyRenewed && !unplayableRendition) {
            refusedLicenses.add(license)
            false
        } else {
            unplayable.add(trackId)
            true
        }
    }

    fun onDownloaded(trackId: Long) {
        unplayable.remove(trackId)
        renewedTracks.remove(trackId)
    }

    /**
     * Asks for a persistable license covering the stream at [manifestUrl] and returns the key set id
     * to store with the download.
     */
    fun acquire(
        context: Context,
        manifestUrl: String,
        dataSource: DataSource.Factory,
        authorization: DrmAuthorization,
    ): String {
        val initData = readInitData(manifestUrl, dataSource)
            ?: throw IOException("No Widevine data in the manifest")
        val license = withHelper(SoundCloudDrmCallback(isOffline = true) { authorization }) { helper ->
            val keySetId = helper.downloadLicense(Format.Builder().setDrmInitData(initData).build())
            License(Base64.encodeToString(keySetId, Base64.NO_WRAP), expiryOf(helper, keySetId))
        }
        rememberExpiry(context, license)
        return license.keySetId
    }

    /** Daily pass over every download, so that licenses are renewed before they are needed offline. */
    fun scheduleSweep(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong(KEY_LAST_SWEEP, 0L) in 0 until DAY_MS) return
        scope.launch {
            if (!NetworkUtils.hasValidatedInternet(app) || !sweeping.compareAndSet(false, true)) return@launch
            try {
                if (sweep(app)) prefs.edit().putLong(KEY_LAST_SWEEP, System.currentTimeMillis()).apply()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.w(TAG, "License sweep failed: ${e.message}")
            } finally {
                sweeping.set(false)
            }
        }
    }

    /** False when it stopped early because the server asked to slow down or kept failing. */
    private suspend fun sweep(context: Context): Boolean {
        var failures = 0
        var requests = 0
        for (path in AppDatabase.getDatabase(context).downloadDao().hlsPaths()) {
            val download = HlsDownload.parse(path)?.takeIf { it.isEncrypted } ?: continue
            if (licenseState(context, download) == State.VALID) continue
            // Same pace as the official app, which spares the license server a burst.
            if (requests > 0 && requests % BATCH_SIZE == 0) delay(BATCH_PAUSE_MS)
            requests++
            try {
                renew(context, download)
                failures = 0
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.w(TAG, "Could not renew the license of ${download.trackId}: ${e.message}")
                if (refusal(e)?.httpCode == 429 || ++failures >= MAX_CONSECUTIVE_FAILURES) return false
            }
        }
        return true
    }

    private suspend fun attemptRenewal(context: Context, download: HlsDownload): HlsDownload? = try {
        renew(context, download)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        Log.w(TAG, "Could not renew the license of ${download.trackId}: ${e.message}")
        null
    }

    private suspend fun renew(context: Context, download: HlsDownload): HlsDownload = renewal.withLock {
        val trackId = download.trackId ?: throw IOException("Download without a track id")
        val dao = AppDatabase.getDatabase(context).downloadDao()
        // Another caller may have renewed it while this one waited.
        val stored = HlsDownload.parse(dao.getTrack(trackId)?.localAudioPath)
            ?: throw IOException("Download removed")
        if (stored.license != download.license && licenseState(context, stored) == State.VALID) return@withLock stored

        // The key ids come from the stored manifest: the license has to open the audio on this device.
        val storedManifest = CacheDataSource.Factory().setCache(ExoCacheManager.getDownloadCache(context))
            .setCacheWriteDataSinkFactory(null)
            .setUpstreamDataSourceFactory(DefaultHttpDataSource.Factory().setUserAgent(Config.USER_AGENT))

        var lastError: Exception? = null
        for (authorization in StreamResolver.offlineLicenseAuthorizations(context, trackId, stored.url)) {
            try {
                val renewed = stored.copy(license = acquire(context, stored.url, storedManifest, authorization))
                val current = dao.getTrack(trackId)
                if (current != null && current.localAudioPath == stored.toPath()) {
                    dao.updateTrack(current.copy(localAudioPath = renewed.toPath()))
                }
                renewedTracks.add(trackId)
                Log.d(TAG, "License of $trackId renewed")
                return@withLock renewed
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                lastError = e
                if (refusal(e)?.httpCode == 429) break
            }
        }
        throw lastError ?: IOException("SoundCloud offers no protected stream for this track")
    }

    private fun licenseState(context: Context, download: HlsDownload): State {
        val license = download.license
        if (license == null || !download.hasStoredLicense || license in refusedLicenses) return State.EXPIRED
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        prefs.getLong(license, -1L).takeIf { it >= 0 }?.let { return stateOf(it, now) }

        // Downloaded before end dates were stored: MediaDrm knows.
        return try {
            val keySetId = Base64.decode(license, Base64.NO_WRAP)
            val callback = SoundCloudDrmCallback(isOffline = true) { null }
            val known = License(license, withHelper(callback) { expiryOf(it, keySetId) })
            rememberExpiry(context, known)
            stateOf(known.expiresAt, now)
        } catch (e: Exception) {
            // Typically a license MediaDrm no longer has (restored backup, reset of the DRM storage).
            Log.w(TAG, "License of ${download.trackId} is not usable: ${e.message}")
            State.EXPIRED
        }
    }

    private fun expiryOf(helper: OfflineLicenseHelper, keySetId: ByteArray): Long =
        expiryFrom(helper.getLicenseDurationRemainingSec(keySetId).first, System.currentTimeMillis())

    private fun rememberExpiry(context: Context, license: License) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(license.keySetId, license.expiresAt).apply()
        refusedLicenses.remove(license.keySetId)
    }

    private fun isManifestStored(context: Context, url: String): Boolean =
        ExoCacheManager.getDownloadCache(context).isCached(url, 0L, 1L)

    private fun <T> withHelper(callback: SoundCloudDrmCallback, block: (OfflineLicenseHelper) -> T): T {
        val manager = DefaultDrmSessionManager.Builder()
            .setUuidAndExoMediaDrmProvider(C.WIDEVINE_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
            .build(callback)
        val helper = OfflineLicenseHelper(manager, DrmSessionEventListener.EventDispatcher())
        return try {
            block(helper)
        } finally {
            helper.release()
        }
    }

    private fun readInitData(manifestUrl: String, dataSource: DataSource.Factory): DrmInitData? {
        fun load(uri: Uri) = DataSourceInputStream(dataSource.createDataSource(), DataSpec(uri))
            .use { HlsPlaylistParser().parse(uri, it) }

        val uri = Uri.parse(manifestUrl)
        val playlist = when (val root = load(uri)) {
            is HlsMultivariantPlaylist -> root.variants.firstOrNull()?.url?.let(::load)
            else -> root
        } as? HlsMediaPlaylist
        return playlist?.segments?.firstNotNullOfOrNull { it.drmInitData }
    }

    private fun refusal(error: Throwable): LicenseRefusedException? =
        generateSequence(error) { it.cause }.take(8).filterIsInstance<LicenseRefusedException>().firstOrNull()
}
