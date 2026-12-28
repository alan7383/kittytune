package com.alananasss.kittytune.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.domain.GraphQlRequest
import com.google.gson.JsonObject
import java.net.URLDecoder
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What an artist takes as support, in hundredths of [currency]. */
data class SupportOffer(val currency: String, val presets: List<Int>, val min: Int, val max: Int) {
    /** What was typed, or null when it is not an amount the artist takes. */
    fun amountOf(typed: String): Int? =
        typed.trim().replace(',', '.').toBigDecimalOrNull()?.takeIf { it.scale() <= 2 }?.movePointRight(2)
            ?.takeIf { it >= min.toBigDecimal() && it <= max.toBigDecimal() }?.toInt()

    fun written(amount: Int, locale: Locale = Locale.getDefault()): String {
        val format = NumberFormat.getCurrencyInstance(locale)
        runCatching { format.currency = Currency.getInstance(currency) }
        val digits = if (amount % 100 == 0) 0 else 2
        format.minimumFractionDigits = digits
        format.maximumFractionDigits = digits
        return format.format(amount / 100.0)
    }
}

/** A payment under way: for whom, and the moment of the track (0 for none) its emoji is left on. */
data class PendingSupport(val creatorId: Long, val trackId: Long = 0L, val second: Long = 0L) {
    override fun toString() = "$creatorId,$trackId,$second"

    companion object {
        fun of(saved: String?): PendingSupport? =
            saved?.split(',')?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 3 }?.let { (creator, track, second) -> PendingSupport(creator, track, second) }
    }
}

/**
 * Paying an artist, as SoundCloud's own app does it: SoundCloud opens a payment page for the amount, the browser shows
 * it, and its end leads back here through a soundcloud:// link. The card is only ever seen by that page.
 */
class ArtistSupport(
    private val scope: CoroutineScope,
    private val api: SoundCloudApi,
    private val openPage: (String) -> Unit,
    /** Kept outside of memory, as the app may be closed while the browser is in front. */
    private val pending: () -> PendingSupport?,
    private val keepPending: (PendingSupport?) -> Unit,
    private val onEnd: (Outcome) -> Unit,
) {
    enum class Outcome { NOT_OPENED, PAID, NOT_PAID, FAILED }

    /** What each artist asked about takes; null for the many who take none. */
    private val offers = mutableStateMapOf<Long, SupportOffer?>()
    private val asking = mutableSetOf<Long>()
    var opening by mutableStateOf(false)
        private set

    fun offerOf(creatorId: Long?): SupportOffer? = offers[creatorId ?: 0L]

    fun load(creatorId: Long?) {
        if (creatorId == null || creatorId <= 0L || creatorId in offers || !asking.add(creatorId)) return
        scope.launch {
            try {
                offers[creatorId] = ask("AndroidTippingConfig", OFFER, mapOf("creatorUrn" to "soundcloud:users:$creatorId")).supportOffer()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Asked again the next time this artist is on screen.
            } finally {
                asking.remove(creatorId)
            }
        }
    }

    /** Opens SoundCloud's payment page for [amount]; [onOpened] once it is on its way to the browser. */
    fun pay(support: PendingSupport, amount: Int, onOpened: () -> Unit) {
        val offer = offerOf(support.creatorId) ?: return
        if (opening || amount !in offer.min..offer.max) return
        opening = true
        scope.launch {
            try {
                val creator = "soundcloud:users:${support.creatorId}"
                val input = mapOf(
                    "amount" to amount, "currency" to offer.currency, "creatorUrn" to creator,
                    "returnUrl" to "$RETURN$creator/donation/checkout-completed?source=${if (support.trackId > 0L) "player" else "profile"}",
                )
                val page = ask("AndroidStartWebHostedCheckout", START, mapOf("input" to input)).checkoutPage()
                checkNotNull(page) { "SoundCloud gave no payment page" }
                keepPending(support)
                openPage(page)
                onOpened()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onEnd(Outcome.NOT_OPENED)
            } finally {
                opening = false
            }
        }
    }

    /** The end of a payment page. Only what SoundCloud says of that payment counts, never the link itself. False for a link that ends no payment under way. */
    fun onReturn(link: String): Boolean {
        val back = supportReturnOf(link) ?: return false
        val support = pending()?.takeIf { it.creatorId == back.creatorId } ?: return false
        keepPending(null)
        scope.launch {
            val outcome = try {
                ask("AndroidSyncWebHostedCheckoutStatus", SYNC, mapOf("input" to mapOf("sessionId" to back.sessionId, "sessionResult" to back.result))).supportOutcome()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Outcome.FAILED
            }
            if (outcome == Outcome.PAID && support.trackId > 0L) runCatching {
                api.writeReaction(true, SUPPORT_TYPE, "soundcloud:tracks:${support.trackId}", reactionTarget(support.second), "\uD83D\uDCB8")
            }
            onEnd(outcome)
        }
        return true
    }

    private suspend fun ask(name: String, query: String, variables: Map<String, Any>) = api.postGraphQl(GRAPHQL, GraphQlRequest(name, query, variables))

    private companion object {
        const val RETURN = "soundcloud://creator-commerce/"
        const val SUPPORT_TYPE = "sc:interactiontype:trackreaction"
        const val OFFER =
            "query AndroidTippingConfig(\$creatorUrn: String!) { fanSupportTippingConfig(creatorUrn: \$creatorUrn) { currency amountPresets minAmount maxAmount } }"
        const val START =
            "mutation AndroidStartWebHostedCheckout(\$input: StartWebHostedCheckoutTippingInput!) { startWebHostedCheckout(input: \$input) { ... on StartWebHostedCheckoutSuccess { hostedCheckoutUrl sessionId } ... on StartWebHostedCheckoutError { errorCode } } }"
        const val SYNC =
            "mutation AndroidSyncWebHostedCheckoutStatus(\$input: SyncWebHostedCheckoutStatusInput!) { syncWebHostedCheckoutStatus(input: \$input) { ... on SyncWebHostedCheckoutStatusSuccess { sessionId status } ... on SyncWebHostedCheckoutStatusError { errorCode } } }"
    }
}

