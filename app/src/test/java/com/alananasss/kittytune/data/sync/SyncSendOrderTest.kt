package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncSendOrderTest {
    @Test fun checkJournal() {
        val file = java.io.File.createTempFile("sync", ".jsonl")
        try {
            val journal = SyncJournal(file)
            fun event(seq: Long, kind: String = SyncKinds.LISTEN) = SyncEvent("a", seq, 123, kind, "{}")
            journal.append(listOf(event(3), event(1), event(2)))
            assertEquals(listOf(event(1)), journal.eventsToSend(emptyMap(), limit = 1))
            assertEquals(listOf(event(2)), journal.eventsToSend(mapOf("a" to 1L), limit = 1))
            journal.append(listOf(event(4)))
            assertEquals(listOf(event(4)), journal.eventsToSend(mapOf("a" to 3L)))
            assertTrue(journal.eventsToSend(emptyMap(), "a").isEmpty())
            journal.clear()
            assertTrue(journal.eventsToSend(emptyMap()).isEmpty())
        } finally {
            file.delete()
        }
    }
}
