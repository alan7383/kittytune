package com.alananasss.kittytune.ui.player

import org.junit.Assert.*
import org.junit.Test

class CommentPageRequestsTest {
    @Test fun previousTrackOrSortCannotPublishOrFinishCurrentLoad() {
        val requests = CommentPageRequests()
        val old = requests.start(refresh = true)!!
        val current = requests.start(refresh = true)!!
        assertFalse(requests.isCurrent(old))
        assertFalse(requests.finish(old))
        assertNull(requests.start(refresh = false))
        assertTrue(requests.finish(current))
        assertNotNull(requests.start(refresh = false))
    }

    @Test fun onlyOnePaginationRequestMayRun() {
        val requests = CommentPageRequests()
        val initial = requests.start(refresh = true)!!
        assertTrue(requests.finish(initial))
        val next = requests.start(refresh = false)!!
        assertNull(requests.start(refresh = false))
        assertTrue(requests.finish(next))
        val after = requests.start(refresh = false)!!
        assertFalse(requests.isCurrent(next))
        assertTrue(requests.isCurrent(after))
    }
}
