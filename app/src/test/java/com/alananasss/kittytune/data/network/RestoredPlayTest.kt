package com.alananasss.kittytune.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RestoredPlayTest {
    @Test
    fun `a play goes on after a restart only for its own track`() {
        assertEquals("a1b2-c3", restoredPlayId("42:a1b2-c3", 42))
        assertNull(restoredPlayId("42:a1b2-c3", 4))
        assertNull(restoredPlayId("42:", 42))
        assertNull(restoredPlayId("42", 42))
        assertNull(restoredPlayId(null, 42))
    }
}
