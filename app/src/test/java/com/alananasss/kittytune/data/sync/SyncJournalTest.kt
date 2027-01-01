package com.alananasss.kittytune.data.sync

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonSerializer
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SyncJournalTest {
    @get:Rule val temporary = TemporaryFolder()
    private val gson = Gson()
    private fun file() = File(temporary.root, "journal.jsonl")
    private fun event(seq: Long, device: String = "phone", kind: String = SyncKinds.LISTEN) =
        SyncEvent(device, seq, 123L, kind, "{\"text\":\"caffè 🐱 中文 \\n $seq\"}")

    @Test fun disabledFavoritesAreHeldBackBeforePagingWithoutSuppressingListens() {
        val journal = SyncJournal(file())
        journal.append(listOf(event(1, kind = SyncKinds.LIKE), event(2, kind = SyncKinds.PLAYLIST_LIKE), event(3)))
        val before = journal.payloadReads
        assertEquals(listOf(event(3)), journal.eventsToSend(emptyMap(), limit = 1, includeFavorites = false))
        assertEquals(before + 1, journal.payloadReads)
        val received = mapOf("phone" to listOf(SyncSeqRange(3, 3)))
        assertEquals(listOf(1L, 2L), journal.eventsToSend(emptyMap(), peerRanges = received).map { it.seq })
    }

    @Test fun `legacy unicode corrupt lines duplicates and unfinished tail retain first valid events`() {
        val first = event(1)
        val second = event(2, kind = SyncKinds.LIKE)
        file().writeText(gson.toJson(first) + "\r\n{bad\n" + gson.toJson(first.copy(payload = "different")) + "\n" + gson.toJson(second))
        val journal = SyncJournal(file())
        assertEquals(listOf(first, second), journal.all())
        journal.append(listOf(event(3)))
        assertEquals(listOf(first, second, event(3)), SyncJournal(file()).all())
        assertEquals(3L, journal.maxSequences()["phone"])
    }

    @Test fun `kind queries and counts do not read unrelated payloads`() {
        val journal = SyncJournal(file())
        journal.append(listOf(event(1), event(2, kind = SyncKinds.LIKE), event(3, kind = "future")))
        val before = journal.payloadReads
        assertEquals(1, journal.countKinds(setOf(SyncKinds.LIKE)))
        assertEquals(before, journal.payloadReads)
        assertEquals(listOf(event(2, kind = SyncKinds.LIKE)), journal.ofKind(SyncKinds.LIKE))
        assertEquals(before + 1, journal.payloadReads)
    }

    @Test fun `indexed outgoing batches match existing merge policy with gaps ties and unknown kinds`() {
        val events = listOf(event(8, "tablet"), event(2), event(1), event(3, "desktop"), event(1, "tablet", "future"))
        val journal = SyncJournal(file())
        journal.append(events)
        for (limit in listOf(0, 1, 3, 500)) for (peer in listOf(null, "phone", "desktop")) {
            val marks = mapOf("tablet" to 1L, "phone" to 1L)
            val before = journal.payloadReads
            val expected = SyncMerge.eventsToSend(events, marks, peer, limit)
            assertEquals(expected, journal.eventsToSend(marks, peer, limit))
            assertEquals(before + expected.size, journal.payloadReads)
        }
    }

    @Test fun `snapshots remain detached after append and clear`() {
        val journal = SyncJournal(file())
        journal.append(listOf(event(1)))
        val snapshot = journal.all()
        journal.append(listOf(event(2)))
        journal.clear()
        assertEquals(listOf(event(1)), snapshot)
        assertTrue(journal.all().isEmpty())
        assertFalse(journal.contains("phone#1"))
        assertTrue(journal.maxSequences().isEmpty())
        journal.append(listOf(event(1)))
        assertEquals(snapshot, SyncJournal(file()).all())
    }

    @Test fun `failed append does not publish metadata or consume a sequence`() {
        val journal = SyncJournal(file())
        journal.append(listOf(event(1)))
        file().delete()
        file().mkdir()
        try { journal.append(listOf(event(2))); fail("expected write failure") } catch (_: IOException) { }
        assertEquals(1, journal.size())
        assertEquals(1L, journal.maxSequences()["phone"])
        assertFalse(journal.contains("phone#2"))
    }

    @Test fun `invalid records do not poison reload or marks`() {
        val records = listOf(event(1), event(2).copy(payload = " "), event(3).copy(deviceId = ""), event(4).copy(kind = ""))
        file().writeText(records.joinToString("\n") { gson.toJson(it) })
        val journal = SyncJournal(file())
        assertEquals(listOf(event(1)), journal.all())
        assertEquals(mapOf("phone" to 1L), journal.maxSequences())
    }

    @Test fun `external read failure surfaces instead of silently returning an incomplete snapshot`() {
        val journal = SyncJournal(file())
        journal.append(listOf(event(1)))
        file().writeText("")
        try { journal.all(); fail("expected truncated journal failure") } catch (_: IOException) { }
    }

    @Test fun `mid batch serialization failure rolls the file back before publishing any event`() {
        val failingGson = GsonBuilder().registerTypeAdapter(SyncEvent::class.java,
            JsonSerializer<SyncEvent> { value, _, _ ->
                if (value.seq == 3L) throw IllegalStateException("injected serialization failure")
                gson.toJsonTree(value)
            }).create()
        val journal = SyncJournal(file(), failingGson)
        journal.append(listOf(event(1)))
        val before = file().readBytes()
        try { journal.append(listOf(event(2), event(3))); fail("expected failure") }
        catch (_: IllegalStateException) { }
        assertArrayEquals(before, file().readBytes())
        assertEquals(1, journal.size())
        assertFalse(journal.contains("phone#2"))
        journal.append(listOf(event(2)))
        assertEquals(listOf(event(1), event(2)), SyncJournal(file()).all())
    }

    @Test fun `large multibyte records cross scan buffers without shifting later offsets`() {
        val first = event(1).copy(payload = "中文 🐱".repeat(20_000))
        file().writeText(Gson().toJson(first) + "\n" + Gson().toJson(event(2)) + "\n")
        val journal = SyncJournal(file())
        assertEquals(listOf(first, event(2)), journal.all())
        journal.append(listOf(event(3)))
        assertEquals(listOf(first, event(2), event(3)), SyncJournal(file()).all())
    }

    @Test fun `all legacy line separators including CRLF across a scan boundary remain readable`() {
        val first = event(1)
        val json = gson.toJson(first)
        val padding = " ".repeat(65_535 - json.toByteArray(Charsets.UTF_8).size)
        file().writeText(json + padding + "\r\n" + gson.toJson(event(2)) + "\r" + gson.toJson(event(3)) + "\n")
        assertEquals(listOf(first, event(2), event(3)), SyncJournal(file()).all())
    }
}
