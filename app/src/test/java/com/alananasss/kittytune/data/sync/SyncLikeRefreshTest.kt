package com.alananasss.kittytune.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncLikeRefreshTest {
 @Test fun relikeUpdatesAnExistingFavorite() { assertTrue(syncLikeNeedsRefresh(true,100,200)) }
 @Test fun unchangedAndUndatedEventsDoNotCauseRepeatedWrites() {
  assertFalse(syncLikeNeedsRefresh(true,200,200)); assertFalse(syncLikeNeedsRefresh(true,200,0))
  assertTrue(syncLikeNeedsRefresh(false,null,0))
 }
}
