package com.alananasss.kittytune.data.sync

import kotlin.test.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Test

class ConnectWireTest {
    @Test fun queueAndRendererStateRoundTripForARepeatedTrack() {
        val track = com.alananasss.kittytune.domain.Track(
            id = 42L, title = "Repeated", artworkUrl = null, durationMs = 30_000L,
            user = null, fullDuration = 160_000L,
        )
        val state = PlaybackSnapshot(
            "phone", 1L, listOf(track, track.copy(id = 43L), track.copy()), 2, 140_000L, true, false,
            "NONE", speed = 1.5f, durationMs = 161_000L, aiVerdict = ConnectAiVerdict(0.91f, true),
        )
        val message = message(kind = "state").copy(state = state)
        val restored = assertNotNull(ConnectWire.open(credentials, ConnectWire.seal(credentials, message))?.state)
        assertEquals(listOf(42L, 43L, 42L), restored.queue.map { it.id })
        assertEquals(2, restored.currentIndex)
        assertEquals(160_000L, restored.currentTrack?.actualDurationMs)
        assertEquals(state.aiVerdict, restored.aiVerdict)
        assertEquals(146_000L, restored.projectedPosition(4_001L))
        assertEquals(161_000L, restored.projectedPosition(25_001L))
        assertEquals(140_000L, restored.copy(isPlaying = false).projectedPosition(25_001L))
    }

    @Test fun queuePayloadOmitsApiMetadataAndNegotiatesCompression() {
        val track = com.alananasss.kittytune.domain.Track(id = 42, title = "Music", artworkUrl = "https://example.com/art.jpg",
            durationMs = 120000, user = com.alananasss.kittytune.domain.User(7, "Artist", null,
                description = "Biography".repeat(10000)), description = "Description".repeat(10000),
            source = "soundcloud", permalinkUrl = "https://soundcloud.com/artist/music", secretToken = "private-track")
        val state = PlaybackSnapshot("phone", 1, (1L..500L).map { track.copy(id = it) }, 42, 12345, true, true, "ALL")
        val message = message(kind = "state").copy(state = state)
        val raw = ConnectWire.seal(credentials, message)
        val packed = ConnectWire.seal(credentials, message, compress = true)
        assertTrue(raw.length < 400000, "API descriptions must not be transmitted")
        assertTrue(packed.length < raw.length / 4, "Compress repetitive queue references before encryption")
        for (wire in listOf(raw, packed)) {
            val decoded = assertNotNull(ConnectWire.open(credentials, wire)).state!!
            assertEquals(500, decoded.queue.size)
            assertEquals(ConnectWire.queueVersion(state), ConnectWire.queueVersion(decoded))
            assertEquals(state.currentIndex, decoded.currentIndex)
            assertEquals(state.positionMs, decoded.positionMs)
            val restored = decoded.queue.first()
            assertEquals(track.title, restored.title)
            assertEquals(track.durationMs, restored.durationMs)
            assertEquals(track.artworkUrl, restored.artworkUrl)
            assertEquals(track.permalinkUrl, restored.permalinkUrl)
            assertEquals(track.secretToken, restored.secretToken)
            assertEquals("Artist", restored.displayArtist)
            assertNull(restored.description)
            assertNull(restored.user!!.description)
        }
    }
    private val credentials = ConnectCredentials.derive("phone", "a".repeat(27), "desktop", "b".repeat(27))
    private fun message(n: Long = 1, session: String = "session-1234567890", kind: String = "command") =
        ConnectMessage(kind = kind, sender = "phone", session = session, sequence = n, action = "seek", value = 42345)

