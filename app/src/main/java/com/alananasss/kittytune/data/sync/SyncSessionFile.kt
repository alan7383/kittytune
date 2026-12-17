package com.alananasss.kittytune.data.sync

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal data class SyncSessionState(val deviceId: String, val paused: Boolean)
internal class SyncSessionFile(private val file: File) {
    fun read(): SyncSessionState? {
        if (!file.exists()) return null
        val parts=file.readText().trim().split('\n')
        check(parts.size == 2 && parts[0].isNotBlank() && parts[1] in listOf("paused","active")) { "Invalid sync session checkpoint" }
        return SyncSessionState(parts[0],parts[1] == "paused")
    }
    fun write(state: SyncSessionState) {
        require(state.deviceId.isNotBlank() && '\n' !in state.deviceId)
        file.parentFile?.mkdirs()
        val temp=File.createTempFile("sync-session-", ".tmp",file.parentFile)
        try {
            FileOutputStream(temp).use { it.write((state.deviceId+"\n"+if(state.paused) "paused" else "active").toByteArray(Charsets.UTF_8)); it.fd.sync() }
            Files.move(temp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        } finally { temp.delete() }
    }
}
