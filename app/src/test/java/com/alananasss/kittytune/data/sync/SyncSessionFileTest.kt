package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncSessionFileTest {
 @Test fun restartRetainsSuspensionAndRotatedIdentity() {
        val dir=java.nio.file.Files.createTempDirectory("sync-session-state").toFile()
        try { val file=java.io.File(dir,"session"); val state=SyncSessionState("new-account-session",true)
            SyncSessionFile(file).write(state); assertEquals(state,SyncSessionFile(file).read())
            SyncSessionFile(file).write(state.copy(paused=false)); assertFalse(SyncSessionFile(file).read()!!.paused)
        } finally { dir.deleteRecursively() }
    }
    @Test(expected=IllegalStateException::class) fun corruptCheckpointDoesNotResumeAnOldSession() {
        val file=java.io.File.createTempFile("sync-session", ".txt")
        try { file.writeText("invalid"); SyncSessionFile(file).read() } finally { file.delete() }
    }
}
