package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncProjectionReplayTest {
 @Test fun disablingFavoritesDefersRatherThanAcknowledgesTheProjection() = kotlinx.coroutines.runBlocking {
  val replay = SyncProjectionReplay(); var applications = 0
  replay.apply(enabled = false) { applications++ }
  assertEquals(0, applications)
  replay.apply(enabled = true) { applications++ }
  replay.apply(enabled = true) { applications++ }
  assertEquals(1, applications)
 }

 @Test fun failedApplyRemainsDirty() = kotlinx.coroutines.runBlocking {
  val replay = SyncProjectionReplay(); var attempts = 0
  try { replay.apply { attempts++; error("database unavailable") } } catch (_: IllegalStateException) {}
  replay.apply { attempts++ }; replay.apply { attempts++ }
  assertEquals(2, attempts)
  replay.invalidate(); replay.apply { attempts++ }; assertEquals(3, attempts)
 }
 @Test fun cancellationDoesNotAcknowledgeProjection() = kotlinx.coroutines.runBlocking {
  val replay=SyncProjectionReplay(); var applied=false
  try { replay.apply { throw kotlinx.coroutines.CancellationException("cancel") } } catch (_: kotlinx.coroutines.CancellationException) {}
  replay.apply { applied=true }; assertTrue(applied)
 }
}
