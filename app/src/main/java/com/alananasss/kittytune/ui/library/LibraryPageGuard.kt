package com.alananasss.kittytune.ui.library

/** Repeated cursors are incomplete responses. Abort before replacing the local snapshot. */
internal class LibraryPageGuard {
    private val visited = hashSetOf<String>()
    val count get() = visited.size

    fun visit(url: String) {
        check(url.isNotBlank() && visited.add(url)) { "Invalid or repeated library cursor" }
    }
}
