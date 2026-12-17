package com.alananasss.kittytune.data.sync

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal class SyncSequenceFloor(private val file: File) {
    @Volatile private var cached: Long? = null

    fun read(): Long {
        cached?.let { return it }
        val value = if (file.exists()) file.readText().trim().toLong().also { check(it >= 0L) } else 0L
        cached = value
        return value
    }

    fun save(value: Long) {
        val next = maxOf(value, read())
        file.parentFile?.mkdirs()
        val temp = File.createTempFile("sync-sequence-", ".tmp", file.parentFile)
        try {
            FileOutputStream(temp).use { it.write(next.toString().toByteArray(Charsets.UTF_8)); it.fd.sync() }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            cached = next
        } finally {
            temp.delete()
        }
    }

    fun reset() {
        cached = null
    }
}
