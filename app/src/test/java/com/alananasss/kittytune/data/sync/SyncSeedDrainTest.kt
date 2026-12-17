package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncSeedDrainTest {
 @Test fun drainsMoreThanTwoBatches() = kotlinx.coroutines.runBlocking {
  var remaining=1250; var calls=0
  drainSyncSeedBatches { calls++; val size=minOf(400,remaining); remaining-=size; size }
  assertEquals(0,remaining); assertEquals(5,calls)
 }
 @Test fun stopsWhenPersistenceMakesNoProgress() = kotlinx.coroutines.runBlocking {
  var calls=0; drainSyncSeedBatches { calls++; 0 }; assertEquals(1,calls)
 }
}
