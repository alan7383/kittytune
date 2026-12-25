package com.alananasss.kittytune.data

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadBatchTest {
    private val paused = MutableStateFlow(false)

    private suspend fun run(items: List<Int>, gate: Semaphore = Semaphore(4), download: suspend (Int) -> Boolean) =
        runDownloads(items, 4, gate, { paused.value }, { paused.first { !it } }, download)

    @Test
    fun everySongIsDownloadedOnceAndNeverMoreThanTheGateAllows() = runBlocking(Dispatchers.Default) {
        val seen = java.util.Collections.synchronizedList(mutableListOf<Int>())
        val now = AtomicInteger()
        val most = AtomicInteger()
        withTimeout(20_000) {
            run((1..200).toList(), Semaphore(2)) {
                most.accumulateAndGet(now.incrementAndGet(), ::maxOf)
                delay(1)
                seen += it
                now.decrementAndGet()
                true
            }
        }
        assertEquals((1..200).toList(), seen.sorted())
        assertTrue("${most.get()} at once", most.get() <= 2)
    }

    @Test
    fun aPauseStartsNothingNewAndResumingDownloadsTheRest() = runBlocking {
        val seen = mutableListOf<Int>()
        val job = launch {
            run((1..50).toList()) {
                seen += it
                if (seen.size == 10) paused.value = true
                delay(1)
                true
            }
        }
        delay(200)
        val whilePaused = seen.size
        assertTrue("$whilePaused started", whilePaused in 10..13)
        delay(100)
        assertEquals(whilePaused, seen.size)
        paused.value = false
        withTimeout(10_000) { job.join() }
        assertEquals((1..50).toList(), seen.sorted())
    }

    @Test
    fun aSongLostToTheConnectionIsTriedAgainAfterThePause() = runBlocking {
        val finished = mutableListOf<Int>()
        var offline = true
        val job = launch {
            run((1..8).toList()) {
                delay(1)
                if (it == 3 && offline) {
                    paused.value = true
                    false
                } else finished.add(it)
            }
        }
        delay(200)
        assertTrue(job.isActive && 3 !in finished)
        offline = false
        paused.value = false
        withTimeout(10_000) { job.join() }
        assertEquals((1..8).toList(), finished.sorted())
    }

    @Test
    fun stoppingWhilePausedEnds() = runBlocking {
        paused.value = true
        val job = launch { run((1..5).toList()) { true } }
        delay(50)
        job.cancel()
        withTimeout(5_000) { job.join() }
    }

    @Test
    fun progressCountsFinishedFailedAndRunningSongs() {
        val batch = DownloadBatch(1, "", null, total = 10, done = 3, failed = 1, running = setOf(7L, 8L))
        assertEquals(0.5f, batch.progress(mapOf(7L to 60, 8L to 40, 9L to 90)), 0.001f)
        assertEquals(0f, DownloadBatch(1, "", null, total = 0).progress(emptyMap()), 0f)
    }
}
