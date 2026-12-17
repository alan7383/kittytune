package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class BulkLikeBatchesTest {
    @Test fun batchesPreserveOrderAndBoundCommitSize() {
        val source = (1..1000).toList()
        val pages = mutableListOf<List<Int>>()
        source.forEachLikeBatch { pages.add(it) }
        assertEquals(listOf(400, 400, 200), pages.map { it.size })
        assertEquals(source, pages.flatten())
        emptyList<Int>().forEachLikeBatch { fail() }
    }
}
