package com.alananasss.kittytune

import com.alananasss.kittytune.data.PlaylistAddNotice
import com.alananasss.kittytune.data.QuickAddPlaylist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickAddPlaylistTest {
    private var time = 1_000_000L
    private val quickAdd = QuickAddPlaylist { time }

    @Test
    fun keepsThePlaylistWhileTracksKeepComing() {
        assertNull(quickAdd.current(account = 1))
        repeat(5) {
            quickAdd.remember(7, "Night drive", account = 1)
            time += QuickAddPlaylist.KEEP_MS - 1
            assertEquals(QuickAddPlaylist.Target(7, "Night drive"), quickAdd.current(account = 1))
        }
        time += 1
        assertNull(quickAdd.current(account = 1))
    }

    @Test
    fun asksAgainForAnotherAccountOrAPlaylistThatIsGone() {
        quickAdd.remember(7, "Night drive", account = 1)
        assertNull(quickAdd.current(account = 2))
        quickAdd.forget(8)
        assertEquals(7L, quickAdd.current(account = 1)?.id)
        quickAdd.forget(7)
        assertNull(quickAdd.current(account = 1))
    }

    @Test
    fun longNamesAreCutShort() {
        assertEquals("Short", PlaylistAddNotice.shorten("Short", 5))
        assertEquals("Night…", PlaylistAddNotice.shorten("Night drive", 7))
    }
}
