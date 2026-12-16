package com.alananasss.kittytune.data

import java.io.File
import java.io.Writer
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal fun writeFavoritesAtomically(file: File, write: (Writer) -> Unit) {
    val temp = File(file.parentFile, file.name + ".tmp")
    try {
        temp.outputStream().use { output ->
            val writer = output.bufferedWriter(Charsets.UTF_8)
            write(writer)
            writer.flush()
            output.fd.sync()
        }
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        temp.delete()
    }
}
