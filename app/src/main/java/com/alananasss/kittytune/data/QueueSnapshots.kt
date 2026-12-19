package com.alananasss.kittytune.data

import java.io.File
import java.io.Writer
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Metadata replacements count as changes even when the song IDs match. */
internal fun sameQueueEntries(previous: List<*>, current: List<*>): Boolean =
    previous.size == current.size && previous.indices.all { previous[it] === current[it] }

/** Pure-JVM atomic replacement so both Android runtime and JVM persistence tests exercise the same write path. */
internal fun writeQueueAtomically(file: File, write: (Writer) -> Unit) {
    val parent = file.parentFile ?: throw IllegalStateException("Queue file has no parent directory: $file")
    parent.mkdirs()
    val temp = File(parent, file.name + ".tmp")
    try {
        temp.outputStream().use { output ->
            val writer = output.bufferedWriter(Charsets.UTF_8)
            write(writer)
            writer.flush()
            output.fd.sync()
        }
        try {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    } finally {
        temp.delete()
    }
}
