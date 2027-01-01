package com.alananasss.kittytune.data.sync

import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface

/**
 * Finding a paired device on whatever network it is on now (issue #33).
 *
 * This replaces sweeping the local `/24` — 254 TCP connections, several seconds, and wrong the moment
 * the network is not a `/24` or the peer is on a different subnet. A device that has moved is now found
 * by asking the network out loud: one UDP broadcast, and the device that recognises its own id answers
 * with where it is. It takes about as long as a single ping.
 *
 * That is what makes "paired once" true rather than aspirational. The address in a pairing code is
 * correct for as long as the router feels like it; the device id is forever. Everything else in sync
 * keys on the id, and this is the piece that turns an id back into an address.
 *
 * ## What is on the wire, and what is not
 *
 * A query names the device it wants. A device answers only when the name is its own, so a stranger
 * sweeping the network learns nothing it did not already know — it has to guess a UUID to get a reply
 * at all. The one exception is pairing: while [isAdvertising] is on, because a pairing screen is open,
 * a wildcard query is answered so a phone can find a computer it has never met. That window is short
 * and deliberate.
 *
 * No secret is ever broadcast. An answer says "device X is at this address"; reaching it still needs
 * the pairing secret, and [SyncService] refuses anything without it.
 */
object SyncDiscovery {

    private val gson = Gson()

    /** Next to [SyncService.DEFAULT_PORT], and fixed for the same reason: it has to be guessable. */
    const val DISCOVERY_PORT = 47654

    private const val QUERY = "kt-sync-query"
    private const val ANSWER = "kt-sync-here"

    /** Answered by any device, so a pairing screen can be found without knowing its id yet. */
    private const val WILDCARD = "*"

    /** Followed by the asker's id: "who has scanned my code and cannot reach me?" See [SyncCallback]. */
    private const val WAITING_FOR = "waiting-for:"

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var responder: Job? = null
    private var socket: DatagramSocket? = null

    /**
     * Whether to answer wildcard queries.
     *
     * On only while a pairing screen is open. Off the rest of the time, so this device does not announce
     * itself to every network it joins.
     */
    @Volatile
    var isAdvertising: Boolean = false

    /** A query, and an answer. Same envelope both ways so one parse handles either. */
    private data class Beacon(
        val kt: String,
        val want: String? = null,
        val deviceId: String? = null,
        val deviceName: String? = null,
        val port: Int? = null,
        val platform: String? = null,
        /** Only in the answer to [WAITING_FOR]: see [SyncCallback]. */
        val sealed: String? = null,
    )

    /** Where a device was found. */
    data class Found(
        val deviceId: String,
        val deviceName: String,
        val host: String,
        val port: Int,
        val platform: String,
    )

    /**
     * Starts answering queries. Idempotent, and a port that cannot be bound is not fatal — this device
     * simply will not be findable, and a saved address may still reach it.
     */
    @Synchronized
    internal fun startResponder() {
        if (responder != null) return
        // SyncService calls this from its listener startup coroutine on Dispatchers.IO.
        val bound = runCatching { DatagramSocket(null) }.getOrNull() ?: return
        val configured = runCatching {
            bound.reuseAddress = true
            bound.broadcast = true
            bound.bind(InetSocketAddress(DISCOVERY_PORT))
        }
        if (configured.isFailure) {
            bound.close()
            return
        }
        socket = bound
        responder = scope.launch {
            val buffer = ByteArray(2048)
            while (!bound.isClosed) {
                val packet = DatagramPacket(buffer, buffer.size)
                val received = runCatching { bound.receive(packet); true }.getOrDefault(false)
                if (!received) break
                try { answer(bound, packet) } catch (_: Throwable) {}
            }
        }
    }

    @Synchronized
    fun stopResponder() {
        try { socket?.close() } catch (_: Throwable) {}
        socket = null
        responder?.cancel()
        responder = null
    }

    private fun answer(bound: DatagramSocket, packet: DatagramPacket) {
        val text = String(packet.data, packet.offset, packet.length)
        val beacon = runCatching { gson.fromJson(text, Beacon::class.java) }.getOrNull() ?: return
        if (beacon.kt != QUERY) return

        val want = beacon.want.orEmpty()
        val mine = SyncLog.deviceId
        val sealed = if (want.startsWith(WAITING_FOR)) SyncCallback.answerFor(want.removePrefix(WAITING_FOR)) else null
        val shouldAnswer = want == mine || (want == WILDCARD && isAdvertising) || sealed != null
        if (!shouldAnswer) return

        val reply = gson.toJson(
            Beacon(
                kt = ANSWER,
                deviceId = mine,
                deviceName = SyncLog.deviceName,
                port = SyncService.port,
                platform = PLATFORM,
                sealed = sealed,
            )
        ).toByteArray()

        // Straight back to whoever asked, not broadcast: only the asker needs it.
        bound.send(DatagramPacket(reply, reply.size, packet.address, packet.port))
    }

    /**
     * Asks the network where [deviceId] is.
     *
     * @param deviceId the device to look for, or null to find anything with a pairing screen open.
     * @param timeoutMs how long to wait for answers. A LAN round trip is single-digit milliseconds; the
     *   rest of the budget is for a phone whose Wi-Fi radio was asleep.
     * @return every device that answered, which for a specific id is at most one.
     */
    suspend fun locate(deviceId: String?, timeoutMs: Int = 1_800): List<Found> {
        val found = LinkedHashMap<String, Found>()
        ask(deviceId ?: WILDCARD, timeoutMs, sweepAtOnce = false) { beacon, host ->
            val id = beacon.deviceId?.takeIf { it.isNotBlank() } ?: return@ask false
            if (id == SyncLog.deviceId || (deviceId != null && id != deviceId)) return@ask false
            found[id] = Found(
                deviceId = id,
                deviceName = beacon.deviceName.orEmpty(),
                host = host,
                port = beacon.port?.takeIf { it in 1..65535 } ?: SyncService.DEFAULT_PORT,
                platform = beacon.platform.orEmpty(),
            )
            deviceId != null
        }
        return found.values.toList()
    }

