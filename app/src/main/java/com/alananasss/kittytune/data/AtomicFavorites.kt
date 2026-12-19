package com.alananasss.kittytune.data

import java.io.File
import java.io.Writer
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal fun writeFavoritesAtomically(file: File, write: (Writer) -> Unit) {
    writeFavoriteBytes(file) { output ->
        val writer = output.bufferedWriter(Charsets.UTF_8)
        write(writer)
        writer.flush()
    }
}

private fun writeFavoriteBytes(file: File, write: (java.io.FileOutputStream) -> Unit) {
    val temp = File(file.parentFile, file.name + ".tmp")
    try {
        temp.outputStream().use { output ->
            write(output)
            output.fd.sync()
        }
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        temp.delete()
    }
}

// Only reuse bytes from a successful write in this process, under the repository file lock.
// Preserve a single atomic JSON file for backups and older app versions.
internal class FavoriteSnapshot<T : Any> {
    private var saved = emptyList<T>()
    private var bytes = 0L
    private var modified = 0L

    fun save(file: File, tracks: List<T>, encode: (List<T>, Writer) -> Unit) {
        val added = tracks.size - saved.size
        val reuse = saved.isNotEmpty() && added >= 0 &&
            file.length() == bytes && file.lastModified() == modified &&
            saved.indices.all { saved[it] === tracks[it + added] }
        if (reuse && added == 0) return
        if (reuse) {
            val prefix = java.io.StringWriter()
            encode(tracks.subList(0, added), prefix)
            val json = prefix.toString()
            check(json.startsWith('[') && json.endsWith(']'))
            writeFavoriteBytes(file) { output ->
                output.write(json.dropLast(1).toByteArray(Charsets.UTF_8))
                output.write(','.code)
                file.inputStream().use { input ->
                    check(input.read() == '['.code)
                    check(input.copyTo(output, 65536) == bytes - 1)
                }
            }
        } else {
            writeFavoritesAtomically(file) { encode(tracks, it) }
        }
        saved = tracks
        bytes = file.length()
        modified = file.lastModified()
    }
}

internal inline fun <T> insertLike(current: List<T>, item: T, crossinline stamp: (T) -> Long): List<T> {
    // Older imports may not be sorted. Keep the original stable ordering for ties.
    val result = ArrayList<T>(current.size + 1)
    result.add(item)
    result.addAll(current)
    if ((1 until result.size).any { stamp(result[it - 1]) < stamp(result[it]) }) {
        result.sortByDescending { stamp(it) }
    }
    return result
}
