package com.alananasss.kittytune.data.network

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Test

class FollowedArtistsTest {
    /** SoundCloud calls it "target" now. Read under the old name alone, everyone looked like following nobody. */
    @Test
    fun `followed artists are read under both names`() {
        fun read(json: String) = Gson().fromJson(json, MobileApiFollowingItem::class.java).targetUrn
        assertEquals("soundcloud:users:7", read("""{"created":"2026/12/21 18:00:47 +0000","target":"soundcloud:users:7","user":"soundcloud:users:1"}"""))
        assertEquals("soundcloud:users:7", read("""{"target_urn":"soundcloud:users:7"}"""))
    }
}
