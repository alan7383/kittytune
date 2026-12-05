package com.alananasss.kittytune.data.sync

import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RemoteDataTest {
    private fun track(id: Long, artwork: String?, source: String? = "soundcloud") =
        Track(id = id, title = "t$id", artworkUrl = artwork, durationMs = 1_000L, user = null, source = source)

    /** A downloaded track's cover is a path on the phone: the queue on the desktop showed it blank. */
    @Test fun coversThePeerHasOnlyOnDiskAreFetched() = runBlocking {
        val queue = listOf(
            track(9_100_001L, "/data/user/0/com.alananasss.kittytune/files/art/1.jpg"),
            track(9_100_002L, "https://i1.sndcdn.com/artworks-ok-large.jpg"),
            track(9_100_003L, null),
            track(9_100_004L, "/data/user/0/x.jpg", source = "deezer"),
        )
        val asked = mutableListOf<String>()
        RemoteQueueArtwork.fill(queue, 0) { ids ->
            asked += ids
            ids.split(",").map { it.toLong() }.map { id ->
                Track(id = id, title = null, artworkUrl = if (id == 9_100_001L) "https://i1.sndcdn.com/a1-large.jpg" else null,
                    durationMs = null, user = User(id = 1, username = "u", avatarUrl = "https://i1.sndcdn.com/avatar-large.jpg"))
            }
        }
        assertEquals(listOf("9100001,9100003"), asked)
        val shown = RemoteQueueArtwork.withCovers(queue)
        assertEquals("https://i1.sndcdn.com/a1-large.jpg", shown[0].artworkUrl)
        assertSame(queue[1], shown[1])
        assertEquals("https://i1.sndcdn.com/avatar-large.jpg", shown[2].artworkUrl)
        assertSame(queue[3], shown[3])
        assertSame(shown, RemoteQueueArtwork.withCovers(queue))

        // Once found, never asked for again.
        RemoteQueueArtwork.fill(queue, 2) { error("fetched twice") }
    }

    @Test fun aFailedBatchIsTriedAgainLater() = runBlocking {
        val queue = listOf(track(9_200_001L, "/home/me/.cache/cover.jpg"))
        RemoteQueueArtwork.fill(queue, 0) { throw java.io.IOException("offline") }
        var calls = 0
        RemoteQueueArtwork.fill(queue, 0) { calls++; emptyList() }
        assertEquals(1, calls)
    }

    /** Crash from a user's export (v3.0.1): a pairing code from before `addresses` made sync iterate null. */
    @Test fun fieldsAnOlderPeerLeftOutAreNeverNull() {
        val old = Gson().fromJson("""{"host":"192.168.1.5","port":47653,"secret":"s","deviceId":"d","deviceName":"PC"}""",
            PairingPayload::class.java)
        assertEquals(emptyList<String>(), old.normalized().addresses)
        val reply = Gson().fromJson("""{"deviceId":"d","callback":{"host":"h","port":1}}""", SyncExchange::class.java).normalized()
        assertEquals(emptyList<Any>(), reply.events)
        assertEquals(emptyMap<String, Long>(), reply.marks)
        assertEquals("", reply.deviceName)
        assertEquals(emptyList<String>(), reply.callback!!.addresses)
    }
}
