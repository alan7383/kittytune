package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncListenRecoveryTest {
    @Test fun checkJournal() {
        val file = java.io.File.createTempFile("sync", ".jsonl")
        try {
            val journal = SyncJournal(file)
            fun event(seq: Long, kind: String = SyncKinds.LISTEN) = SyncEvent("a", seq, 123, kind, "{}")
            journal.append(listOf(event(1), event(2, SyncKinds.LIKE), event(3), event(4)))
            assertEquals(listOf("a#1", "a#3", "a#4"), journal.listenIds())
            assertEquals(0L, journal.payloadReads)
            assertEquals(listOf(event(3)), journal.listens(listOf("a#3", "a#2", "absent")))
            assertEquals(1L, journal.payloadReads)
        } finally {
            file.delete()
        }
    }
}
