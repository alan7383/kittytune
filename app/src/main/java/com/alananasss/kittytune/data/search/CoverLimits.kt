package com.alananasss.kittytune.data.search

// Keep the normal provider thumbnails unchanged. Limit larger decodes before allocating pixels.
internal fun fingerprintSampleSize(width: Int, height: Int): Int {
    if (width <= 0 || height <= 0) return 0
    var sample = 1
    while (maxOf(width, height).toLong() > 1024L * sample) sample *= 2
    return sample
}

internal class CoverFailures(private val capacity: Int, private val ttlMs: Long) {
    private val deadlines = LinkedHashMap<String, Long>()

    @Synchronized fun recent(url: String, now: Long): Boolean {
        val deadline = deadlines[url] ?: return false
        if (now < deadline) return true
        deadlines.remove(url)
        return false
    }

    @Synchronized fun record(url: String, now: Long) {
        deadlines.remove(url)
        deadlines[url] = now + ttlMs
        if (deadlines.size > capacity) deadlines.remove(deadlines.keys.first())
    }
}
