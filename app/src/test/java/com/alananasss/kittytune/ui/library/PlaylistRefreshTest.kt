package com.alananasss.kittytune.ui.library

import org.junit.Assert.*
import org.junit.Test

class PlaylistRefreshTest {
    @Test fun eitherMissingSourcePreventsRemoval() {
        assertTrue(playlistRefreshComplete(true, true))
        assertFalse(playlistRefreshComplete(false, true))
        assertFalse(playlistRefreshComplete(true, false))
        assertFalse(playlistRefreshComplete(false, false))
    }
}
