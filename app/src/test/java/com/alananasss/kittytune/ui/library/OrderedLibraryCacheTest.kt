package com.alananasss.kittytune.ui.library

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Executors

class OrderedLibraryCacheTest {
    @Test fun `logout erasure follows old writes and cannot erase a later session`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + coroutineContext.minusKey(Job))
        var disk = LibraryUploadsSnapshot("old", listOf(upload(1)))
        val cache = OrderedLibraryCache(scope, { disk }, { disk = it }, { throw it })
        try {
            cache.write(LibraryUploadsSnapshot("old", listOf(upload(2))))
            cache.write(LibraryUploadsSnapshot("", emptyList()))
            assertTrue(cache.read().tracks.isEmpty())
            cache.write(LibraryUploadsSnapshot("new", listOf(upload(3))))
            assertEquals("new", cache.read().session)
            assertEquals(listOf(3L), cache.read().tracks.map { it.id })
        } finally { scope.cancel() }
    }

    @Test fun `queued writes coalesce and read sees newest snapshot`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + coroutineContext.minusKey(Job))
        val writes = mutableListOf<Int?>()
        var disk: Int? = -1
        val cache = OrderedLibraryCache<Int?>(scope, { disk }, { writes.add(it); disk = it }, { throw it })
        try {
            cache.write(1); cache.write(2); cache.write(3)
            assertEquals(3, withTimeout(5000) { cache.read() })
            assertEquals(listOf(3), writes)
            cache.write(null)
            assertNull(cache.read())
        } finally { scope.cancel() }
    }

    @Test fun `read separates writes and failed operation does not kill worker`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + coroutineContext.minusKey(Job))
        var disk = 0
        var failures = 0
        var failRead = true
        val cache = OrderedLibraryCache(scope,
            { if (failRead) { failRead = false; error("broken read") }; disk },
            { if (it < 0) error("broken write") else disk = it }, { failures++ })
        try {
            try { cache.read(); fail("Expected read error") } catch (_: IllegalStateException) { }
            cache.write(-1)
            assertEquals(0, cache.read())
            cache.write(2)
            val first = async(start = CoroutineStart.UNDISPATCHED) { cache.read() }
            cache.write(3)
            assertEquals(2, first.await())
            assertEquals(3, cache.read())
            assertEquals(1, failures)
        } finally { scope.cancel() }
    }

    @Test fun `cache work outlives caller and executes on supplied IO context`() = runBlocking {
        Executors.newSingleThreadExecutor { Thread(it, "cache-io") }.asCoroutineDispatcher().use { io ->
            val ioThread = withContext(io) { Thread.currentThread() }
            val scope = CoroutineScope(SupervisorJob() + io)
            var disk = 0
            val cache = OrderedLibraryCache(scope, { disk }, {
                assertSame(ioThread, Thread.currentThread()); disk = it
            }, { throw it })
            try {
                val caller = launch { cache.write(42) }
                caller.join(); caller.cancel()
                assertEquals(42, withTimeout(5000) { cache.read() })
            } finally { scope.cancel() }
        }
    }
}
