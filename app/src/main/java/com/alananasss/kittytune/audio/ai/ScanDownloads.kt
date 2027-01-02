package com.alananasss.kittytune.audio.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async

/** One analysis only. The caller still scores each sample position in order. */
internal class ScanDownloads(
    private val scope: CoroutineScope,
    private val fetch: suspend (String) -> ByteArray?,
) {
    private val requests = HashMap<String, Deferred<ByteArray?>>()
    private var stopped = false

    @Synchronized
    fun request(url: String): Deferred<ByteArray?> =
        requests.getOrPut(url) {
            scope.async(Dispatchers.IO) {
                if (synchronized(this@ScanDownloads) { stopped }) null else fetch(url)
            }
        }

    @Synchronized
    fun stop() {
        stopped = true
        requests.values.forEach { it.cancel() }
    }
}
