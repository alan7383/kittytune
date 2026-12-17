package com.alananasss.kittytune.data.sync

internal inline fun <T> List<T>.forEachLikeBatch(write: (List<T>) -> Unit) {
    var from = 0
    while (from < size) {
        val end = from + minOf(400, size - from)
        write(subList(from, end))
        from = end
    }
}
