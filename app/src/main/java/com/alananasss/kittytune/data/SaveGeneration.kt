package com.alananasss.kittytune.data

/** Queued writers hold a number, not a potentially large library snapshot. */
internal class SaveGeneration {
    private val latest = java.util.concurrent.atomic.AtomicLong()
    fun request(): Long = latest.incrementAndGet()
    fun isCurrent(ticket: Long): Boolean = latest.get() == ticket
}
