package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncSequenceTest {
 @Test fun clearAndRestartCannotReuseAnEventId() {
  assertEquals(401L,nextSyncSequence(0,400)); assertEquals(403L,nextSyncSequence(402,400))
 }
 @Test fun recoveryUsesTheHigherDurableValue() { assertEquals(701L,nextSyncSequence(700,400)) }
 @Test(expected=IllegalStateException::class) fun exhaustionCannotWrapNegative() { nextSyncSequence(Long.MAX_VALUE,0) }
}
