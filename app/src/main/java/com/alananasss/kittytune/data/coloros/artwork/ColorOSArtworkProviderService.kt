package com.alananasss.kittytune.data.coloros.artwork

import com.alananasss.kittytune.data.coloros.ColorOSIntegration
import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.os.SystemClock
import io.github.andrealtb.artwork.contract.IArtworkCallback
import io.github.andrealtb.artwork.contract.IArtworkProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Production Dynamic Artwork Provider implementing ColorOS Live Lyrics Bridge's public
 * `artwork-contract` v1.1 (`io.github.andrealtb.artwork.action.BIND_PROVIDER`).
 *
 * Serves verified, cached square MP4 motion artwork backed by KittyTune's TIDAL and Apple Music
 * motion artwork providers. Never returns `localTestOnly=true`, never logs queries/URLs, and
 * verifies Binder caller identity on every transaction.
 */
class ColorOSArtworkProviderService : Service() {

    private val leases = ColorOSArtworkLeaseTable<Request>()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val reaper: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "coloros-artwork-reaper").apply { isDaemon = true }
    }
    private lateinit var cache: ColorOSArtworkCache
    private lateinit var fetcher: ColorOSArtworkMediaFetcher

    private val binder = object : IArtworkProvider.Stub() {
        override fun getCapabilities(): Bundle {
            ColorOSArtworkCallerPolicy.requireAllowed(this@ColorOSArtworkProviderService)
            return ColorOSArtworkContract.BundleCodec.capabilities(localTestOnly = false)
        }

        override fun resolve(requestId: String?, queryBundle: Bundle?, callback: IArtworkCallback?) {
            val uid = ColorOSArtworkCallerPolicy.requireAllowed(this@ColorOSArtworkProviderService)
            val safeId = ColorOSArtworkContract.opaqueId(requestId)
            if (callback == null) return

            if (!ColorOSIntegration.servesArtwork(this@ColorOSArtworkProviderService)) {
                reply(
                    callback,
                    safeId,
                    ColorOSArtworkContract.ArtworkResult.failure(
                        ColorOSArtworkContract.ArtworkResult.Status.NO_MOTION,
                        "disabled",
                    ),
                )
                return
            }

            val query = try {
                ColorOSArtworkContract.BundleCodec.decodeQuery(queryBundle)
            } catch (_: RuntimeException) {
                reply(
                    callback,
                    safeId,
                    ColorOSArtworkContract.ArtworkResult.failure(
                        ColorOSArtworkContract.ArtworkResult.Status.UNSUPPORTED,
                        "invalid_query",
                    ),
                )
                return
            }

            val request = Request(uid = uid, id = safeId, callback = callback, query = query)
            if (!leases.add(uid, safeId, request, request.createdAtMs, ColorOSArtworkContract.LEASE_MS)) {
                reply(
                    callback,
                    safeId,
                    ColorOSArtworkContract.ArtworkResult.retryLater(1_000L, "request_budget"),
                )
                return
            }

            try {
                callback.asBinder().linkToDeath(request.deathRecipient, 0)
                if (!isCurrent(request)) {
                    dispose(request)
                    return
                }
                request.job = serviceScope.launch {
                    resolveAsync(request)
                }
            } catch (_: RemoteException) {
                remove(request)
                reply(
                    callback,
                    safeId,
                    ColorOSArtworkContract.ArtworkResult.failure(
                        ColorOSArtworkContract.ArtworkResult.Status.ERROR,
                        "client_unavailable",
                    ),
                )
            }
        }

        override fun cancel(requestId: String?) {
            val uid = ColorOSArtworkCallerPolicy.requireAllowed(this@ColorOSArtworkProviderService)
            val safeId = ColorOSArtworkContract.opaqueId(requestId)
            val request = leases.remove(uid, safeId)
            if (request != null) {
                dispose(request)
            }
        }

        override fun openAsset(requestId: String?, assetId: String?): ParcelFileDescriptor? {
            val uid = ColorOSArtworkCallerPolicy.requireAllowed(this@ColorOSArtworkProviderService)
            val safeId = ColorOSArtworkContract.opaqueId(requestId)
            val safeAssetId = ColorOSArtworkContract.opaqueId(assetId)
            val request = leases.get(uid, safeId, SystemClock.elapsedRealtime()) ?: return null

            synchronized(request) {
                if (!isCurrent(request) ||
                    request.asset == null ||
                    request.opened ||
                    request.asset?.assetId != safeAssetId ||
                    request.fileId.isEmpty()
                ) {
                    return null
                }
                return try {
                    val fd = ParcelFileDescriptor.open(
                        cache.fileFor(request.fileId),
                        ParcelFileDescriptor.MODE_READ_ONLY,
                    )
                    request.opened = true
                    fd
                } catch (_: Exception) {
                    null
                }
            }
        }

        override fun releaseAsset(requestId: String?, assetId: String?) {
            val uid = ColorOSArtworkCallerPolicy.requireAllowed(this@ColorOSArtworkProviderService)
            val safeId = ColorOSArtworkContract.opaqueId(requestId)
            val safeAssetId = ColorOSArtworkContract.opaqueId(assetId)
            val request = leases.get(uid, safeId, SystemClock.elapsedRealtime()) ?: return
            synchronized(request) {
                if (request.asset?.assetId == safeAssetId) {
                    remove(request)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        cache = ColorOSArtworkCache(this)
        fetcher = ColorOSArtworkMediaFetcher(this, cache)
        reaper.scheduleWithFixedDelay(
            {
                for (expired in leases.reap(SystemClock.elapsedRealtime())) {
                    dispose(expired)
                }
                cache.cleanup()
            },
            5L,
            5L,
            TimeUnit.SECONDS,
        )
    }

    override fun onBind(intent: Intent?): IBinder? {
        return if (intent != null && intent.action == ColorOSArtworkContract.ACTION_BIND) {
            binder
        } else {
            null
        }
    }

    override fun onDestroy() {
        reaper.shutdownNow()
        serviceScope.cancel()
        for (request in leases.clear()) {
            dispose(request)
        }
        cache.cleanup()
        super.onDestroy()
    }

    private suspend fun resolveAsync(request: Request) {
        try {
            val outcome = fetcher.fetch(request.query) {
                request.cancelled.get() || !isCurrent(request)
            }
            when (outcome) {
                is ColorOSArtworkMediaFetcher.FetchOutcome.Ready -> {
                    synchronized(request) {
                        if (request.cancelled.get() || !isCurrent(request)) {
                            cache.unpin(outcome.fileId)
                            return
                        }
                        val remainingMs = request.createdAtMs + ColorOSArtworkContract.LEASE_MS -
                            SystemClock.elapsedRealtime()
                        if (remainingMs <= 0L) {
                            cache.unpin(outcome.fileId)
                            remove(request)
                            return
                        }
                        val asset = outcome.asset.copy(
                            validForMs = remainingMs.coerceIn(1L, ColorOSArtworkContract.LEASE_MS),
                        )
                        request.fileId = outcome.fileId
                        request.asset = asset
                        reply(
                            request.callback,
                            request.id,
                            ColorOSArtworkContract.ArtworkResult.ready(asset, outcome.reason),
                        )
                    }
                }

                is ColorOSArtworkMediaFetcher.FetchOutcome.Failure -> {
                    val result = if (outcome.status == ColorOSArtworkContract.ArtworkResult.Status.RETRY_LATER) {
                        ColorOSArtworkContract.ArtworkResult.retryLater(
                            outcome.retryAfterMs.coerceAtLeast(1_000L),
                            outcome.reason,
                        )
                    } else {
                        ColorOSArtworkContract.ArtworkResult.failure(outcome.status, outcome.reason)
                    }
                    if (isCurrent(request)) {
                        reply(request.callback, request.id, result)
                    }
                    remove(request)
                }
            }
        } catch (_: kotlinx.coroutines.CancellationException) {
            remove(request)
        } catch (_: Exception) {
            if (isCurrent(request)) {
                reply(
                    request.callback,
                    request.id,
                    ColorOSArtworkContract.ArtworkResult.failure(
                        ColorOSArtworkContract.ArtworkResult.Status.ERROR,
                        "resolve_failed",
                    ),
                )
            }
            remove(request)
        }
    }

    private fun isCurrent(request: Request): Boolean =
        leases.get(request.uid, request.id, SystemClock.elapsedRealtime()) === request

    private fun remove(request: Request) {
        if (leases.removeIfSame(request.uid, request.id, request)) {
            dispose(request)
        }
    }

    private fun dispose(request: Request) {
        request.cancelled.set(true)
        synchronized(request) {
            request.job?.cancel()
            request.job = null
            try {
                request.callback.asBinder().unlinkToDeath(request.deathRecipient, 0)
            } catch (_: NoSuchElementException) {
            }
            if (request.fileId.isNotEmpty()) {
                cache.unpin(request.fileId)
                request.fileId = ""
            }
        }
    }

    private fun reply(
        callback: IArtworkCallback,
        requestId: String,
        result: ColorOSArtworkContract.ArtworkResult,
    ) {
        try {
            callback.onResult(requestId, ColorOSArtworkContract.BundleCodec.encodeResult(result))
        } catch (_: RemoteException) {
        } catch (_: RuntimeException) {
        }
    }

    private inner class Request(
        val uid: Int,
        val id: String,
        val callback: IArtworkCallback,
        val query: ColorOSArtworkContract.ArtworkQuery,
    ) {
        val createdAtMs: Long = SystemClock.elapsedRealtime()
        val cancelled = AtomicBoolean(false)
        val deathRecipient = IBinder.DeathRecipient { remove(this) }
        var job: Job? = null
        var fileId: String = ""
        var asset: ColorOSArtworkContract.ArtworkAsset? = null
        var opened: Boolean = false
    }
}
