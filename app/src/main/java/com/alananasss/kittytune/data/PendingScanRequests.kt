package com.alananasss.kittytune.data

internal class PendingScanRequests {
    private var running = false
    private var pending = false
    @Synchronized fun request(): Boolean {
        if (running) { pending = true; return false }
        running = true
        return true
    }
    @Synchronized fun complete(): Boolean {
        if (pending) { pending = false; return true }
        running = false
        return false
    }
}
