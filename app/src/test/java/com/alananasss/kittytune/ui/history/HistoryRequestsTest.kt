package com.alananasss.kittytune.ui.history

import org.junit.Assert.*
import org.junit.Test

class HistoryRequestsTest {
    @Test fun batchOnlyPlaylistContextsOnceInEncounterOrder() {
        val playlist = "soundcloud:playlists:42"
        val system = "soundcloud:system-playlists:your-playback:2025"
        val page = listOf(playlist, "soundcloud:users:42", system, playlist, "soundcloud:liked-tracks:42")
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
