package com.alananasss.kittytune.ui.library

import org.junit.Assert.*
import org.junit.Test

class LibraryPageGuardTest {
    @Test fun repeatedCursorStopsBeforeSnapshotReplacement() {
        val pages = LibraryPageGuard()
        pages.visit("a")
        pages.visit("b")
        assertTrue(runCatching { pages.visit("a") }.exceptionOrNull() is IllegalStateException)
        assertEquals(2, pages.count)
        assertTrue(runCatching { pages.visit(" ") }.isFailure)
        LibraryPageGuard().visit("a")
    }
}
