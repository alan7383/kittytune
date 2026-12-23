package com.alananasss.kittytune.data.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class SyncCatchUpTest {
    @Test fun failedStartupRetriesOnceAndCoalescesForegroundAndNetworkTriggers() = runBlocking {
        withTimeout(1_000) {
            val attempts = mutableListOf<String>()
            val waiting = CompletableDeferred<Unit>()
            val peerReady = CompletableDeferred<Unit>()
            val resumed = CompletableDeferred<Unit>()
            val catchUp = SyncCatchUp(this, { true }, {
                waiting.complete(Unit)
                peerReady.await()
            }) { reason ->
                attempts.add(reason)
                if (attempts.size == 2) resumed.complete(Unit)
                0 // This peer remains unreachable, so a third pass would be a retry loop.
            }
            catchUp.request("startup")
            waiting.await()
            catchUp.request("foreground")
            catchUp.request("network available")
            assertEquals(listOf("startup"), attempts)
            peerReady.complete(Unit)
            resumed.await()
            assertEquals(listOf("startup", "startup retry"), attempts)
        }
    }

    @Test fun successAndInboundOnlyPairDoNotRetry() = runBlocking {
        var dialable = false
        var waits = 0
        val attempt = CompletableDeferred<String>()
        val catchUp = SyncCatchUp(this, { dialable }, { waits++ }) { reason ->
            attempt.complete(reason)
            1
        }
        catchUp.request("inbound only")
        assertFalse(attempt.isCompleted)
        dialable = true
        catchUp.request("foreground")
        assertEquals("foreground", withTimeout(1_000) { attempt.await() })
        assertEquals(0, waits)
    }

    @Test fun stoppingTheSchedulerCancelsThePendingRetry() = runBlocking {
        val waiting = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val hold = CompletableDeferred<Unit>()
        var attempts = 0
        val catchUp = SyncCatchUp(this, { true }, {
            waiting.complete(Unit)
            try {
                hold.await()
            } finally {
                cancelled.complete(Unit)
            }
        }) { attempts++; 0 }
        catchUp.request("startup")
        withTimeout(1_000) { waiting.await() }
        catchUp.cancel()
        withTimeout(1_000) { cancelled.await() }
        assertEquals(1, attempts)
    }
}
