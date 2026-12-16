package com.alananasss.kittytune.data

import org.junit.Assert.*
import org.junit.Test

class SaveGenerationTest {
    @Test fun onlyLatestQueuedSaveSerializes() {
        val saves = SaveGeneration()
        val queued = List(1000) { saves.request() }
        assertEquals(listOf(queued.last()), queued.reversed().filter(saves::isCurrent))
        assertTrue(saves.isCurrent(saves.request()))
    }
}
