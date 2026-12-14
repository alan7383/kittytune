package com.alananasss.kittytune.data.sync

import kotlinx.coroutines.ensureActive

internal suspend fun drainSyncSeedBatches(batch: suspend () -> Int) {
    while (true) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (batch() == 0) return
        kotlinx.coroutines.yield()
    }
}
