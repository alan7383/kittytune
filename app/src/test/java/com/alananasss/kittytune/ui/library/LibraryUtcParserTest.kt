package com.alananasss.kittytune.ui.library

import org.junit.Assert.*
import org.junit.Test

class LibraryUtcParserTest {
    @Test fun timestampsAreIndependentOfLocalOffset() {
        val parser = libraryUtcParser()
        assertEquals("UTC", parser.timeZone.id)
        assertEquals(0L, parser.parse("1970-01-01T00:00:00Z")!!.time)
        assertEquals(1711846800000L, parser.parse("2024-03-31T01:00:00Z")!!.time)
    }
}
