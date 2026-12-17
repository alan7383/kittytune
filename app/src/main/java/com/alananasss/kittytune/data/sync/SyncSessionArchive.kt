package com.alananasss.kittytune.data.sync

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal fun archiveSyncJournal(file: File): File? {
    if (!file.exists()) return null
    val directory = File(file.parentFile, "sync-session-archives")
    check(directory.isDirectory || directory.mkdirs()) { "Cannot create sync archive" }
    val target = File(directory, "${java.util.UUID.randomUUID()}.jsonl")
    Files.move(file.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
    return target
}
