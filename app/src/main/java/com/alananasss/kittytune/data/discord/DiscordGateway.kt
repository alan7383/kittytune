package com.alananasss.kittytune.data.discord

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * The connection that carries the presence to Discord. It opens with the first presence, and as long as one is
 * wanted it comes back by itself after a cut and shows that presence again.
 *
 * Protocol: https://discord.com/developers/docs/events/gateway
 */
internal class DiscordGateway(
    private val token: String,
    private val client: OkHttpClient,
    private val url: String = "wss://gateway.discord.gg",
    private val retryDelaysMs: List<Long> = listOf(1_000, 2_000, 5_000, 15_000, 30_000, 60_000),
    private val newSessionDelayMs: LongRange = 1_000L..5_000L,
) {
    private sealed interface State {
        data object Offline : State
        data class Ready(val socket: WebSocket) : State

        /** Discord does not accept the account's token; trying again would change nothing. */
        data object Refused : State
    }

    private sealed interface Event {
        data class Message(val text: String) : Event

        /** [code] is null when the connection was lost rather than closed. */
        data class Closed(val code: Int?) : Event
    }

    private class Session(val id: String, val url: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val state = MutableStateFlow<State>(State.Offline)
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private val lock = Any()
    private var connection: Job? = null
    private var wanted: JsonObject? = null
    private var shown: Pair<WebSocket, JsonObject>? = null

    // Only touched by the connection's own coroutine, apart from the heartbeat reading the number.
    private var session: Session? = null
    @Volatile private var sequence: Int? = null

    /** Shows [presence], waiting for the connection if needed. False when Discord refuses the account. */
    suspend fun show(presence: JsonObject): Boolean {
        synchronized(lock) {
            if (!scope.isActive || state.value == State.Refused) return false
            wanted = presence
            if (connection == null) connection = scope.launch { stayConnected() } else wake.trySend(Unit)
        }
        return when (val now = state.first { it != State.Offline }) {
            is State.Ready -> sendWanted(now.socket)
            else -> false
        }
    }

    /** Takes the presence away. A connection that drops afterwards is left closed. */
    fun clear() {
        synchronized(lock) {
            wanted = null
            shown = null
            (state.value as? State.Ready)?.socket?.sendOp(OP_PRESENCE, discordPresence(null))
        }
    }

    fun close() {
        scope.cancel()
    }

    private fun sendWanted(socket: WebSocket): Boolean = synchronized(lock) {
        val presence = wanted ?: return true
        val current = shown
        if (current != null && current.first === socket && current.second === presence) return true
        socket.sendOp(OP_PRESENCE, presence).also { if (it) shown = socket to presence }
    }

    private suspend fun stayConnected() {
        var failures = 0
        while (true) {
            wake.tryReceive()
            val wasReady = connectOnce() ?: return
            failures = if (wasReady) 0 else failures + 1
            synchronized(lock) {
                if (wanted == null) {
                    connection = null
                    return
                }
            }
            // A new presence is a good moment to try again without waiting any longer.
            withTimeoutOrNull(retryDelaysMs[failures.coerceAtMost(retryDelaysMs.lastIndex)]) { wake.receive() }
        }
    }

    /** One connection, from opening to end. Whether it worked, or null when Discord refused the account. */
    private suspend fun connectOnce(): Boolean? {
        val events = Channel<Event>(Channel.UNLIMITED)
        val resuming = session
        val request = Request.Builder().url("${resuming?.url ?: url}/?v=10&encoding=json").build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) { events.trySend(Event.Message(text)) }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { events.trySend(Event.Closed(code)) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { events.trySend(Event.Closed(null)) }
        })
        var heartbeat: Job? = null
        var ready = false
        var answered = true
        var end: Event.Closed? = null
        try {
            while (end == null) {
                val event = if (ready) events.receive() else withTimeoutOrNull(READY_TIMEOUT_MS) { events.receive() }
                val message = when (event) {
                    is Event.Message -> runCatching { Json.parseToJsonElement(event.text) as JsonObject }.getOrNull() ?: continue
                    is Event.Closed -> { end = event; continue }
                    null -> { end = Event.Closed(null); continue }
                }
                val data = message["d"]
                message["s"].primitive()?.intOrNull?.let { sequence = it }
                when (message["op"].primitive()?.intOrNull) {
                    OP_HELLO -> {
                        val interval = data.field("heartbeat_interval")?.longOrNull?.coerceAtLeast(1) ?: 41_250L
                        heartbeat?.cancel()
                        answered = true
                        heartbeat = scope.launch {
                            delay((interval * Math.random()).toLong())
                            while (isActive) {
                                if (!answered) {
                                    // Nothing comes back any more: the connection is dead without saying so.
                                    events.trySend(Event.Closed(null))
                                    return@launch
                                }
                                answered = false
                                socket.beat()
                                delay(interval)
                            }
                        }
                        if (resuming != null) socket.resume(resuming) else socket.identify()
                    }
                    OP_HEARTBEAT -> socket.beat()
                    OP_HEARTBEAT_ACK -> answered = true
                    OP_RECONNECT -> end = Event.Closed(CLOSE_TO_RESUME)
                    OP_INVALID_SESSION -> if ((data as? JsonPrimitive)?.booleanOrNull == true) {
                        end = Event.Closed(CLOSE_TO_RESUME)
                    } else {
                        forgetSession()
                        delay(newSessionDelayMs.random())
                        socket.identify()
                    }
                    OP_DISPATCH -> {
                        val type = message["t"].primitive()?.contentOrNull
                        if (type == "READY") {
                            val id = data.field("session_id")?.contentOrNull
                            val resumeUrl = data.field("resume_gateway_url")?.contentOrNull
                            session = if (id != null && resumeUrl != null) Session(id, resumeUrl.trimEnd('/')) else null
                        }
                        if (type == "READY" || type == "RESUMED") {
                            ready = true
                            state.value = State.Ready(socket)
                            sendWanted(socket)
                        }
                    }
                }
            }
        } finally {
            heartbeat?.cancel()
            state.value = if (end?.code in REFUSED_CODES) State.Refused else State.Offline
            when {
                // Closed on purpose: a normal close takes the presence away at once.
                !scope.isActive -> socket.close(1000, null)
                end?.code == null -> socket.cancel()
                else -> socket.close(CLOSE_TO_RESUME, null)
            }
        }
        val code = end.code
        Log.i(TAG, "Connection ended with code $code")
        if (code in REFUSED_CODES) return null
        if (!ready || code in NEW_SESSION_CODES) forgetSession()
        return ready
    }

    private fun forgetSession() {
        session = null
        sequence = null
    }

    private fun WebSocket.identify() = sendOp(OP_IDENTIFY, buildJsonObject {
        put("token", token)
        put("capabilities", 65)
        put("compress", false)
        put("large_threshold", 100)
        putJsonObject("properties") {
            put("os", "Windows")
            put("browser", "Discord Client")
            put("device", "KittyTune")
        }
    })

    private fun WebSocket.resume(session: Session) = sendOp(OP_RESUME, buildJsonObject {
        put("token", token)
        put("session_id", session.id)
        put("seq", sequence)
    })

    private fun WebSocket.beat() = sendOp(OP_HEARTBEAT, JsonPrimitive(sequence))

    private fun WebSocket.sendOp(op: Int, data: JsonElement): Boolean = send(buildJsonObject {
        put("op", op)
        put("d", data)
    }.toString())

    private fun JsonElement?.primitive() = this as? JsonPrimitive

    private fun JsonElement?.field(name: String) = (this as? JsonObject)?.get(name).primitive()

    private companion object {
        const val TAG = "DiscordGateway"
        const val READY_TIMEOUT_MS = 20_000L

        const val OP_DISPATCH = 0
        const val OP_HEARTBEAT = 1
        const val OP_IDENTIFY = 2
        const val OP_PRESENCE = 3
        const val OP_RESUME = 6
        const val OP_RECONNECT = 7
        const val OP_INVALID_SESSION = 9
        const val OP_HELLO = 10
        const val OP_HEARTBEAT_ACK = 11

        /** Closing with 1000 or 1001 would end the session; any other code lets it be picked up again. */
        const val CLOSE_TO_RESUME = 4000

        /** Wrong token, or a connection Discord will never accept as it is. */
        val REFUSED_CODES = setOf(4004, 4010, 4011, 4012, 4013, 4014)
        val NEW_SESSION_CODES = setOf(1000, 1001, 4003, 4005, 4007, 4009)
    }
}

/** What the gateway is told to show; no [activity] shows nothing. */
internal fun discordPresence(activity: JsonObject?): JsonObject = buildJsonObject {
    put("since", JsonNull)
    put("activities", buildJsonArray { activity?.let { add(it) } })
    put("status", "online")
    put("afk", activity != null)
}
