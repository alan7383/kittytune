package com.alananasss.kittytune.data.sync

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.platform.app.InstrumentationRegistry
import com.alananasss.kittytune.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectSessionPlayerDeviceTest {
    @OptIn(UnstableApi::class)
    @Test fun androidMediaStateFollowsTheRendererBeyondThePreviewAndOnTrackChange() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val player = ConnectSessionPlayer()
            assertNull(player.currentMediaItem)
            val changes = mutableListOf<String>()
            player.addListener(object : Player.Listener {
                override fun onMediaMetadataChanged(metadata: androidx.media3.common.MediaMetadata) {
                    metadata.title?.let { changes.add(it.toString()) }
                }
            })
            val tracks = listOf(
                Track(1, "Go+ track", null, 30_000L, null),
                Track(2, "Next track", null, 210_000L, null),
            )
            val snapshot = PlaybackSnapshot("desktop", 1L, tracks, 0, 60_000L, true, false, "NONE",
                durationMs = 180_000L)
            val peer = ConnectPeerState("desktop", "Desktop", connected = true, snapshot = snapshot)
            player.update(peer)
            assertTrue(player.isPlaying)
            assertEquals("Go+ track", player.mediaMetadata.title)
            assertTrue(player.currentPosition >= 60_000L)
            assertEquals(180_000L, player.duration)

            val commands = mutableListOf<Triple<String, String, Long>>()
            ConnectManager.testCommandDispatcher = { device, action, value -> commands.add(Triple(device, action, value)) }
            try {
                player.pause()
                player.seekToNext()
                player.seekTo(80_000L)
                assertEquals(listOf(
                    Triple("desktop", "pause", 0L),
                    Triple("desktop", "next", 0L),
                    Triple("desktop", "seek", 80_000L),
                ), commands)
            } finally {
                ConnectManager.testCommandDispatcher = null
            }
            player.update(peer.copy(snapshot = snapshot.copy(currentIndex = 1, positionMs = 10L,
                durationMs = 210_000L, isPlaying = false)))
            assertEquals("Next track", player.mediaMetadata.title)
            assertEquals(10L, player.currentPosition)
            assertEquals(210_000L, player.duration)
            assertFalse(player.isPlaying)
            assertEquals(listOf("Go+ track", "Next track"), changes)
        }
    }
}
