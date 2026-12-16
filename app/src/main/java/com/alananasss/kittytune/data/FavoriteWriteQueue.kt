package com.alananasss.kittytune.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** One FIFO for saves and logout deletion. A lock alone cannot order scheduled jobs. */
internal class FavoriteWriteQueue(scope: CoroutineScope) {
    private val pending = Channel<() -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (write in pending) write()
        }
    }

    fun enqueue(write: () -> Unit) {
        pending.trySend(write).getOrThrow()
    }
}
