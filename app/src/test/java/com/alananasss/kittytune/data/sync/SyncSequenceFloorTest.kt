package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncSequenceFloorTest {
 @Test fun highWaterMarkSurvivesFreshInstances() {
  val dir=java.nio.file.Files.createTempDirectory("sync-floor").toFile()
  try { val file=java.io.File(dir,"floor"); SyncSequenceFloor(file).save(400)
   SyncSequenceFloor(file).save(3); assertEquals(400L,SyncSequenceFloor(file).read())
   assertEquals(401L,nextSyncSequence(0,SyncSequenceFloor(file).read()))
  } finally { dir.deleteRecursively() }
 }
 @Test(expected=NumberFormatException::class) fun corruptFloorCannotSilentlyResetIdentity() {
  val file=java.io.File.createTempFile("sync-floor", ".txt")
  try { file.writeText("corrupt"); SyncSequenceFloor(file).read() } finally { file.delete() }
 }
}
