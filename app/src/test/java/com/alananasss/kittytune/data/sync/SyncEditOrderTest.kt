package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncEditOrderTest {
 @Test fun latestSameDeviceEditWinsRegardlessOfArrival() {
  assertTrue(syncEditBeats(100,"phone",2,100,"phone",1))
  assertFalse(syncEditBeats(100,"phone",1,100,"phone",2))
 }
 @Test fun deviceTieBreakAndTimeRemainCompatible() {
  assertTrue(syncEditBeats(100,"z",1,100,"a",100))
  assertFalse(syncEditBeats(99,"z",100,100,"a",1))
 }
}
