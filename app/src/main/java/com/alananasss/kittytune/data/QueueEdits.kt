package com.alananasss.kittytune.data

import java.util.concurrent.CopyOnWriteArrayList

internal fun <T> clearQueueTail(queue: CopyOnWriteArrayList<T>, current: Int) {
    val size = queue.size
    if (current < size - 1) queue.subList((current + 1).coerceAtLeast(0), size).clear()
}

// CopyOnWriteArrayList copies its entire backing array on every individual set/remove.
internal fun <T> replaceWaveSlots(queue: CopyOnWriteArrayList<T>, slots: List<Int>, ordered: List<T>) {
    var slot = 0
    var index = 0
    if (ordered.isNotEmpty()) {
        queue.replaceAll { old ->
            val position = index++
            if (slot < ordered.size && slots[slot] == position) ordered[slot++] else old
        }
    }
    if (ordered.size < slots.size) {
        index = 0
        queue.removeIf {
            val position = index++
            if (slot < slots.size && slots[slot] == position) {
                slot++
                true
            } else false
        }
    }
}