internal fun JsonObject.supportOffer(): SupportOffer? {
    val config = child("data")?.child("fanSupportTippingConfig") ?: return null
    fun number(name: String) = config.get(name)?.takeIf { it.isJsonPrimitive }?.asInt
    val currency = config.text("currency")?.takeIf { it.isNotBlank() } ?: return null
    val min = number("minAmount") ?: return null
    val max = number("maxAmount")?.takeIf { it >= min } ?: return null
    val presets = config.get("amountPresets")?.takeIf { it.isJsonArray }?.asJsonArray?.mapNotNull { v -> v.takeIf { it.isJsonPrimitive }?.asInt }.orEmpty()
    return SupportOffer(currency, presets.filter { it in min..max }, min, max)
}

/** Where to pay, or null for anything but a secure page. */
internal fun JsonObject.checkoutPage(): String? =
    child("data")?.child("startWebHostedCheckout")?.text("hostedCheckoutUrl")?.takeIf { it.startsWith("https://") }

private val NOT_PAID = Regex("refus|cancel|expir|fail|error|declin|open|pending|unpaid", RegexOption.IGNORE_CASE)

internal fun JsonObject.supportOutcome(): ArtistSupport.Outcome {
    val status = child("data")?.child("syncWebHostedCheckoutStatus")?.text("status")
    return when {
        status.isNullOrBlank() -> ArtistSupport.Outcome.FAILED
        NOT_PAID.containsMatchIn(status) -> ArtistSupport.Outcome.NOT_PAID
        else -> ArtistSupport.Outcome.PAID
    }
}

internal data class SupportReturn(val creatorId: Long, val sessionId: String, val result: String)

private val RETURN_LINK = Regex("^soundcloud://creator-commerce/soundcloud(?::|%3A)users(?::|%3A)(\\d+)/donation/checkout-completed\\?", RegexOption.IGNORE_CASE)

internal fun supportReturnOf(link: String): SupportReturn? {
    val creator = RETURN_LINK.find(link)?.groupValues?.get(1)?.toLongOrNull() ?: return null
    val query = link.substringAfter('?').substringBefore('#').split('&').associate {
        it.substringBefore('=') to runCatching { URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }.getOrDefault("")
    }
    val session = query["sessionId"]?.takeIf { it.isNotBlank() } ?: return null
    return SupportReturn(creator, session, query["sessionResult"].orEmpty())
}
