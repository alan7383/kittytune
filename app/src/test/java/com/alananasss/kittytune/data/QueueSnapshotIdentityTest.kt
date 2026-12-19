package com.alananasss.kittytune.data

import org.junit.Assert.*
import org.junit.Test

class QueueSnapshotIdentityTest {
    @Test fun unchangedQueueDoesNotHideMetadataOrOrderChanges() {
        data class Song(val id: Int, val title: String)
        val a = Song(1, "A")
        val b = Song(2, "B")
        val queue = listOf(a, b, a)
        assertTrue(sameQueueEntries(queue, queue.toList()))
        assertFalse(sameQueueEntries(queue, listOf(a, a, b)))
        assertFalse(sameQueueEntries(queue, listOf(a, b.copy(title = "Updated"), a)))
        assertFalse(sameQueueEntries(queue, listOf(a, b)))
    }
}
