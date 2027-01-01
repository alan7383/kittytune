package com.alananasss.kittytune.data.together

import com.google.gson.internal.LinkedTreeMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TogetherNormalizationTest {

    @Test
    fun incomingPlaylistMapsAreTypedTracks() {
        val raw = LinkedTreeMap<String, Any?>().apply {
            put("id", 42L)
            put("title", "Midnight City")
            put("artist", "M83")
            put("artworkUrl", null)
            put("durationMs", 243_000L)
            put("permalinkUrl", null)
            put("source", "soundcloud")
            put("userId", 7L)
            put("username", "alan")
        }

        val tracks = normalizeSharedTracks(listOf(raw))

        assertEquals(1, tracks.size)
        assertEquals(42L, tracks.single().id)
        assertEquals("Midnight City", tracks.single().title)
    }

    @Test
    fun listenerMapsAreTypedListeners() {
        val raw = LinkedTreeMap<String, Any?>().apply {
            put("id", "member-1")
            put("name", "Alan")
            put("avatarUrl", null)
        }

        val listeners = normalizeSharedListeners(listOf(raw))

        assertEquals(1, listeners?.size)
        assertEquals("Alan", listeners?.single()?.name)
    }

    @Test
    fun nonTrackValuesAreDropped() {
        assertNull(normalizeSharedTrack("not a track"))
        assertEquals(0, normalizeSharedTracks(listOf("not a track", null)).size)
    }
}
