package com.alananasss.kittytune.ui.history

import org.junit.Assert.*
import org.junit.Test

class HistoryRequestsTest {
    @Test fun batchOnlyPlaylistContextsOnceInEncounterOrder() {
        val playlist = "soundcloud:playlists:42"
        val system = "soundcloud:system-playlists:your-playback:2025"
        val page = listOf(
            playlist,
            "soundcloud:users:42",
            "soundcloud:system-playlists:artist-stations:7",
            "soundcloud:system-playlists:track-stations:9",
            system,
            playlist,
            "soundcloud:liked-tracks:42",
            "soundcloud:playlists:invalid",
        )
        assertEquals(listOf(playlist, system), historyPlaylistUrns(page))
    }

    @Test fun duplicatePagesCanAdvanceButCyclesStop() {
        val walk = HistoryPageCursors()
        assertTrue(walk.enter("a"))
        assertTrue(walk.enter("b"))
        assertFalse(walk.enter("a"))
        assertEquals(6, (1..100).count { walk.enter(it.toString()) })
    }
}
