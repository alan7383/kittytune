package com.alananasss.kittytune.data

import com.alananasss.kittytune.audio.ai.ScanDownloads
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class NetworkBudgetTest {
    @Test fun saverOverridesMeteredAndWifi() {
        for (metered in listOf(false, true)) {
            val plan = NetworkBudget.select(true, metered)
            assertEquals(0, plan.beats + plan.ai + plan.loudness + plan.waveforms)
            assertEquals(1, plan.waveformAttempts)
        }
        val mobile = NetworkBudget.select(false, true)
        val wifi = NetworkBudget.select(false, false)
        assertEquals(0, mobile.ai)
        assertTrue(mobile.beats < wifi.beats)
        assertTrue(mobile.waveforms < wifi.waveforms)
        assertTrue(mobile.loudness < wifi.loudness)
        assertEquals(2, wifi.waveformAttempts)
    }

    @Test fun concurrentSamplePositionsReuseOnlyIdenticalUrlsWithinOneScan() = runBlocking {
        val calls = AtomicInteger()
        repeat(2) {
            val scan = ScanDownloads(this) { url ->
                calls.incrementAndGet()
                url.toByteArray()
            }
            val urls = listOf("a?1", "a?1", "b", "a?2", "b", "a?1")
            val results = urls.map { url ->
                async(Dispatchers.Default) { scan.request(url).await()!!.decodeToString() }
            }.awaitAll()
            assertEquals(urls, results)
            assertEquals(3 * (it + 1), calls.get())
        }
    }

    @Test fun stoppingScanCancelsInflightAndRejectsLateFetches() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val scan = ScanDownloads(this) {
            calls.incrementAndGet()
            started.complete(Unit)
            awaitCancellation()
        }
        val pending = scan.request("a")
        withTimeout(5000) { started.await() }
        scan.stop()
        pending.join()
        assertTrue(pending.isCancelled)
        assertNull(scan.request("b").await())
        assertEquals(1, calls.get())
    }
}
