package com.alananasss.kittytune.data.sync

import com.google.gson.Gson
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

/** The JSONL file owns payloads; this index retains only identity, kind and byte ranges. */
internal class SyncJournal(private val file: File, private val gson: Gson = Gson()) {
    private data class Record(
        val deviceId: String, val seq: Long, val kind: String,
        val offset: Long, val length: Int, val wellFormed: Boolean,
    )

    private val records = LinkedHashMap<String, Record>()
    private val sequences = HashMap<String, Long>()
    private var loaded = false
    // Reuse record references across pages. Payloads remain on disk.
    private var sendOrder: List<Record>? = null
    internal var payloadReads: Long = 0
        private set

    @Synchronized fun load() {
        if (loaded) return
        sendOrder = null
        records.clear()
        sequences.clear()
        if (file.exists()) file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            val line = LineBuffer()
            var position = 0L
            var lineStart = 0L
            var skipLf = false
            fun accept() {
                val event = runCatching { gson.fromJson(line.text(), SyncEvent::class.java) }.getOrNull()
                if (event?.isWellFormed == true) index(event, lineStart, line.size())
                line.reset()
            }
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                var start = 0
                for (i in 0 until count) {
                    val value = buffer[i]
                    if (skipLf) {
                        skipLf = false
                        if (value == '\n'.code.toByte()) {
                            lineStart = position + i + 1
                            start = i + 1
                            continue
                        }
                    }
                    if (value == '\n'.code.toByte() || value == '\r'.code.toByte()) {
                        line.write(buffer, start, i - start)
                        accept()
                        lineStart = position + i + 1
                        start = i + 1
                        skipLf = value == '\r'.code.toByte()
                    }
                }
                line.write(buffer, start, count - start)
                position += count
            }
            if (line.size() > 0) accept()
        }
        loaded = true
    }

    private fun index(event: SyncEvent, offset: Long, length: Int) {
        if (records.containsKey(event.id)) return
        sendOrder = null
        records[event.id] = Record(event.deviceId, event.seq, event.kind, offset, length, event.isWellFormed && event.kind != "local_cleared_listen")
        sequences[event.deviceId] = maxOf(sequences[event.deviceId] ?: Long.MIN_VALUE, event.seq)
    }

    @Synchronized fun contains(id: String): Boolean { load(); return records.containsKey(id) }
    @Synchronized fun size(): Int { load(); return records.size }
    @Synchronized fun maxSequences(): Map<String, Long> { load(); return sequences.toMap() }
    @Synchronized fun countKinds(kinds: Set<String>): Int { load(); return records.values.count { it.kind in kinds } }

    // Materialize detached snapshots while holding the lock: appends or clear cannot invalidate
    // byte ranges while reading, and callers keep their snapshot after the file is cleared.
    @Synchronized fun all(): List<SyncEvent> { load(); return read(records.values) }
    @Synchronized fun listenIds(): List<String> {
        load()
        return records.entries.mapNotNull { (id, record) -> id.takeIf { record.kind == SyncKinds.LISTEN } }
    }

    @Synchronized fun listens(ids: List<String>): List<SyncEvent> {
        load()
        return read(ids.mapNotNull { records[it]?.takeIf { row -> row.kind == SyncKinds.LISTEN } })
    }

    /** The events of [kind] whose id is not in [known]; the others are not even read from the file. */
    @Synchronized fun ofKindExcept(kind: String, known: Set<String>): List<SyncEvent> {
        load()
        return read(records.entries.filter { it.value.kind == kind && it.key !in known }.map { it.value })
    }

    @Synchronized fun ofKind(kind: String): List<SyncEvent> { load(); return read(records.values.filter { it.kind == kind }) }

    @Synchronized fun ranges(): Map<String, List<SyncSeqRange>> {
        load()
        return syncSequenceRanges(records.values.map { it.deviceId to it.seq })
    }

    @Synchronized fun eventsToSend(
        peerMarks: Map<String, Long>, peerDeviceId: String? = null,
        limit: Int = SyncMerge.MAX_EVENTS_PER_EXCHANGE,
        peerRanges: Map<String, List<SyncSeqRange>> = emptyMap(),
        includeFavorites: Boolean = true,
        includePlaylists: Boolean = true,
    ): List<SyncEvent> {
        load()
        require(limit >= 0)
        val eligible: (Record) -> Boolean = {
            it.wellFormed && it.deviceId != peerDeviceId &&
                (includeFavorites || (it.kind != SyncKinds.LIKE && it.kind != SyncKinds.PLAYLIST_LIKE)) &&
                (includePlaylists || it.kind != SyncKinds.PLAYLIST) &&
                it.seq > (peerMarks[it.deviceId] ?: 0L) &&
                !syncRangeContains(peerRanges[it.deviceId], it.seq)
        }
        val ordered = sendOrder
        val selected = if (ordered != null) {
            ordered.asSequence().filter(eligible).take(limit).toList()
        } else {
            val order = compareBy<Record>({ it.deviceId }, { it.seq })
            val first = records.values.asSequence().filter(eligible).take(if (limit == Int.MAX_VALUE) limit else limit + 1).toList()
            if (first.size <= limit) first.sortedWith(order) else {
                val snapshot = records.values.sortedWith(order)
                sendOrder = snapshot
                snapshot.asSequence().filter(eligible).take(limit).toList()
            }
        }
        return read(selected)
    }

    private fun read(selected: Collection<Record>): List<SyncEvent> {
        if (selected.isEmpty()) return emptyList()
        return RandomAccessFile(file, "r").use { input ->
            selected.map { record ->
                val bytes = ByteArray(record.length)
                input.seek(record.offset)
                input.readFully(bytes)
                val event = gson.fromJson(String(bytes, Charsets.UTF_8), SyncEvent::class.java)
                    ?: throw java.io.IOException("Missing sync event at ${record.offset}")
                payloadReads++
                event
            }
        }
    }

    /** Publish index entries only after the complete batch is durable. */
    @Synchronized fun append(batch: List<SyncEvent>) {
        if (batch.isEmpty()) return
        load()
        file.parentFile?.mkdirs()
        val appended = ArrayList<Record>(batch.size)
        RandomAccessFile(file, "rw").use { output ->
            val originalSize = output.length()
            try {
                if (originalSize > 0) {
                    output.seek(originalSize - 1)
                    if (output.read() != '\n'.code) output.write('\n'.code)
                }
                for (event in batch) {
                    val bytes = gson.toJson(event).toByteArray(Charsets.UTF_8)
                    val offset = output.filePointer
                    output.write(bytes)
                    output.write('\n'.code)
                    appended.add(Record(event.deviceId, event.seq, event.kind, offset, bytes.size, event.isWellFormed))
                }
                output.fd.sync()
            } catch (failure: Exception) {
                try { output.setLength(originalSize); output.fd.sync() }
                catch (rollback: Exception) { loaded = false; failure.addSuppressed(rollback) }
                throw failure
            }
        }
        batch.forEachIndexed { i, event ->
            val record = appended[i]
            index(event, record.offset, record.length)
        }
    }

    /** Preserve sequence continuity without keeping listening data or losing offline likes. */
    @Synchronized fun clearListens(localId: String) {
        load()
        if (records.values.none { it.kind == SyncKinds.LISTEN }) return
        val tmp = File.createTempFile("listens-", ".tmp", file.absoluteFile.parentFile)
        try {
            RandomAccessFile(file, "r").use { input ->
                java.io.FileOutputStream(tmp).use { output ->
                    val writer = output.bufferedWriter(Charsets.UTF_8)
                    for (record in records.values) {
                        if (record.kind == SyncKinds.LISTEN) {
                            // Older peers ignore unknown kinds but still advance their cursor.
                            val kind = if (record.deviceId == localId) "cleared_listen" else "local_cleared_listen"
                            writer.write(gson.toJson(SyncEvent(record.deviceId, record.seq, 0, kind, "{}")))
                        } else {
                            val bytes = ByteArray(record.length)
                            input.seek(record.offset)
                            input.readFully(bytes)
                            writer.write(String(bytes, Charsets.UTF_8))
                        }
                        writer.newLine()
                    }
                    writer.flush()
                    output.fd.sync()
                }
            }
            Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            loaded = false
            load()
        } finally {
            tmp.delete()
        }
    }

    @Synchronized fun clear() {
        Files.deleteIfExists(file.toPath())
        sendOrder = null
        records.clear()
        sequences.clear()
        loaded = true
    }

    /** Decode directly from the reusable line buffer instead of copying each complete record. */
    private class LineBuffer : ByteArrayOutputStream() {
        fun text(): String = String(buf, 0, count, Charsets.UTF_8)
    }
}
