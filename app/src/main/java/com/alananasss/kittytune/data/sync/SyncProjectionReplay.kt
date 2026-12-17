package com.alananasss.kittytune.data.sync

internal class SyncProjectionReplay {
    private var dirty = true
    fun invalidate() { dirty = true }
    suspend fun apply(block: suspend () -> Unit) {
        if (!dirty) return
        block()
        dirty = false
    }
}
