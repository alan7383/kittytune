package com.alananasss.kittytune.data.sync

import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.TrackPublisherMetadata
import com.alananasss.kittytune.domain.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Queues of any length over Connect: 5000 liked tracks used to arrive as a window of 500. */
class ConnectQueuePartsTest {
    private val credentials = ConnectCredentials.derive("phone", "a".repeat(32), "desktop", "b".repeat(32))

    /** A realistic track: what a SoundCloud like carries once on the wire. */
    private fun track(id: Long, title: String = "Track number $id (Original Mix)") = Track(
        id = id, title = title, artworkUrl = "https://i1.sndcdn.com/artworks-000$id-abcdef-large.jpg",
        durationMs = 180_000L + id, user = User(id = 1_000_000L + id % 700, username = "Artist ${id % 700}",
            avatarUrl = "https://i1.sndcdn.com/avatars-000${id % 700}-xyz-large.jpg",
            permalinkUrl = "https://soundcloud.com/artist-${id % 700}"),
        permalinkUrl = "https://soundcloud.com/artist-${id % 700}/track-number-$id",
        publisherMetadata = TrackPublisherMetadata(artist = "Artist ${id % 700}", albumTitle = "Album ${id % 300}"),
        source = "soundcloud",
    )

    private class Wire(val credentials: ConnectCredentials) {
        var frames = 0
        var bytes = 0L
        var largest = 0
        /** Seals and opens every part the way a link does, compressed, into [receiver]. */
        fun deliver(parts: List<QueuePart>, receiver: QueuePartsReceiver) {
            var sequence = 0L
            for (part in parts) {
                val message = ConnectMessage(kind = "queue_part", sender = "phone", session = "s".repeat(16),
                    sequence = ++sequence, queueVersion = part.version, value = part.offset.toLong(),
                    value2 = part.total.toLong(), keys = part.keys, tracks = part.tracks)
                val sealed = ConnectWire.seal(credentials, message, compress = true)
                frames++; bytes += sealed.length; largest = maxOf(largest, sealed.length)
                val opened = ConnectWire.open(credentials, sealed)!!
                assertTrue(receiver.accept(opened.queueVersion, opened.value.toInt(), opened.value2.toInt(), opened.keys, opened.tracks))
            }
        }
    }

    private fun version(queue: List<Track>) =
        ConnectWire.queueVersion(PlaybackSnapshot("phone", 1, queue, 0, 0, true, false, "NONE"))

    private fun sendAndCheck(queue: List<Track>, sender: QueuePartsSender, receiver: QueuePartsReceiver, wire: Wire) {
        val v = version(queue)
        wire.deliver(sender.parts(queue, v), receiver)
        val got = receiver.queue(v)!!
        // The wire carries what playback needs of a track, not every field: compare that.
        assertEquals(queue.map(ConnectQueueParts::key), got.map(ConnectQueueParts::key))
        assertEquals(queue.map { it.title to it.artworkUrl }, got.map { it.title to it.artworkUrl })
        assertEquals(queue.map { it.user?.username }, got.map { it.user?.username })
    }

    @Test fun fiveThousandTracksArriveWholeAndChangesCostAlmostNothing() {
        val sender = QueuePartsSender(); val receiver = QueuePartsReceiver()
        val queue = (1L..5_000L).map { track(it) }
        val first = Wire(credentials)
        sendAndCheck(queue, sender, receiver, first)
        println("{\"connectQueue\":5000,\"firstSendBytes\":${first.bytes},\"frames\":${first.frames},\"largestFrame\":${first.largest}}")
        assertTrue("every frame far below the cap", first.largest < ConnectWire.MAX_BYTES / 4)

        // Moving one track: only the order travels again, not one track body.
        val moved = queue.toMutableList().apply { add(10, removeAt(4_000)) }
        val move = Wire(credentials)
        sendAndCheck(moved, sender, receiver, move)
        println("{\"connectQueue\":5000,\"moveOneBytes\":${move.bytes},\"frames\":${move.frames}}")
        assertTrue(move.bytes < first.bytes / 10)

        // Inserting new tracks: just their bodies, plus the order.
        val inserted = moved.toMutableList().apply { addAll(5, (900_001L..900_003L).map { track(it) }) }
        sendAndCheck(inserted, sender, receiver, Wire(credentials))
    }

    @Test fun twentyThousandTracksStillFit() {
        val queue = (1L..20_000L).map { track(it) }
        val wire = Wire(credentials)
        sendAndCheck(queue, QueuePartsSender(), QueuePartsReceiver(), wire)
        println("{\"connectQueue\":20000,\"firstSendBytes\":${wire.bytes},\"frames\":${wire.frames},\"largestFrame\":${wire.largest}}")
        assertTrue(wire.largest < ConnectWire.MAX_BYTES / 4)
    }

