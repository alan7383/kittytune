package com.alananasss.kittytune.data.discord

import com.alananasss.kittytune.data.DiscordRPC
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.SocketFactory

/**
 * Against Discord itself. Only runs when started by hand with an account's token in DISCORD_TOKEN, and with
 * --no-configuration-cache: Gradle would otherwise keep the token of an earlier run.
 */
class DiscordLiveCheck {
    @Test fun check() = runBlocking(Dispatchers.IO) {
        val token = System.getenv("DISCORD_TOKEN").orEmpty()
        assumeTrue(token.isNotBlank())
        val out = File(checkNotNull(System.getenv("DISCORD_REPORT")))
        fun say(name: String, ok: Boolean?) = out.appendText("${if (ok == true) "OK    " else "ECHEC "} $name\n")

        val sockets = CopyOnWriteArrayList<Socket>()
        val plain = OkHttpClient()
        val tracked = OkHttpClient.Builder().socketFactory(object : SocketFactory() {
            override fun createSocket() = Socket().also { sockets += it }
            override fun createSocket(h: String?, p: Int) = Socket(h, p)
            override fun createSocket(h: String?, p: Int, l: InetAddress?, lp: Int) = Socket(h, p, l, lp)
            override fun createSocket(h: InetAddress?, p: Int) = Socket(h, p)
            override fun createSocket(h: InetAddress?, p: Int, l: InetAddress?, lp: Int) = Socket(h, p, l, lp)
        }).build()
        val covers = DiscordCovers(token, plain)
        val rpc = DiscordRPC(token, plain, DiscordGateway(token, tracked), covers)
        val cover = "https://i1.sndcdn.com/artworks-000174030886-rc9ae3-t500x500.jpg"
        fun song(name: String) = DiscordPresenceActivity(
            name = "KittyTune", details = name, state = "Test", artworkUrl = cover,
            startMs = System.currentTimeMillis(), endMs = System.currentTimeMillis() + 180_000,
        )
        try {
            val named = covers.nameOf(cover, DiscordRPC.APPLICATION_ID)
            say("Discord accepte la pochette", named?.startsWith("mp:external/"))
            val code = named?.let { name ->
                val url = "https://media.discordapp.net/" + name.removePrefix("mp:")
                plain.newCall(Request.Builder().url(url).build()).execute().use { it.code }
            }
            say("la pochette se charge chez Discord (HTTP $code)", code == 200)
            val shown = withTimeoutOrNull(15_000) { rpc.updatePresence(song("Essai 1 : connexion")) }
            say("connexion et statut envoyé", shown)
            if (shown != true) return@runBlocking
            delay(20_000)
            val before = sockets.size
            sockets.forEach { runCatching { it.close() } }
            delay(10_000)
            say("reconnexion toute seule après une coupure", sockets.size > before)
            say("nouveau morceau après la coupure", withTimeoutOrNull(15_000) { rpc.updatePresence(song("Essai 2 : apres la coupure")) })
            // Longer than one heartbeat, so a connection Discord does not like would have ended.
            val open = sockets.size
            delay(50_000)
            say("connexion stable 50 secondes", sockets.size == open)
            rpc.clearActivity()
            delay(1_000)
        } finally {
            rpc.closeRPC()
            delay(500)
        }
    }
}
