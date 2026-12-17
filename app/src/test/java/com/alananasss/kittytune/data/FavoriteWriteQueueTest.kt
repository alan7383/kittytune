package com.alananasss.kittytune.data

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.*

class FavoriteWriteQueueTest {
    @Test fun logoutIsABarrier() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val result = mutableListOf<Int>()
            val done = CompletableDeferred<Unit>()
            val queue = FavoriteWriteQueue(scope)
            repeat(500) { id -> queue.enqueue { result.add(id) } }
            queue.enqueue { result.clear() }
            queue.enqueue { result.add(501); done.complete(Unit) }
            withTimeout(5000) { done.await() }
            assertEquals(listOf(501), result)
        } finally {
            scope.cancel()
        }
    }
}
