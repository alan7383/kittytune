package com.alananasss.kittytune.data

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class WaveformOwnershipTest {
    @Test fun cancellingWaiterDoesNotStartDuplicateDecode() = runBlocking {
        val shared = SharedDecode<Int?>()
        val gate = CompletableDeferred<Int?>()
        val owner = async(start = CoroutineStart.UNDISPATCHED) { shared.run(1) { gate.await() } }
        val waiter = async(start = CoroutineStart.UNDISPATCHED) { shared.run(1) { error("duplicate") } }
        waiter.cancelAndJoin()
        val next = async(start = CoroutineStart.UNDISPATCHED) { shared.run(1) { error("lost owner") } }
        assertEquals(7, shared.run(2) { 7 })
        gate.complete(null)
        assertNull(owner.await())
        assertNull(next.await())
        assertEquals(4, shared.run(1) { 4 })
    }

    @Test fun survivingWaiterTakesOverAfterOwnerCancellation() = runBlocking {
        val shared = SharedDecode<Int>()
        val owner = launch(start = CoroutineStart.UNDISPATCHED) { shared.run(1) { awaitCancellation() } }
        val other = async(start = CoroutineStart.UNDISPATCHED) { shared.run(1) { 12 } }
        owner.cancelAndJoin()
        assertEquals(12, withTimeout(2000) { other.await() })
    }
}