    @Test fun aTrackThatChangedIsSentAgain() {
        val sender = QueuePartsSender(); val receiver = QueuePartsReceiver()
        val queue = (1L..10L).map { track(it) }
        sendAndCheck(queue, sender, receiver, Wire(credentials))
        val renamed = queue.toMutableList().apply { this[3] = track(4, title = "Now with its cover") }
        val parts = sender.parts(renamed, version(renamed))
        assertEquals(listOf(4L), parts.flatMap { it.tracks }.map { it.id })
        Wire(credentials).deliver(parts, receiver)
        assertEquals("Now with its cover", receiver.queue(version(renamed))!![3].title)
    }

    @Test fun aLostPartLeavesNoQueueAndAResyncStartsOver() {
        val sender = QueuePartsSender(); val receiver = QueuePartsReceiver()
        val queue = (1L..1_000L).map { track(it) }
        val v = version(queue)
        val parts = sender.parts(queue, v)
        Wire(credentials).deliver(parts.drop(1), receiver)
        assertNull(receiver.queue(v))
        // The receiver asks for a resync: the sender forgets and sends every body again.
        sender.reset()
        sendAndCheck(queue, sender, QueuePartsReceiver().also { it.accept("x", 0, 1, listOf("a"), null) }, Wire(credentials))
    }

    @Test fun aReceiverThatLostItsTracksDoesNotBuildAWrongQueue() {
        val sender = QueuePartsSender()
        val queue = (1L..10L).map { track(it) }
        sender.parts(queue, version(queue))
        // A new receiver (reconnected) gets only the order: no queue, so it asks for a resync.
        val receiver = QueuePartsReceiver()
        val again = sender.parts(queue, version(queue))
        again.forEach { receiver.accept(it.version, it.offset, it.total, it.keys, it.tracks) }
        assertNull(receiver.queue(version(queue)))
    }

    @Test fun nonsenseIsRefused() {
        val receiver = QueuePartsReceiver()
        assertTrue(!receiver.accept("", 0, 1, listOf("a"), null))
        assertTrue(!receiver.accept("v", 0, 0, listOf("a"), null))
        assertTrue(!receiver.accept("v", 5, 6, listOf("a", "b"), null))
        assertTrue(!receiver.accept("v", 0, ConnectQueueParts.MAX_TRACKS + 1, listOf("a"), null))
    }

    /** An older peer still gets its window of 500, and its indices land on the right tracks. */
    @Test fun anOlderPeerSeesItsWindowAndItsCommandsAreTranslated() {
        val queue = (1L..5_000L).map { track(it) }
        val state = PlaybackSnapshot("phone", 1, queue, 3_000, 0, true, false, "NONE")
        val (seen, offset) = LegacyQueueView().of(state)
        assertEquals(500, seen.queue.size)
        assertEquals(3_001L, seen.queue[seen.currentIndex].id)
        val skip = ConnectMessage(kind = "command", sender = "pc", session = "s".repeat(16), sequence = 1,
            action = "queue", value = 260).withQueueOffset(offset)
        assertEquals(seen.queue[260].id, queue[skip.value.toInt()].id)
        val move = ConnectMessage(kind = "command", sender = "pc", session = "s".repeat(16), sequence = 1,
            action = "move", value = 1, value2 = 2).withQueueOffset(offset)
        assertEquals(listOf(offset + 1L, offset + 2L), listOf(move.value, move.value2))
        val handed = LegacyQueueView().forCommand(state)
        assertEquals(500, handed.queue.size)
        assertEquals(3_001L, handed.queue[handed.currentIndex].id)
        assertTrue(ConnectQueueParts.supports("queue-parts"))
        assertTrue(!ConnectQueueParts.supports(""))
    }

    /** Caught on a real link with desktop 1.9.0: its messages have no features nor queueRef. */
    @Test fun aMessageFromAnOlderPeerReadsWithEmptyNewFields() {
        // What an older build writes: every field it knows, none of the new ones.
        val gson = com.google.gson.Gson()
        val json = gson.toJsonTree(ConnectMessage(kind = "hello", sender = "pc", session = "s".repeat(16),
            sequence = 1, challenge = "c".repeat(16))).asJsonObject
        listOf("features", "queueRef", "keys", "tracks").forEach { json.remove(it) }
        val old = gson.fromJson(json, ConnectMessage::class.java)
        val opened = ConnectWire.open(credentials, ConnectWire.seal(credentials, old))!!
        assertEquals("", opened.features)
        assertEquals("", opened.queueRef)
        assertTrue(!ConnectQueueParts.supports(opened.features))
    }
}
