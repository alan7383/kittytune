package com.alananasss.kittytune.data.sync

import com.google.gson.JsonParser
import org.java_websocket.WebSocket
import org.java_websocket.drafts.Draft_6455
import org.java_websocket.extensions.DefaultExtension
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.WebSocketServer
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * The phone's end of Connect on the LAN, the same protocol the desktop serves.
 *
 * The phone used to only dial the computer. When the computer's firewall dropped incoming connections
 * (Windows does on a "Public" network, and some security suites always do), pairing still worked one way
 * but Connect never did, and both devices showed each other offline. Now the computer dials the phone as
 * well, and whichever direction the network allows carries the link.
 *
 * Only paired devices can join: the join must name a paired device and prove the shared token, and every
 * frame after that is encrypted with the pair's key, LAN or not. Up only while the app is in use.
 */
object ConnectLanServer {
    private var server: WebSocketServer? = null
    private val links = ConcurrentHashMap<WebSocket, ConnectManager.Link>()

    /**
     * Where a closed or failed socket's link is detached.
     *
     * Java-WebSocket calls onClose and onError while holding that socket's lock, and detaching takes
     * [ConnectManager]'s. The main thread takes them the other way round — [ConnectManager] first, then a
     * socket's to close it — so detaching right there could leave each waiting on the other for ever.
     */
    private val detacher = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "connect-lan-detach").apply { isDaemon = true }
    }

    private fun detachLater(conn: WebSocket) {
        val link = links.remove(conn) ?: return
        detacher.execute { link.detach() }
    }

    @Synchronized fun start(bindAddress: InetSocketAddress = InetSocketAddress(ConnectLanPort)) {
        if (server != null) return
        server = object : WebSocketServer(bindAddress, 2,
            listOf(Draft_6455(listOf(DefaultExtension()), ConnectWire.MAX_BYTES))) {
            override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
                if (handshake.resourceDescriptor != "/v1/connect" || connections.size > 16) conn.close(1008, "Unavailable")
            }
            override fun onMessage(conn: WebSocket, message: String) {
                val link = links[conn]
                if (link != null) { link.receive(message); return }
                val peer = runCatching {
                    require(message.length < 1024)
                    val join = JsonParser.parseString(message).asJsonObject
                    require(join["type"].asString == "join")
                    val device = requireNotNull(SyncPeers.find(join["device"].asString))
                    val credentials = ConnectManager.credentials(device)
                    require(join["room"].asString == credentials.room)
                    require(MessageDigest.isEqual(join["token"].asString.toByteArray(), credentials.token.toByteArray()))
                    device
                }.getOrNull()
                if (peer == null || !SyncPlayback.enabled || !SyncService.isListenerEnabled) {
                    NetLog.w("connect", "Refused a LAN join from ${conn.remoteSocketAddress?.address?.hostAddress}")
                    conn.close(1008, "Unauthorized"); return
                }
                conn.send("{\"type\":\"ready\"}")
                val attached = ConnectManager.attach(peer, "LAN", { conn.send(it); true }, dialer = peer.deviceId) { conn.close(1000, "idle") }
                if (attached == null) conn.close(1000, "duplicate") else links[conn] = attached
            }
            override fun onClose(conn: WebSocket, code: Int, reason: String, remote: Boolean) = detachLater(conn)
            override fun onError(conn: WebSocket?, ex: Exception) {
                if (conn != null) detachLater(conn)
                // A null connection is the server itself: the port could not be bound.
                else { NetLog.w("connect", "LAN server on port $ConnectLanPort failed", ex); stopQuietly() }
            }
            override fun onStart() { NetLog.i("connect", "LAN server listening on port $ConnectLanPort") }
        }.apply { isReuseAddr = true; connectionLostTimeout = 60; start() }
    }

    private fun stopQuietly() = Thread { stop() }.start()

    @Synchronized fun stop() {
        val running = server ?: return
        server = null
        try { running.stop(500) } catch (_: Throwable) {}
        links.values.forEach { it.detach() }; links.clear()
    }
}
