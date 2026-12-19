package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.network.TelemetryJournal
import java.io.File
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class TelemetryJournalTest {
    private fun journalTest(block: suspend (TelemetryJournal, File) -> Unit) = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File.createTempFile("events", ".jsonl")
        try {
            file.writeText("a\nb")
            val journal = TelemetryJournal(scope, file, 3, {}, { throw it })
            withTimeout(5000L) { block(journal, file) }
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            file.delete()
        }
    }

    @Test fun startupKeepsEarlyEnqueuesAndLegacyFileOrder() = journalTest { journal, file ->
        journal.enqueue("c")
        assertEquals(listOf("a", "b", "c"), journal.batch(3).map { it.json })
        assertEquals("a\nb\nc", file.readText())
    }

    @Test fun lateAckCannotDeleteNewEventsEvenWithIdenticalPayload() = journalTest { journal, file ->
        val old = journal.batch(2)
        journal.clear()
        journal.enqueue("a")
        journal.acknowledge(old)
        assertEquals(listOf("a"), journal.batch(2).map { it.json })
        assertEquals("a", file.readText())
    }

    @Test fun overflowDuringUploadOnlyRemovesSurvivingSentRows() = journalTest { journal, file ->
        val sent = journal.batch(2)
        journal.enqueue("c")
        journal.enqueue("d")
        journal.acknowledge(sent)
        assertEquals(listOf("c", "d"), journal.batch(3).map { it.json })
        assertEquals("c\nd", file.readText())
    }

    @Test fun recoveryAfterCompactionRespectsQueueLimit() = journalTest { journal, file ->
        repeat(260) { journal.enqueue(it.toString()) }
        val tail = listOf("257", "258", "259")
        assertEquals(tail, journal.batch(10).map { it.json })
        assertEquals(tail, file.readLines().takeLast(3))
        assertTrue(file.readLines().size < 131)
    }
}
