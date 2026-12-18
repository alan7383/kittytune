package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.wave.randomPair
import com.alananasss.kittytune.data.wave.relatedPages
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class WaveSeedSelectionTest {
    @Test fun sampleReadsOnlyTwoEntries() {
        var reads = 0
        val likes = object : AbstractList<Int>() {
            override val size = 100000
            override fun get(index: Int): Int { reads++; return index }
        }
        repeat(100) { assertEquals(2, likes.randomPair().distinct().size) }
        assertEquals(200, reads)
        assertEquals(listOf(1), listOf(1).randomPair())
        assertTrue(emptyList<Int>().randomPair().isEmpty())
    }

    @Test fun pagesOverlapAndFailuresStayIsolated() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val result = withTimeout(2000) {
            relatedPages(listOf(1, 2, 3)) {
                if (it == 1) gate.await()
                if (it == 2) error("offline")
                if (it == 3) gate.complete(Unit)
                listOf(it)
            }
        }
        assertEquals(listOf(listOf(1), emptyList(), listOf(3)), result)
    }
}
