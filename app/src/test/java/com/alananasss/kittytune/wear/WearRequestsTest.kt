package com.alananasss.kittytune.wear

import com.alananasss.kittytune.wear.common.WearConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WearRequestsTest {
    @Test fun `the watch takes the songs around the playing one`() {
        assertEquals(0..9, WearRequests.window(10, 4))
        assertEquals(480..630, WearRequests.window(2_000, 500))
        assertEquals(1_979..1_999, WearRequests.window(2_000, 1_999))
        assertEquals(480..500, WearRequests.window(2_000, 500, after = 0))
    }

    @Test fun `only questions are answered outside the player's queue of commands`() {
        assertTrue(WearRequests.handles(WearConstants.REQUEST_LIBRARY))
        assertTrue(WearRequests.handles(WearConstants.REQUEST_STREAM_READ))
        assertFalse(WearRequests.handles(WearConstants.ACTION_SEEK))
        assertFalse(WearRequests.handles(WearConstants.ACTION_PLAY_PLAYLIST))
    }

    @Test fun `a cover kept on the phone never gives its path away`() {
        assertEquals("https://a/b.jpg", WearLibrarySource.watchArtwork("https://a/b.jpg", "track", 1))
        assertEquals("kittytune-art://playlist/-5", WearLibrarySource.watchArtwork("/data/user/0/cover.jpg", "playlist", -5))
        assertNull(WearLibrarySource.watchArtwork("", "track", 1))
    }
}
