package kotlin.concurrent

fun thread(start: Boolean = true, isDaemon: Boolean = false, name: String? = null, priority: Int = -1, block: () -> Unit): Thread =
    Thread(block, name.orEmpty()).also { if (start) it.start() }
