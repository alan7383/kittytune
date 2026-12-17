package com.alananasss.kittytune.data

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Limit simultaneous responses without scheduling a coroutine for every playlist. */
internal suspend fun <T> List<T>.forEachMaintenanceItem(action: suspend (T) -> Unit) = coroutineScope {
    val next = java.util.concurrent.atomic.AtomicInteger()
    repeat(minOf(size, 4)) {
        launch {
            while (true) {
                val index = next.getAndIncrement()
                if (index >= this@forEachMaintenanceItem.size) break
                action(this@forEachMaintenanceItem[index])
            }
        }
    }
}
