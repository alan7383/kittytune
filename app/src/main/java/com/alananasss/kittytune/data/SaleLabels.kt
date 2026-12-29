package com.alananasss.kittytune.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.domain.GraphQlRequest
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class SaleLabel { FOR_SALE, OWNED }

/**
 * Which tracks of the lists on screen are sold by their artist, or already bought. Asked fifty at a time, once per
 * track; only the few that are sold are kept.
 */
object SaleLabels {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val api: SoundCloudApi by lazy { RetrofitClient.create(com.alananasss.kittytune.KittyTuneApp.instance) }
    private val labels = mutableStateMapOf<Long, SaleLabel>()
    private val asked = HashSet<Long>()
    private val waiting = LinkedHashSet<Long>()
    private var sending = false

    /** Moves when everything has to be asked again. */
    var round by mutableIntStateOf(0)
        private set

    fun of(trackId: Long): SaleLabel? = labels[trackId]

    fun request(trackId: Long) {
        synchronized(this) {
            if (trackId <= 0L || !asked.add(trackId)) return
            waiting += trackId
            if (sending) return
            sending = true
        }
        scope.launch { send() }
    }

    /** Another account, or something was just bought. */
    fun clear() {
        synchronized(this) {
            asked.clear()
            waiting.clear()
        }
        labels.clear()
        round++
    }

    private suspend fun send() {
        while (true) {
            // A list asks for each of its rows as it draws them.
            delay(120)
            val batch = synchronized(this) {
                waiting.take(50).also { waiting.removeAll(it.toSet()); if (it.isEmpty()) sending = false }
            }
            if (batch.isEmpty()) return
            val asking = round
            try {
                val keys = mapOf("trackKeys" to batch.map { mapOf("urn" to "soundcloud:tracks:$it") })
                val found = api.postGraphQl("https://graph.soundcloud.com/graphql", GraphQlRequest("PaidDownloadStatusForTracks", QUERY, mapOf("input" to keys))).saleLabels()
                if (asking == round) labels.putAll(found)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Asked again the next time the row is drawn.
                synchronized(this) { asked.removeAll(batch.toSet()) }
            }
        }
    }

    private const val QUERY = "query PaidDownloadStatusForTracks(\$input: AllTracksInput!) { allTracks(allTracksInput: \$input) { urn paidDownload } }"
}

internal fun JsonObject.saleLabels(): Map<Long, SaleLabel> {
    val tracks = get("data")?.takeIf { it.isJsonObject }?.asJsonObject?.get("allTracks")?.takeIf { it.isJsonArray }?.asJsonArray ?: error("SoundCloud did not answer")
    return tracks.mapNotNull { track ->
        val fields = track.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
        fun text(name: String) = fields.get(name)?.takeIf { it.isJsonPrimitive }?.asString
        val label = when (text("paidDownload")) {
            "AVAILABLE" -> SaleLabel.FOR_SALE
            "OWNED" -> SaleLabel.OWNED
            else -> null
        }
        val id = text("urn")?.substringAfterLast(':')?.toLongOrNull()
        if (label != null && id != null) id to label else null
    }.toMap()
}
