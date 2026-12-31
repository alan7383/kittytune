package com.alananasss.kittytune.data.discord

import com.alananasss.kittytune.data.DiscordRPC
import com.alananasss.kittytune.data.discordActivityJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Talks to a stand-in for Discord over real sockets. */
class DiscordConnectionTest {
    private val server = MockWebServer()
    private val client = OkHttpClient()
    private val received = LinkedBlockingQueue<JsonObject>()
    private val closed = LinkedBlockingQueue<Int>()
    private lateinit var gateway: DiscordGateway

    @Before fun start() {
        server.start()
        gateway = DiscordGateway("token", client, url(), listOf(20, 50), 10L..20L)
    }

    @After fun stop() {
        gateway.close()
        client.dispatcher.executorService.shutdownNow()
        server.close()
    }

    private fun url() = server.url("/").toString().trimEnd('/')

    /** The next connection: says hello, then answers each message with [answer]. */
    private fun connection(interval: Long = 60_000, answer: (WebSocket, Int, JsonObject) -> Unit) {
        server.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""{"op":10,"s":null,"d":{"heartbeat_interval":$interval}}""")
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = Json.parseToJsonElement(text).jsonObject
                val op = message.getValue("op").jsonPrimitive.content.toInt()
                if (op != 1) received += message
                answer(webSocket, op, message)
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                closed += code
                webSocket.close(code, null)
            }
        }).build())
    }

    private val ready get() = """{"op":0,"s":7,"t":"READY","d":{"session_id":"abc","resume_gateway_url":"${url()}"}}"""

    private fun accept(socket: WebSocket, op: Int) {
        if (op == 1) socket.send("""{"op":11}""")
        if (op == 2) socket.send(ready)
    }

    private fun song(name: String) = discordPresence(discordActivityJson(
        DiscordPresenceActivity(name = name, details = "Song", state = "Artist", buttons = listOf("Listen" to "https://soundcloud.com/a/b")), "mp:x",
    ))

    private fun show(name: String) = runBlocking(Dispatchers.IO) { withTimeout(5_000) { gateway.show(song(name)) } }

    private fun next() = checkNotNull(received.poll(5, TimeUnit.SECONDS)) { "Discord received nothing" }
    private val JsonObject.op get() = getValue("op").jsonPrimitive.content.toInt()
    private val JsonObject.data get() = getValue("d").jsonObject
    private val JsonObject.name get() = data.getValue("activities").jsonArray.single().jsonObject.getValue("name").jsonPrimitive.content

    @Test fun theFirstPresenceOpensTheConnection() {
        connection { socket, op, _ -> accept(socket, op) }
        assertTrue(show("one"))
        assertEquals("/?v=10&encoding=json", server.takeRequest().target)
        next().let { assertEquals(2, it.op); assertEquals("token", it.data.getValue("token").jsonPrimitive.content) }
        val activity = next().also { assertEquals(3, it.op) }.data.getValue("activities").jsonArray.single().jsonObject
        assertEquals(
            Json.parseToJsonElement("""{"application_id":"${DiscordRPC.APPLICATION_ID}","type":2,"name":"one","details":"Song","state":"Artist","status_display_type":0,
                "assets":{"large_image":"mp:x","large_text":"KittyTune"},"buttons":["Listen"],"metadata":{"button_urls":["https://soundcloud.com/a/b"]}}"""),
            activity,
        )
        assertTrue(show("two"))
        assertEquals("two", next().name)
        assertEquals(1, server.requestCount)
    }

    @Test fun aCutResumesAndShowsThePresenceAgain() {
        var first: WebSocket? = null
        connection { socket, op, _ -> first = socket; accept(socket, op) }
        connection { socket, op, _ -> if (op == 6) socket.send("""{"op":0,"s":8,"t":"RESUMED","d":{}}""") }
        assertTrue(show("one"))
        next(); next()
        first!!.close(4000, null)
        val resume = next()
        assertEquals(6, resume.op)
        assertEquals("abc", resume.data.getValue("session_id").jsonPrimitive.content)
        assertEquals("7", resume.data.getValue("seq").jsonPrimitive.content)
        assertEquals("one", next().name)
    }

    @Test fun aLostSessionStartsAgain() {
        connection { socket, op, _ -> accept(socket, op) ; if (op == 3) socket.close(4009, null) }
        var tries = 0
        connection { socket, op, _ -> if (op == 2 && tries++ == 0) socket.send("""{"op":9,"d":false}""") else accept(socket, op) }
        assertTrue(show("one"))
        assertEquals(listOf(2, 3, 2, 2, 3), List(5) { next().op })
    }

    @Test fun aSilentConnectionIsReplaced() {
        connection(interval = 100) { socket, op, _ -> if (op == 2) socket.send(ready) }
        connection { socket, op, _ -> if (op == 6) socket.send("""{"op":0,"s":8,"t":"RESUMED","d":{}}""") }
        assertTrue(show("one"))
        assertEquals(listOf(2, 3, 6, 3), List(4) { next().op })
    }

    @Test fun aRefusedAccountIsNotTriedAgain() {
        connection { socket, op, _ -> if (op == 2) socket.close(4004, "Authentication failed") }
        assertFalse(show("one"))
        assertFalse(show("two"))
        Thread.sleep(300)
        assertEquals(1, server.requestCount)
    }

    @Test fun aPresenceTakenAwayDoesNotComeBack() {
        var socket: WebSocket? = null
        connection { ws, op, _ -> socket = ws; accept(ws, op) }
        assertTrue(show("one"))
        next(); next()
        gateway.clear()
        assertTrue(next().data.getValue("activities").jsonArray.isEmpty())
        socket!!.close(4000, null)
        Thread.sleep(300)
        assertEquals(1, server.requestCount)
        connection { ws, op, _ -> if (op == 6) ws.send("""{"op":0,"s":8,"t":"RESUMED","d":{}}""") else accept(ws, op) }
        assertTrue(show("two"))
    }

    @Test fun signingOutClosesTheConnection() {
        connection { socket, op, _ -> accept(socket, op) }
        assertTrue(show("one"))
        gateway.close()
        assertEquals(1000, closed.poll(5, TimeUnit.SECONDS))
        assertFalse(show("two"))
    }

    @Test fun withoutANetworkItKeepsTheLatestPresenceForLater() {
        repeat(2) { server.enqueue(MockResponse.Builder().code(503).build()) }
        connection { socket, op, _ -> accept(socket, op) }
        assertNull(runBlocking { withTimeoutOrNull(1) { gateway.show(song("one")) } })
        assertEquals(2, next().op)
        assertEquals("one", next().name)
    }

    @Test fun discordTakesACoverOnceAndAFailureIsTriedAgain(): Unit = runBlocking {
        val cover = "https://i1.sndcdn.com/artworks-x-t500x500.jpg"
        val covers = DiscordCovers("token", client, url())
        server.enqueue(MockResponse.Builder().code(500).build())
        server.enqueue(MockResponse.Builder().body("""[{"url":"$cover","external_asset_path":"external/abc/x.jpg"}]""").build())
        assertNull(covers.nameOf(cover, "42"))
        repeat(3) { assertEquals("mp:external/abc/x.jpg", covers.nameOf(cover, "42")) }
        assertEquals(2, server.requestCount)
        server.takeRequest()
        val request = server.takeRequest()
        assertEquals("POST /applications/42/external-assets", "${request.method} ${request.target}")
        assertEquals("token", request.headers["Authorization"])
        assertEquals("""{"urls":["$cover"]}""", request.body?.utf8())
    }
}
