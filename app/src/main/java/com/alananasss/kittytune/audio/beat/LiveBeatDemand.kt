package com.alananasss.kittytune.audio.beat

/** The renderer reads one volatile value per PCM buffer; only consumers acquire the lock. */
internal class LiveBeatDemand {
    @Volatile
    var epoch: Long = 0L
        private set

    private var nextEpoch = 0L
    private var subscribers = 0

    @Synchronized
    fun acquire(): AutoCloseable {
        if (subscribers++ == 0) epoch = ++nextEpoch
        var closed = false
        return AutoCloseable {
            synchronized(this) {
                if (!closed) {
                    closed = true
                    if (--subscribers == 0) epoch = 0L
                }
            }
        }
    }

    companion object {
        val shared = LiveBeatDemand()
    }
}
