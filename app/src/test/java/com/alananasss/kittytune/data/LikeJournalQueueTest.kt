package com.alananasss.kittytune.data

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class LikeJournalQueueTest {
    @Test fun preservesOrderAndDropsQueuedWorkOnClear() = runBlocking {
        val worker = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val queue = LikeJournalQueue(worker)
            val seen = mutableListOf<Int>()
            queue.enqueue { seen.add(-1) }
            queue.invalidate()
            repeat(1000) { n -> queue.enqueue { seen.add(n) } }
            assertTrue(seen.isEmpty())
            val done = CompletableDeferred<Unit>()
            queue.enqueue { done.complete(Unit) }
            withTimeout(5000) { done.await() }
            assertEquals((0 until 1000).toList(), seen)
        } finally {
            worker.cancel()
        }
    }
}
