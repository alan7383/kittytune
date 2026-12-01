package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.data.local.LibraryItemMeta
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import java.lang.management.ManagementFactory
import java.util.concurrent.Executors
import kotlin.system.measureNanoTime

/** Synthetic caller-thread occupancy, not Android frames, startup, or PSS. */
object LibraryUiBenchmark {
    @Volatile private var sink: Any? = null
    @JvmStatic fun main(args: Array<String>) = runBlocking {
        val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        bean.isThreadAllocatedMemoryEnabled = true
        for (size in listOf(1000, 10000, 30000)) {
            val items = libraryFixture(size)
            val metas = items.filterIndexed { i, _ -> i % 4 == 0 }
                .associate { it.key to LibraryItemMeta(it.key, 11) }
            val order = items.take(size / 2).map { it.key }.reversed()
            val query = LibraryQuery(searchQuery = "Playlist", sortOption = LibrarySortOption.ALPHABETICAL)
            val request = LibraryDisplayRequest(items, metas, emptySet(), order, query)
            repeat(8) { sink = legacySelectLibraryItems(items, metas, emptySet(), order, query); sink = request.select() }
            val baselineMs = mutableListOf<Double>()
            val workerEndToEndMs = mutableListOf<Double>()
            val baselineCallerCpuMs = mutableListOf<Double>()
            val workerCallerCpuMs = mutableListOf<Double>()
            val baselineCallerBytes = mutableListOf<Long>()
            val workerCallerBytes = mutableListOf<Long>()
            Executors.newSingleThreadExecutor { Thread(it, "synthetic-ui") }.asCoroutineDispatcher().use { ui ->
                repeat(20) { round ->
                    suspend fun baseline() = withContext(ui) {
                        val thread = Thread.currentThread().threadId()
                        val cpu = bean.currentThreadCpuTime
                        val allocated = bean.getThreadAllocatedBytes(thread)
                        baselineMs += measureNanoTime {
                            sink = legacySelectLibraryItems(items, metas, emptySet(), order, query)
                        } / 1e6
                        baselineCallerCpuMs += (bean.currentThreadCpuTime - cpu) / 1e6
                        baselineCallerBytes += bean.getThreadAllocatedBytes(thread) - allocated
                    }
                    suspend fun worker() = withContext(ui) {
                        val thread = Thread.currentThread().threadId()
                        val cpu = bean.currentThreadCpuTime
                        val allocated = bean.getThreadAllocatedBytes(thread)
                        val start = System.nanoTime()
                        val inputs = Channel<LibraryDisplayRequest>(Channel.CONFLATED)
                        val done = CompletableDeferred<List<LibraryItem>>()
                        val job = launch {
                            collectLibraryResults(inputs.receiveAsFlow(), { it === request }, { it.select() }, { done.complete(it) })
                        }
                        inputs.send(request)
                        sink = done.await()
                        job.cancelAndJoin()
                        workerEndToEndMs += (System.nanoTime() - start) / 1e6
                        workerCallerCpuMs += (bean.currentThreadCpuTime - cpu) / 1e6
                        workerCallerBytes += bean.getThreadAllocatedBytes(thread) - allocated
                    }
                    if (round % 2 == 0) { baseline(); worker() } else { worker(); baseline() }
                    if (round < 5) {
                        baselineMs.clear(); workerEndToEndMs.clear()
                        baselineCallerCpuMs.clear(); workerCallerCpuMs.clear()
                        baselineCallerBytes.clear(); workerCallerBytes.clear()
                    }
                }
            }
            println("{\"size\":$size,\"baseline_ms\":$baselineMs,\"worker_end_to_end_ms\":$workerEndToEndMs," +
                "\"baseline_caller_cpu_ms\":$baselineCallerCpuMs,\"worker_caller_cpu_ms\":$workerCallerCpuMs," +
                "\"baseline_caller_allocated_bytes\":$baselineCallerBytes,\"worker_caller_allocated_bytes\":$workerCallerBytes}")
        }
    }
}
