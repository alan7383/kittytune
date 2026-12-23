package com.alananasss.kittytune.data.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Coalesces lifecycle and network triggers. An unreachable peer gets only one prompt retry. */
internal class SyncCatchUp(
    private val scope: CoroutineScope,
    private val hasPeers: () -> Boolean,
    private val waitBeforeRetry: suspend () -> Unit,
    private val attempt: suspend (String) -> Int,
) {
    private var job: Job? = null

    @Synchronized fun request(reason: String) {
        if (!hasPeers() || job?.isActive == true) return
        job = scope.launch {
            if (attempt(reason) == 0) {
                waitBeforeRetry()
                if (hasPeers()) attempt("$reason retry")
            }
        }
    }

    @Synchronized fun cancel() {
        job?.cancel()
        job = null
    }
}
