package com.alananasss.kittytune.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerCoverTest {
    /** What is drawn under the player is watched from before the player exists: a pull must be heard all the same. */
    @Test
    fun aPullIsHeardByWhoWatchedBeforeThePlayerExisted() = runTest(UnconfinedTestDispatcher()) {
        PlayerCover.pulled = null
        val still = mutableListOf<Boolean>()
        val watcher = launch { snapshotFlow { (PlayerCover.pulled?.value ?: 0f) == 0f }.collect { still += it } }
        val pull = Animatable(0f)
        PlayerCover.pulled = pull
        Snapshot.sendApplyNotifications()
        pull.snapTo(0.2f)
        Snapshot.sendApplyNotifications()
        watcher.cancel()
        PlayerCover.pulled = null
        assertEquals(listOf(true, false), still)
    }
}
