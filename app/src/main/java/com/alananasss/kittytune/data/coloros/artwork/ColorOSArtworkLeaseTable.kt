package com.alananasss.kittytune.data.coloros.artwork

/**
 * Bounded request lease table keyed by actual calling UID and opaque client requestId.
 * Uses a monotonic clock (`SystemClock.elapsedRealtime()`).
 */
internal class ColorOSArtworkLeaseTable<T>(
    private val maxTotal: Int = 16,
    private val maxPerUid: Int = 4,
) {
    private data class Lease<T>(
        val uid: Int,
        val value: T,
        val deadlineMs: Long,
    )

    private val leases = HashMap<String, Lease<T>>()

    @Synchronized
    fun add(uid: Int, id: String, value: T, nowMs: Long, ttlMs: Long): Boolean {
        val key = key(uid, id)
        if (ttlMs <= 0L || ttlMs > ColorOSArtworkContract.LEASE_MS ||
            leases.containsKey(key) || leases.size >= maxTotal
        ) {
            return false
        }
        var perUid = 0
        for (lease in leases.values) {
            if (lease.uid == uid) perUid++
        }
        if (perUid >= maxPerUid) return false
        leases[key] = Lease(uid, value, nowMs + ttlMs)
        return true
    }

    @Synchronized
    fun get(uid: Int, id: String, nowMs: Long): T? {
        val lease = leases[key(uid, id)] ?: return null
        return if (nowMs < lease.deadlineMs) lease.value else null
    }

    @Synchronized
    fun remove(uid: Int, id: String): T? = leases.remove(key(uid, id))?.value

    @Synchronized
    fun removeIfSame(uid: Int, id: String, expected: T): Boolean {
        val key = key(uid, id)
        val lease = leases[key] ?: return false
        if (lease.value !== expected) return false
        leases.remove(key)
        return true
    }

    @Synchronized
    fun reap(nowMs: Long): List<T> {
        val expired = ArrayList<T>()
        val iter = leases.values.iterator()
        while (iter.hasNext()) {
            val lease = iter.next()
            if (nowMs >= lease.deadlineMs) {
                expired.add(lease.value)
                iter.remove()
            }
        }
        return expired
    }

    @Synchronized
    fun clear(): List<T> {
        val all = leases.values.map { it.value }
        leases.clear()
        return all
    }

    private fun key(uid: Int, id: String): String = "$uid/$id"
}
