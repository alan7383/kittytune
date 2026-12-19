package com.alananasss.kittytune.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class MetadataPageWorkersTest {
    @Test fun hydrationIsBoundedOrderedAndToleratesAnUnavailableBatch() = runBlocking {
        var active = 0
        var peak = 0
        val ids = (1L..220L).toList()
        val results = fetchTrackBatches<Long>(ids + ids, { it }) { query ->
            val batch = query.split(",").map { it.toLong() }
            assertTrue(batch.size <= 50)
            active++
            peak = maxOf(peak, active)
            delay(if (batch.first() == 1L) 20L else 1L)
            active--
            if (batch.first() == 51L) error("offline")
            batch
        }
        assertEquals(3, peak)
        assertEquals(ids.filterNot { it in 51L..100L }, results.values.toList())
    }

    @Test(expected = CancellationException::class)
    fun cancelledRequestsDoNotTurnIntoEmptyResults() {
        runBlocking {
            fetchTrackBatches<Long>(listOf(1L), { it }) { throw CancellationException() }
        }
    }

    @Test fun failedFirstRequestDoesNotBlockLaterPagesAndDuplicatesAreFetchedOnce() = runBlocking {
        val requested = mutableListOf<Long>()
        val ids = (1L..500L).toList()
        val byId = fetchTrackBatches<Long>(ids + ids.reversed(), { it }) { query ->
            val batch = query.split(",").map { it.toLong() }
            requested.addAll(batch)
            if (1L in batch) error("first request failed")
            batch
        }
        assertEquals(ids, requested.sorted())
        assertEquals(ids.drop(50), byId.keys.toList())
    }
}
