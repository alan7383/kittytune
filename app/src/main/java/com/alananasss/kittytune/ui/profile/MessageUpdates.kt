package com.alananasss.kittytune.ui.profile

internal suspend fun <T> collectMessageUpdates(
    known: Set<String>, id: (T) -> String, fetch: suspend (Int) -> List<T>,
): List<T> {
    val collected = mutableListOf<T>()
    val seen = hashSetOf<String>()
    var offset = 0
    while (true) {
        val page = fetch(offset)
        if (page.isEmpty()) break
        val fresh = page.takeWhile { id(it) !in known }.filter { seen.add(id(it)) }
        collected.addAll(fresh)
        if (page.any { id(it) in known } || fresh.isEmpty()) break
        offset += page.size
    }
    return collected
}