    /** The devices that scanned this one's code and are waiting to be called, ready to be paired with. */
    internal suspend fun waitingForUs(timeoutMs: Int = 1_800): List<PairingPayload> {
        val found = LinkedHashMap<String, PairingPayload>()
        ask(WAITING_FOR + SyncLog.deviceId, timeoutMs, sweepAtOnce = true) { beacon, host ->
            val peer = beacon.sealed?.let { SyncCallback.open(it, SyncLog.deviceId, SyncService.pairingSecret) }
            if (peer != null && peer.deviceId != SyncLog.deviceId) {
                found[peer.deviceId] = peer.copy(host = host, addresses = listOf(peer.host) + peer.addresses)
            }
            peer != null
        }
        return found.values.toList()
    }

    /**
     * Sends one question and hands each answer to [accept], with the address it came from rather than one it
     * claims: a device reporting a stale interface would otherwise send us somewhere that does not answer.
     *
     * Broadcast first. When that stays silent, every address of the local network is asked by name: a stateful
     * firewall on this machine drops the answer to a broadcast, because the kernel cannot tell what it answers,
     * while the answer to a question sent straight to a device comes through. Without it a Linux computer behind
     * ufw or firewalld lost its phone the day the router gave it another address, and only pairing again helped.
     * Phones also filter broadcasts out to save power, which this gets past too.
     *
     * @param accept returns true once there is nothing more to wait for.
     */
    private suspend fun ask(want: String, timeoutMs: Int, sweepAtOnce: Boolean, accept: (Beacon, String) -> Boolean) =
        withContext(Dispatchers.IO) {
            val query = gson.toJson(Beacon(kt = QUERY, want = want)).toByteArray()
            runCatching {
                // An ephemeral socket, not the responder's: replies come back to the port the query
                // left from, and mixing the two would have the responder consuming its own answers.
                DatagramSocket().use { asking ->
                    asking.broadcast = true
                    asking.soTimeout = 100
                    fun send(target: InetAddress) =
                        runCatching { asking.send(DatagramPacket(query, query.size, target, DISCOVERY_PORT)) }

                    broadcastAddresses().forEach(::send)

                    val startedAt = System.nanoTime()
                    fun elapsedMs() = (System.nanoTime() - startedAt) / 1_000_000
                    var sweep: Job? = null
                    val buffer = ByteArray(4096)
                    while (elapsedMs() < timeoutMs) {
                        if (sweep == null && (sweepAtOnce || elapsedMs() >= BROADCAST_ONLY_MS)) {
                            // Beside the reading: a send can wait for the addresses nobody holds to time out.
                            sweep = scope.launch {
                                for (target in neighbours()) if (asking.isClosed) break else send(target)
                            }
                        }
                        val packet = DatagramPacket(buffer, buffer.size)
                        if (!runCatching { asking.receive(packet); true }.getOrDefault(false)) continue
                        val text = String(packet.data, packet.offset, packet.length)
                        val beacon = runCatching { gson.fromJson(text, Beacon::class.java) }.getOrNull() ?: continue
                        if (beacon.kt != ANSWER) continue
                        val host = packet.address.hostAddress ?: continue
                        if (accept(beacon, host)) break
                    }
                }
            }
            Unit
        }

    /** How long a broadcast gets to be answered before every address is asked. */
    private const val BROADCAST_ONLY_MS = 300L

    private fun neighbours(): List<InetAddress> = runCatching {
        NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { it.isUp && !it.isLoopback && !SyncService.isVirtual(it) }
            .flatMap { it.interfaceAddresses.asSequence() }
            .filter { it.address is java.net.Inet4Address && !it.address.isLinkLocalAddress }
            .flatMap { neighboursOf(it.address, it.networkPrefixLength.toInt()) }
            .distinct().toList()
    }.getOrDefault(emptyList())

    /**
     * The other addresses of [address]'s network, those of its own /24 first. A network larger than a /22 is not
     * swept whole: only that /24 is.
     */
    internal fun neighboursOf(address: InetAddress, prefix: Int): List<InetAddress> {
        if (prefix !in 1..30) return emptyList()
        val self = address.address.fold(0) { all, byte -> (all shl 8) or (byte.toInt() and 255) }
        val bits = 32 - (if (prefix < 22) 24 else prefix)
        val network = (self shr bits) shl bits
        return (1 until (1 shl bits) - 1).map { network + it }.filter { it != self }
            .sortedBy { if (it shr 8 == self shr 8) 0 else 1 }
            .map { ip -> InetAddress.getByAddress(ByteArray(4) { (ip shr (24 - 8 * it)).toByte() }) }
    }

    /**
     * Everywhere a query should go.
     *
     * `255.255.255.255` alone is not enough: some stacks and some access points drop it, while a
     * subnet-directed broadcast gets through. Sending to both costs two datagrams.
     */
    private fun broadcastAddresses(): List<InetAddress> {
        val addresses = mutableListOf<InetAddress>()
        try { addresses.add(InetAddress.getByName("255.255.255.255")) } catch (_: Throwable) {}
        try {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses.asSequence() }
                .mapNotNull { it.broadcast }
                .forEach { addresses.add(it) }
        } catch (_: Throwable) {}
        return addresses.distinct()
    }

    private const val PLATFORM = SyncService.PLATFORM
}