    @Test fun bothDevicesDeriveSameRoomAndKey() {
        val reversed = ConnectCredentials.derive("desktop", "b".repeat(27), "phone", "a".repeat(27))
        assertEquals(credentials.room, reversed.room)
        assertEquals(credentials.token, reversed.token)
        assertContentEquals(credentials.key, reversed.key)
        assertNotEquals(credentials.room, credentials.token)
    }
    @Test fun commandsAreAuthenticatedAndEncrypted() {
        val encrypted = ConnectWire.seal(credentials, message())
        assertFalse(encrypted.contains("seek"))
        assertEquals(message(), ConnectWire.open(credentials, encrypted))
        val wrong = ConnectCredentials.derive("phone", "c".repeat(27), "desktop", "b".repeat(27))
        assertNull(ConnectWire.open(wrong, encrypted))
        assertNull(ConnectWire.open(credentials, encrypted.dropLast(4) + "AAAA"))
        assertNotEquals(encrypted, ConnectWire.seal(credentials, message()))
    }
    @Test fun replayAndRetiredSessionsCannotExecuteAgain() {
        val guard = ConnectReplayGuard()
        assertTrue(guard.accept(message(1)))
        assertFalse(guard.accept(message(1)))
        assertTrue(guard.accept(message(3)))
        assertFalse(guard.accept(message(2)))
        assertFalse(guard.accept(message(1, "new-session-1234567")))
        assertTrue(guard.accept(message(1, "new-session-1234567", "hello")))
        assertFalse(guard.accept(message(4, kind = "hello")))
    }
    @Test fun idleBackgroundPhoneHasNoConnection() {
        assertFalse(ConnectPolicy.shouldConnect(true, true, true, false, false))
        assertTrue(ConnectPolicy.shouldConnect(true, true, true, false, false, petWidget = true))
        assertFalse(ConnectPolicy.shouldConnect(true, false, true, false, false, petWidget = true))
        assertTrue(ConnectPolicy.shouldConnect(true, true, true, true, false))
        assertTrue(ConnectPolicy.shouldConnect(true, true, true, false, true))
        assertFalse(ConnectPolicy.shouldConnect(true, false, true, true, true))
        assertTrue(ConnectPolicy.shouldConnect(true, true, true, false, false, grace = true))
        assertFalse(ConnectPolicy.shouldConnect(true, false, true, false, false, grace = true))
        assertTrue(ConnectPolicy.shouldConnect(true, true, false, false, false))
    }
    @Test fun remoteControlKeepsThePhoneConnectedInBackground() {
        assertTrue(ConnectPolicy.shouldConnect(true, true, true, false, false, remoteControl = true))
        assertFalse(ConnectPolicy.shouldConnect(true, false, true, false, false, remoteControl = true))
    }

    @Test fun rendererDurationOverrulesPreviewMetadata() {
        val track = com.alananasss.kittytune.domain.Track(id = 42, title = "Go+", artworkUrl = "",
            durationMs = 30_000L, user = null, fullDuration = 180_000L)
        val state = PlaybackSnapshot("desktop", 1L, listOf(track), 0, 40_000L, true, false, "NONE",
            speed = 1.5f, durationMs = 185_000L)
        val wire = ConnectWire.seal(credentials, message(kind = "state").copy(state = state))
        val decoded = assertNotNull(ConnectWire.open(credentials, wire)?.state)
        assertEquals(185_000L, decoded.playbackDurationMs)
        assertEquals(46_000L, decoded.positionAfter(4_000L))
        assertEquals(180_000L, decoded.copy(durationMs = null).playbackDurationMs)
        assertEquals(30_000L, decoded.copy(durationMs = 30_000L).playbackDurationMs)
    }

    @Test fun timelineUsesMonotonicTimeAndFreezesOnDisconnect() {
        val track = com.alananasss.kittytune.domain.Track(id = 42L, title = "Test", artworkUrl = "",
            durationMs = 180_000L, user = null)
        val state = PlaybackSnapshot("phone", 1L, listOf(track), 0, 5_000L, true, false, "NONE")
        val peer = ConnectPeerState("phone", "Phone", true, "LAN", state,
            receivedAtNanos = System.nanoTime() - 4_000_000_000L)
        assertTrue(peer.position() in 9_000L..9_500L)
        val offline = peer.offline()
        assertFalse(offline.connected)
        assertEquals(offline.snapshot!!.positionMs, offline.position())
        assertEquals(5_000L, peer.copy(snapshot = state.copy(isPlaying = false)).position())
        assertEquals(180_000L, peer.copy(snapshot = state.copy(positionMs = 179_000L)).position())
    }
    @Test fun receivingCommandsDoesNotDisableFollowingThePhone() {
        val selection = ConnectDeviceSelection()
        selection.activateLocalRenderer()
        selection.followActivePeer("phone", localPlaying = true)
        assertNull(selection.selectedDevice)
        // Local playback can finish restoring after the first remote state arrived.
        selection.followActivePeer("phone", localPlaying = false)
        assertEquals("phone", selection.selectedDevice)
        selection.choose(null)
        selection.followActivePeer("phone", localPlaying = false)
        assertNull(selection.selectedDevice)
        selection.activateLocalRenderer()
        selection.followActivePeer("phone", localPlaying = false)
        assertEquals("phone", selection.selectedDevice)
    }

    @Test fun awaitCommandHandlerWakesRendererAndWaitsUntilReady() = runBlocking {
        val syncReady = MutableStateFlow(false)
        assertTrue(awaitCommandHandler(syncReady, timeoutMs = 200L) { syncReady.value = true })

        val asyncReady = MutableStateFlow(false)
        assertTrue(
            awaitCommandHandler(asyncReady, timeoutMs = 1_000L) {
                launch { delay(20); asyncReady.value = true }
            }
        )

        val neverReady = MutableStateFlow(false)
        assertFalse(awaitCommandHandler(neverReady, timeoutMs = 40L) {})
    }
}
