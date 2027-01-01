package com.alananasss.kittytune.data.discord

import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetSocketAddress

/** The cover shown on Discord has to be one Discord can load from the web. */
class DiscordArtworkTest {
    private val live = "https://i1.sndcdn.com/artworks-new-t500x500.jpg"
    private val dead = mutableSetOf<String>()
    private var unreachable = false
    private var onSoundCloud: Track? = track("https://i1.sndcdn.com/artworks-new-large.jpg")
    private var savedUrl: String? = null
    private var asked = 0

    private val artwork = DiscordArtwork(
        loads = { url -> if (unreachable) null else url !in dead },
        current = { asked++; onSoundCloud },
        saved = { savedUrl },
    )

    private fun track(cover: String?, source: String? = "soundcloud", sharing: String? = null, avatar: String? = null) = Track(
        id = 7, title = "Song", artworkUrl = cover, durationMs = 1_000, user = User(1, "Artist", avatar), source = source, sharing = sharing,
    )

    private fun shown(track: Track) = runBlocking { artwork.resolve(track) }

    @Test fun aDownloadedSongShowsItsCoverFromTheWeb() {
        for (file in listOf("/home/me/art_7.jpg", "C:\\Users\\me\\art_7.jpg", "file:///data/art_7.jpg", "")) assertEquals(live, shown(track(file)))
    }

    @Test fun aReplacedCoverIsLookedUpAgain() {
        dead += listOf("https://i1.sndcdn.com/artworks-old-t500x500.jpg", "https://i1.sndcdn.com/artworks-old-large.jpg")
        assertEquals(live, shown(track("https://i1.sndcdn.com/artworks-old-large.jpg")))
    }

    @Test fun aGoodCoverIsUsedAsItIsAndRemembered() {
        val song = track("https://i1.sndcdn.com/artworks-large-x-large.jpg")
        repeat(3) { assertEquals("https://i1.sndcdn.com/artworks-large-x-t500x500.jpg", shown(song)) }
        assertEquals(0, asked)
    }

    @Test fun aSongOfAnotherServiceUsesTheAddressSavedWithIt() {
        savedUrl = "https://i.ytimg.com/vi/abc/maxresdefault.jpg"
        dead += savedUrl!!
        assertEquals("https://i.ytimg.com/vi/abc/hqdefault.jpg", shown(track("/home/me/art_7.jpg", source = "youtube")))
        assertEquals(0, asked)
    }

    @Test fun aPrivateTrackNeverShowsItsCover() {
        assertNull(shown(track("https://i1.sndcdn.com/artworks-x-large.jpg", sharing = "private")))
        // The downloaded copy does not know; SoundCloud does.
        onSoundCloud = track("https://i1.sndcdn.com/artworks-x-large.jpg", sharing = "private")
        assertNull(shown(track("/home/me/art_7.jpg")))
    }

    @Test fun withoutACoverTheArtistIsShown() {
        onSoundCloud = null
        assertEquals("https://i1.sndcdn.com/avatars-a-t500x500.jpg", shown(track(null, avatar = "https://i1.sndcdn.com/avatars-a-large.jpg")))
        assertNull(shown(track(null, avatar = "https://a1.sndcdn.com/images/default_avatar_large.png")))
    }

    @Test fun theCoverComesBackOnceSoundCloudAnswers() {
        val answer = onSoundCloud
        val song = track("/home/me/art_7.jpg", avatar = "https://i1.sndcdn.com/avatars-a-large.jpg")
        onSoundCloud = null
        assertEquals("https://i1.sndcdn.com/avatars-a-t500x500.jpg", shown(song))
        onSoundCloud = answer
        assertEquals(live, shown(song))
    }

    @Test fun anAddressDiscordWouldRefuseIsNotUsed() {
        onSoundCloud = null
        assertNull(shown(track("https://sun9-1.userapi.com/" + "a".repeat(300), source = "vk")))
    }

    @Test fun aCoverThatCouldNotBeCheckedIsStillTried() {
        unreachable = true
        assertEquals("https://i1.sndcdn.com/artworks-x-t500x500.jpg", shown(track("https://i1.sndcdn.com/artworks-x-large.jpg")))
    }

    @Test fun theServerOfTheImageIsAsked(): Unit = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { call ->
            val code = when (call.requestURI.path) {
                "/good" -> 200
                "/no-head" -> if (call.requestMethod == "HEAD") 405 else 200
                "/busy" -> 503
                else -> 404
            }
            call.sendResponseHeaders(code, -1)
            call.close()
        }
        server.start()
        try {
            suspend fun loads(path: String) = DiscordArtwork.loads(OkHttpClient(), "http://127.0.0.1:${server.address.port}$path")
            assertEquals(true, loads("/good"))
            assertEquals(true, loads("/no-head"))
            assertEquals(false, loads("/gone"))
            assertNull(loads("/busy"))
        } finally { server.stop(0) }
    }
}
