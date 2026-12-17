package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncHistoricalTimeTest {
 @Test fun unknownDatesCannotOutrankAnUnlike() {
  assertEquals(0L,historicalSyncTime(null,1000)); assertEquals(0L,historicalSyncTime(2000,1000))
  assertEquals(50L,historicalSyncTime(50,1000)); assertTrue(historicalSyncTime(null,1000)<75)
 }
}
