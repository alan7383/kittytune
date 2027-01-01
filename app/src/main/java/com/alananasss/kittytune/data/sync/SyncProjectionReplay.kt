package com.alananasss.kittytune.data.sync

internal class SyncProjectionReplay {
    private var dirty = true
    fun invalidate() { dirty = true }
    suspend fun apply(enabled: Boolean = true, block: suspend () -> Unit) {
        if (!enabled || !dirty) return
        block()
        dirty = false
    }
}
