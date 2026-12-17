package com.alananasss.kittytune.data

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

internal class LikeJournalQueue(scope: CoroutineScope) {
    private val generation = AtomicLong()
    private val pending = Channel<() -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (write in pending) write()
        }
    }

    fun enqueue(write: () -> Unit) {
        val owner = generation.get()
        pending.trySend { if (owner == generation.get()) write() }.getOrThrow()
    }

    fun invalidate() {
        generation.incrementAndGet()
    }
}
