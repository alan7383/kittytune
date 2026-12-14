package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncSessionArchiveTest {
 @Test fun archiveRetainsOriginalBytesAndLeavesNoLiveJournal() {
  val dir=java.nio.file.Files.createTempDirectory("sync-session").toFile()
  try { val file=java.io.File(dir,"sync_log.jsonl"); val bytes="old account event\n".toByteArray(); file.writeBytes(bytes)
   val archived=archiveSyncJournal(file)!!; assertFalse(file.exists()); assertArrayEquals(bytes,archived.readBytes())
   assertNull(archiveSyncJournal(file))
  } finally { dir.deleteRecursively() }
 }
}
