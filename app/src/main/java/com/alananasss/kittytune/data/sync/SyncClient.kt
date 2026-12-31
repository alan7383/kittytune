package com.alananasss.kittytune.data.sync

import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The calling side of an exchange (issue #33).
 *
 * Whichever device starts it, the exchange is symmetric: send what the peer lacks along with our
 * marks, receive the same in return, merge it. One round trip, so there is no state to get stuck in
 * halfway.
 *
 * Deliberately not routed through [com.alananasss.kittytune.data.network.ProxyManager]: this is a
 * call to a machine on the same network, and sending it through a remote proxy would either fail or
 * hand the listening history to the proxy.
 */
object SyncClient {

    private val gson = Gson()
    private val jsonType = "application/json".toMediaType()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            // Pinned direct. A client with no proxy still consults the JVM's default ProxySelector,
            // which ProxyManager replaces globally with one that proxies every URI including private
            // addresses — so a proxied setup sent LAN sync traffic to a remote proxy that cannot reach
            // it, and the failure looked exactly like the peer not listening (issue #33).
            .proxy(java.net.Proxy.NO_PROXY)
            // Six seconds, not four: a LAN handshake is milliseconds, but a phone's Wi-Fi power-saving
            // can stall the first packet long enough to trip a tight timeout, and a spurious failure here
            // reads as "pairing is broken" (issue #33).
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /** What came of an exchange, in a form the settings screen can show without interpreting. */
    sealed interface Result {
        data class Success(
            val peerName: String,
            val received: Int,
            val sent: Int,
            val receivedPageSize: Int = received,
            /** Done by the other device calling us, so how much moved is not known here. */
            val calledBack: Boolean = false,
        ) : Result

        /** Reached, and it refused us: the secret is wrong, or it was regenerated on that device. */
        data object Unauthorized : Result

        /** @param unreachable nothing answered at all, as opposed to an answer that was an error. */
        data class Failed(val reason: String, val unreachable: Boolean = false) : Result
    }

    suspend fun pair(peer: PairingPayload): Result {
        try { SyncLog.beginPairedSession() } catch (e: Exception) { return Result.Failed("Cannot resume sync: ${e.message}") }
        val wasRunning = SyncService.isRunning
        try {
            // The first exchange needs our callback to give the other device our pairing details.
            SyncService.startForPairing()
            val result = exchangeOrBeCalled(peer)
            if (result is Result.Success) {
                SyncService.isListenerEnabled = true
                SyncScheduler.start()
                if (result.receivedPageSize >= SyncMerge.MAX_EVENTS_PER_EXCHANGE ||
                    result.sent >= SyncMerge.MAX_EVENTS_PER_EXCHANGE) {
                    SyncScheduler.requestCatchUp("initial pairing backlog")
                }
            }
            return result
        } finally {
            SyncService.finishPairing(wasRunning)
        }
    }

    /**
     * Exchanges with the device described by [peer].
     *
     * @return what happened, never a thrown exception: this runs from a button and every failure
     *   here is a normal outcome of two devices being on different networks.
     */
    /**
     * Calls [peer], and at the same time waits to be called by it (see [SyncCallback]): its firewall may refuse
     * our call and let its own out. Whichever happens first is the pairing.
     */
    private suspend fun exchangeOrBeCalled(peer: PairingPayload): Result = coroutineScope {
        val before = SyncPeers.find(peer.deviceId)?.lastSyncedAtMs ?: 0L
        SyncCallback.waitFor(peer)
        try {
            // Outside this scope: a call stuck on a firewall cannot be interrupted, and must not hold the result.
            val direct = CoroutineScope(Dispatchers.IO).async { exchange(peer) }
            val called = async { awaitCall(peer.deviceId, before, CALL_BACK_WAIT_MS) }
            val first = select<Result?> {
                direct.onAwait { it.takeUnless { result -> result is Result.Failed && result.unreachable } }
                called.onAwait { it }
            }
            val result = first ?: called.await() ?: direct.await()
            direct.cancel(); called.cancel()
            result
        } finally {
            SyncCallback.stopWaiting(peer.deviceId)
        }
    }

    /** Waits for [deviceId] to have called us since [before], its last exchange until now. */
    internal suspend fun awaitCall(deviceId: String, before: Long, timeoutMs: Long): Result.Success? =
        withTimeoutOrNull(timeoutMs) {
            while (true) {
                val peer = SyncPeers.find(deviceId)
                if (peer != null && peer.lastSyncedAtMs > before) {
                    return@withTimeoutOrNull Result.Success(peer.label, 0, 0, calledBack = true)
                }
                delay(200)
            }
            @Suppress("UNREACHABLE_CODE") null
        }

    private const val CALL_BACK_WAIT_MS = 15_000L

    suspend fun exchange(rawPeer: PairingPayload): Result = withContext(Dispatchers.IO) {
        if (SyncLog.sessionPaused) return@withContext Result.Failed("Pair this account again to resume synchronization")
        val peer = rawPeer.normalized()
        SyncPlaylists.capture()
        val (marks, events) = try {
            SyncLog.marks() to SyncLog.eventsToSend(SyncLog.peerMarks(peer.deviceId), peer.deviceId, SyncLog.peerRanges(peer.deviceId))
        } catch (failure: IOException) {
            return@withContext Result.Failed(describe(failure, peer))
        }
        val outgoing = SyncExchange(
            deviceId = SyncLog.deviceId,
            deviceName = SyncLog.deviceName,
            marks = marks,
            ranges = SyncLog.ranges(),
            events = events,
            // Only when we are actually reachable. Handing over an address that answers nothing would
            // have the peer retrying it for ever instead of waiting to be called.
            callback = SyncService.selfPairing().takeIf { SyncService.isRunning },
            playback = SyncPlayback.current(),
            relayUrl = ConnectManager.relayUrl.ifBlank { null },
            internetControl = ConnectPlatform.internetControl,
        )

        val candidateHosts = buildList {
            if (peer.host.isNotBlank()) add(peer.host)
            peer.addresses.forEach { if (it.isNotBlank() && it !in this) add(it) }
        }

        var lastFailure: Result.Failed? = null
        for (host in candidateHosts) {
            when (val res = tryExchange(peer, host, peer.port, outgoing)) {
                is Result.Success, Result.Unauthorized -> return@withContext res
                is Result.Failed -> lastFailure = res
            }
        }

        // If direct attempts failed, try discovering the device on the local network via UDP
        if (peer.deviceId.isNotBlank()) {
            val found = runCatching {
                SyncDiscovery.locate(peer.deviceId)
                    .firstOrNull { it.deviceId == peer.deviceId }
            }.getOrNull()
            if (found != null) {
                when (val res = tryExchange(peer, found.host, found.port, outgoing)) {
                    is Result.Success, Result.Unauthorized -> return@withContext res
                    is Result.Failed -> lastFailure = res
                }
            }
        }

        lastFailure ?: Result.Failed(describe(java.net.ConnectException("No answer from ${peer.host}:${peer.port}"), peer), unreachable = true)
    }

    private suspend fun tryExchange(
        peer: PairingPayload,
        targetHost: String,
        targetPort: Int,
        outgoing: SyncExchange,
    ): Result {
        val request = Request.Builder()
            .url("http://$targetHost:$targetPort/sync")
            .header(SyncService.PAIRING_HEADER, "Bearer ${peer.secret}")
            // Never kept open: a device that changed address in between left a dead connection behind, and the
            // next exchange waited out the whole read timeout on it before trying again.
            .header("Connection", "close")
            .post(gson.toJson(outgoing).toByteArray().toRequestBody(jsonType))
            .build()

        val http = ConnectPlatform.lanSocketFactory()?.let { client.newBuilder().socketFactory(it).build() } ?: client
        return try {
            http.newCall(request).execute().use { response ->
                if (response.code == 401) {
                    NetLog.w("sync", "$targetHost refused our pairing secret (HTTP 401)")
                    return Result.Unauthorized
                }
                if (!response.isSuccessful) {
                    return Result.Failed("HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                val reply = runCatching { gson.fromJson(body, SyncExchange::class.java)?.normalized() }.getOrNull()
                    ?: return Result.Failed("malformed reply")

                val applied = SyncApply.mergeAndApply(reply.events)
                SyncPlayback.accept(reply.playback)
                ConnectManager.importRelayUrl(reply.relayUrl)
                ConnectManager.importInternetControl(reply.internetControl)
                // What it reported already accounts for what we just sent, so the next exchange
                // starts from there instead of from the beginning of the log.
                SyncLog.setPeerMarks(reply.deviceId, reply.marks)
                SyncLog.setPeerRanges(reply.deviceId, reply.ranges)

                // The address that just worked, and the secret we used, are now what we know about it.
                SyncPeers.remember(
                    KnownDevice(
                        deviceId = reply.deviceId.ifBlank { peer.deviceId },
                        deviceName = reply.deviceName.ifBlank { peer.deviceName },
                        host = targetHost,
                        port = targetPort,
                        secret = peer.secret,
                        platform = reply.callback?.platform.orEmpty().ifBlank { peer.platform },
                        lastSyncedAtMs = System.currentTimeMillis(),
                    )
                )

                NetLog.i("sync", "Synced with ${reply.deviceName.ifBlank { peer.deviceName }} at $targetHost: ${applied.size} in, ${outgoing.events.size} out")
                Result.Success(
                    peerName = reply.deviceName.ifBlank { peer.deviceName },
                    received = applied.size,
                    sent = outgoing.events.size,
                    receivedPageSize = reply.events.size,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            Result.Failed(describe(t, peer.copy(host = targetHost, port = targetPort)), unreachable = t is IOException)
        }
    }

    /**
     * Exchanges with a device we know, finding it again if it has moved.
     *
     * The saved address goes stale whenever the router hands out a different one, which is the one thing
     * that would otherwise force a second pairing. The device is then found by id — one UDP broadcast,
     * not a sweep of the subnet — and the entry is corrected in place, so the code is never needed again.
     *
     * A refused secret is not retried: that is the device saying no, not a wrong address (issue #33).
     */
    suspend fun exchangeWith(device: KnownDevice): Result {
        // [exchange] looks for the device by id when its saved address does not answer.
        val result = exchange(device.toPairing() ?: return Result.Failed("not dialable"))
        return if (result is Result.Failed && result.unreachable) result.copy(reason = UNREACHABLE) else result
    }

    /** Reason of a [Result.Failed] for a paired device that is nowhere on the network; screens word it. */
    const val UNREACHABLE = "unreachable"

    /**
     * Turns a connection failure into something worth reading.
     *
     * "failed to connect to /192.168.1.121 (port 47653) after 6000ms" is the truth and tells nobody what
     * to do about it. A timeout to an address on the same subnet has two causes and only two: the other
     * device is not accepting connections, or a firewall is dropping the port. Both are one switch away,
     * so the message names them instead of quoting the exception (issue #33).
     */
    private fun describe(t: Throwable, peer: PairingPayload): String {
        // The formatted message says what to do about it; the log says what actually happened. Without
        // this the only evidence of a failed pairing was a sentence with the exception thrown away, which
        // is not enough to tell a firewall from a bug (issue #33).
        NetLog.w("sync", "Exchange with ${peer.deviceName.ifBlank { peer.deviceId.take(8) }} at ${peer.host}:${peer.port} failed", t)
        return describeFor(t, peer)
    }

    private fun describeFor(t: Throwable, peer: PairingPayload): String = when (t) {
        is java.net.SocketTimeoutException, is java.net.ConnectException ->
            "No answer from ${peer.host}:${peer.port}. Check that the other device is running " +
                "KittyTune with connections accepted, and that ports 47653 and 47654 are allowed in your firewall."

        is java.net.UnknownHostException, is java.net.NoRouteToHostException ->
            "${peer.host} is not on this network."

        else -> "${t::class.simpleName}: ${t.message ?: "no detail"}"
    }
}
