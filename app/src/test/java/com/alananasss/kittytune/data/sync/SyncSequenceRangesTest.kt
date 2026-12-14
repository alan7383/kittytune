package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncSequenceRangesTest {
 @Test fun aHoleDoesNotHideTheFollowingPages() {
  val received=(2L..501L).map { "phone" to it }
  val ranges=syncSequenceRanges(received)
  assertFalse(syncRangeContains(ranges["phone"],1)); assertTrue(syncRangeContains(ranges["phone"],501))
  val next=(1L..1001L).filterNot { syncRangeContains(ranges["phone"],it) }.take(500)
  assertEquals(1L,next.first()); assertEquals(1000L,next.last()); assertEquals(500,next.size)
 }
 @Test fun acknowledgementsAreScopedToTheirOrigin() {
  val ranges=syncSequenceRanges(listOf("a" to 1L,"b" to 3L,"a" to 2L))
  assertEquals(listOf(SyncSeqRange(1,2)),ranges["a"]); assertFalse(syncRangeContains(ranges["b"],2))
 }
 @Test fun malformedRangesDoNotAcknowledgeAnything() {
  assertFalse(syncRangeContains(listOf(SyncSeqRange(9,2),SyncSeqRange(-1,5)),3))
 }
}
