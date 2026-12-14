package com.alananasss.kittytune.ui.profile

/** Main-thread reservations; completed values are owned by the ViewModel cache. */
internal class LinkMetadataRequests {
    private val inFlight = mutableSetOf<String>()
    fun begin(url: String): Boolean = inFlight.add(url)
    fun finish(url: String) { inFlight.remove(url) }
    suspend fun <T> retry(pause: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) }, resolve: suspend () -> T): T {
        repeat(2) { attempt ->
            try { return resolve() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { pause(1000L * (attempt + 1)) }
        }
        return resolve()
    }
}
