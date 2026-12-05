package com.alananasss.kittytune.data.sync

import com.google.gson.Gson
import java.io.File
import java.lang.management.ManagementFactory
import kotlin.system.measureNanoTime

/** Separate JVMs keep each retained-heap observation independent of the other implementation. */
object JournalBenchmark {
    private val gson = Gson()
    @Volatile private var retained: Any? = null
    private class Legacy(file: File) {
        val events = ArrayList<SyncEvent>()
        val ids = HashSet<String>()
        val sequences = HashMap<String, Long>()
        init {
            file.forEachLine { line ->
                val event = runCatching { gson.fromJson(line, SyncEvent::class.java) }.getOrNull()
                if (event?.isWellFormed == true && ids.add(event.id)) {
                    events.add(event)
                    sequences[event.deviceId] = maxOf(sequences[event.deviceId] ?: 0L, event.seq)
                }
            }
        }
    }
    private fun fixture(file: File) {
        file.bufferedWriter().use { out ->
            repeat(20_000) { i ->
                val payload = gson.toJson(mapOf("trackId" to i.toLong(), "text" to "synthetic café 中文 🐱 metadata ".repeat(if (i % 4 == 0) 250 else 15)))
                out.append(gson.toJson(SyncEvent("phone", i + 1L, 123L, if (i % 4 == 0) SyncKinds.LIKE else SyncKinds.LISTEN, payload)))
                out.append('\n')
            }
        }
    }
    private fun heap(): Long {
        repeat(3) { System.gc(); Thread.sleep(100) }
        return ManagementFactory.getMemoryMXBean().heapMemoryUsage.used
    }
    @JvmStatic fun main(args: Array<String>) {
        val variant = args[0]
        val file = File(args[1])
        fixture(file)
        val baseline = heap()
        val allocations = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        allocations.isThreadAllocatedMemoryEnabled = true
        val thread = Thread.currentThread().threadId()
        val beforeAllocation = allocations.getThreadAllocatedBytes(thread)
        val coldNanos = measureNanoTime {
            retained = if (variant == "legacy") Legacy(file) else SyncJournal(file).also { check(it.size() == 20_000) }
        }
        val coldAllocated = allocations.getThreadAllocatedBytes(thread) - beforeAllocation
        val retainedBytes = heap() - baseline
        val legacy = retained as? Legacy
        val indexed = retained as? SyncJournal
        val marks = mapOf("phone" to 19_990L)
        fun delta(): List<SyncEvent> = legacy?.let { SyncMerge.eventsToSend(it.events.toList(), marks, "desktop") }
            ?: indexed!!.eventsToSend(marks, "desktop")
        val expected = (19_991L..20_000L).toList()
        repeat(5) { check(delta().map { it.seq } == expected) }
        val timings = List(15) { measureNanoTime { check(delta().map { it.seq } == expected) } }.sorted()
        val beforeReads = indexed?.payloadReads ?: 0L
        val outgoing = delta()
        check(outgoing.map { it.seq } == expected)
        val payloadReads = indexed?.let { it.payloadReads - beforeReads }
        if (indexed != null) check(payloadReads == 10L)
        println("variant=$variant events=20000 journalBytes=${file.length()} coldMs=${coldNanos / 1e6} coldAllocatedBytes=$coldAllocated retainedHeapDeltaBytes=$retainedBytes deltaMedianMs=${timings[7] / 1e6} selectedEvents=${outgoing.size} indexedPayloadReads=$payloadReads")
        println("scope=synthetic JVM component; forced-GC retained heap estimate; not Android PSS or whole-app startup; retained class=${retained!!::class.java.simpleName}")
    }
}
