package com.alananasss.kittytune.data.network

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** One IO consumer owns both the FIFO and the JSONL file, including the initial restore. */
internal class TelemetryJournal(
    scope: CoroutineScope,
    private val file: File,
    private val limit: Int,
    private val changed: (Int) -> Unit,
    private val failed: (Exception) -> Unit,
) {
    class Entry(val json: String)

    private val queue = ArrayDeque<Entry>()
    private val commands = Channel<() -> Unit>(Channel.UNLIMITED)
    private var dirty = false
    private var discarded = 0

    init {
        scope.launch {
            try {
                if (file.exists()) file.forEachLine { line ->
                    if (line.isNotBlank()) add(Entry(line))
                }
            } catch (e: Exception) {
                failed(e)
            }
            changed(queue.size)
            for (command in commands) command()
        }
    }

    private fun add(entry: Entry) {
        queue.addLast(entry)
        if (queue.size > limit) {
            queue.removeFirst()
            discarded++
        }
    }

    private fun persist(extra: String? = null) {
        changed(queue.size)
        try {
            if (extra != null && !dirty && discarded < 128) {
                // Older files have no final newline.
                file.appendText(if (file.length() == 0L) extra else "\n$extra")
            } else {
                val temp = File(file.parentFile, file.name + ".tmp")
                temp.bufferedWriter().use { out ->
                    queue.forEachIndexed { index, entry ->
                        if (index > 0) out.write("\n")
                        out.write(entry.json)
                    }
                }
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                discarded = 0
            }
            dirty = false
        } catch (e: Exception) {
            dirty = true
            failed(e)
        }
    }

    fun enqueue(json: String) {
        commands.trySend {
            add(Entry(json))
            persist(json)
        }.getOrThrow()
    }

    fun clear() {
        commands.trySend {
            queue.clear()
            persist()
        }.getOrThrow()
    }

    suspend fun batch(size: Int): List<Entry> {
        val result = CompletableDeferred<List<Entry>>()
        commands.send { result.complete(queue.take(size)) }
        return result.await()
    }

    fun acknowledge(sent: List<Entry>) {
        commands.trySend {
            // Clear or overflow may have replaced the head during the HTTP call.
            val start = sent.indexOfFirst { it === queue.firstOrNull() }
            if (start >= 0) {
                repeat(sent.size - start) { queue.removeFirst() }
                persist()
            }
        }.getOrThrow()
    }
}
