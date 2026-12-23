package com.alananasss.kittytune.ui.player

import org.junit.Assert.*
import org.junit.Test

class CommentPostRequestTest {
    @Test fun nonPlayingTrackDoesNotInheritAnotherSongsPosition() {
        val request = commentPostRequest(20, "s-token", "comment", null, 10, 90_000, null, null)
        assertEquals(20L, request.trackId)
        assertEquals(0L, request.timestamp)
        assertEquals("s-token", request.secretToken)
        assertNull(request.parentId)
    }

    @Test fun untimedReplyDoesNotInheritCurrentPosition() {
        val request = commentPostRequest(20, null, "reply", null, 20, 90_000, 42, null)
        assertEquals(42L, request.parentId)
        assertEquals(0L, request.timestamp)
    }

    @Test fun explicitParentAndPlayingTimestampsStayIntentional() {
        assertEquals(5L, commentPostRequest(20, null, "reply", 15, 20, 90_000, 42, 5).timestamp)
        assertEquals(15L, commentPostRequest(20, null, "comment", 15, 10, 90_000, null, null).timestamp)
        assertEquals(90_000L, commentPostRequest(20, null, "comment", null, 20, 90_000, null, null).timestamp)
    }
}
