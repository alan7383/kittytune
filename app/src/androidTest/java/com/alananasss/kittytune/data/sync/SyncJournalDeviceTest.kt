package com.alananasss.kittytune.data.sync

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import com.google.gson.Gson
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SyncJournalDeviceTest {
    @Test fun unicodeJournalReopensAndAppendsAfterAnInterruptedTail() {
        runBlocking(Dispatchers.IO) {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val file = File.createTempFile("sync-journal-test-", ".jsonl", context.cacheDir)
            try {
                val gson = Gson()
                val first = SyncEvent("phone", 1, 1, SyncKinds.LISTEN, "{\"title\":\"caffè 🐱 中文\"}")
                file.writeText(gson.toJson(first) + "\n{interrupted")
                val second = first.copy(seq = 2, kind = SyncKinds.LIKE)
                SyncJournal(file).append(listOf(second))
                val reopened = SyncJournal(file)
                assertEquals(listOf(first, second), reopened.all())
                assertEquals(listOf(first), reopened.ofKind(SyncKinds.LISTEN))
                assertEquals(listOf(second), reopened.eventsToSend(mapOf("phone" to 1L), "desktop"))
            } finally { file.delete() }
        }
    }

    @Test fun acknowledgedHistoryIsNotMaterializedForAnEmptyExchange() {
        runBlocking(Dispatchers.IO) {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val file = File.createTempFile("sync-journal-test-", ".jsonl", context.cacheDir)
            try {
                val events = (1L..600).map { SyncEvent("phone", it, it, SyncKinds.LIKE, "{\"trackId\":$it}") }
                SyncJournal(file).append(events)
                val reopened = SyncJournal(file)
                assertEquals(events.take(500), reopened.eventsToSend(emptyMap(), "desktop"))
                val before = reopened.payloadReads
                assertTrue(reopened.eventsToSend(mapOf("phone" to 600L), "desktop").isEmpty())
                assertEquals(before, reopened.payloadReads)
                assertEquals(600, reopened.countKinds(setOf(SyncKinds.LIKE)))
                assertEquals(before, reopened.payloadReads)
            } finally { file.delete() }
        }
    }
}
