package com.alananasss.kittytune.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.data.SaleLabels
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.upload.withoutGate
import com.alananasss.kittytune.domain.GraphQlRequest
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.net.URI
import java.net.URLDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the artist links to from the track: a record, a shirt, a concert, or only a page. */
data class ArtistLink(
    val url: String,
    val title: String? = null,
    val button: String? = null,
    val description: String? = null,
    /** As the artist typed it: "2 EUR", "0.00"… */
    val price: String? = null,
    val image: String? = null,
    /** SoundCloud's name for the kind of thing, such as VINYL; null for a plain link. */
    val type: String? = null,
) {
    val host: String get() = runCatching { URI(url).host }.getOrNull().orEmpty().removePrefix("www.").ifEmpty { url.substringAfter("://").substringBefore('/') }
    val isFree: Boolean get() = price?.filter { it.isDigit() }?.let { digits -> digits.isNotEmpty() && digits.all { it == '0' } } == true
}

data class SoldFormat(val label: String, val description: String, val bytes: Long) {
    val isOriginal: Boolean get() = label.equals("original", ignoreCase = true)
}

/** The track itself, sold by SoundCloud for the artist. Amounts are in hundredths of [currency]. */
data class SoldTrack(val price: Int, val currency: String, val owned: Boolean, val maxExtra: Int, val formats: List<SoldFormat>) {
    fun written(amount: Int): String = SupportOffer(currency, emptyList(), 0, 0).written(amount)
    val best: String? get() = formats.firstOrNull { it.isOriginal }?.description?.trim()?.takeIf { it.isNotEmpty() }?.uppercase()
}

data class ListedTrack(val id: Long, val title: String, val artist: String, val artwork: String?, val price: String? = null)

data class SupportWays(val link: ArtistLink?, val sold: SoldTrack?)

/**
 * The ways an artist can be helped from one of their tracks, besides a gift ([ArtistSupport]): what they link to, and
 * the track itself when they sell it. Nothing is paid here: SoundCloud's page opens in the browser.
 */
class TrackSupport(
    private val scope: CoroutineScope,
    private val api: SoundCloudApi,
    private val openPage: (String) -> Unit,
    /** The purchase under way as "track,reference". Kept outside of memory, as the app may be closed while the browser is in front. */
    private val pending: () -> String?,
    private val keepPending: (String?) -> Unit,
    private val onEnd: (ArtistSupport.Outcome) -> Unit,
    private val onDownloadFailed: () -> Unit,
) {
    private val ways = mutableStateMapOf<Long, SupportWays>()
    private val asking = mutableSetOf<Long>()
    private val files = mutableStateMapOf<Long, List<SoldFormat>>()
    private var account = 0L
    private val catalogues = mutableStateMapOf<Long, List<ListedTrack>>()

    var purchases by mutableStateOf<List<ListedTrack>>(emptyList())
        private set
    var ideas by mutableStateOf<List<ListedTrack>>(emptyList())
        private set
    var opening by mutableStateOf(false)
        private set
    /** The format being prepared by SoundCloud. */
    var preparing by mutableStateOf<String?>(null)
        private set

    fun of(trackId: Long): SupportWays? = ways[trackId]
    fun filesOf(trackId: Long): List<SoldFormat> = files[trackId].orEmpty()
    fun soldBy(creatorId: Long?): List<ListedTrack> = catalogues[creatorId ?: 0L].orEmpty()

    fun load(trackId: Long) {
        if (trackId <= 0L || trackId in ways || !asking.add(trackId)) return
        attempt({ asking.remove(trackId) }) { ways[trackId] = ask("TrackSupport", WAYS, trackVariables(trackId)).supportWays() }
    }

    /** What only matters once the window is open. */
    fun loadDetails(trackId: Long, creatorId: Long?) {
        if (of(trackId)?.sold?.owned == true && trackId !in files) attempt {
            files[trackId] = ask("AndroidPaidDownloadPurchase", FILES, mapOf("urn" to urn(trackId))).boughtFiles()
        }
        loadCatalogue(creatorId)
    }

    /** What an artist sells. */
    fun loadCatalogue(creatorId: Long?) {
        if (creatorId == null || creatorId <= 0L || creatorId in catalogues) return
        attempt {
            val all = mutableListOf<ListedTrack>()
            var cursor: String? = ""
            val seen = mutableSetOf<String>()
            while (cursor != null && seen.add(cursor) && all.size < MAX_CATALOGUE) {
                val page = ask("AndroidPaidDownloadListingsForCreator", CATALOGUE, mapOf("limit" to 20, "cursor" to cursor, "creatorUrn" to "soundcloud:users:$creatorId"))
                all += page.listedTracks()
                cursor = page.nextCursor()
            }
            catalogues[creatorId] = all.distinctBy { it.id }
        }
    }

    /** Other tracks for sale, chosen by SoundCloud from what was bought. */
    fun loadIdeas() = attempt { ideas = ask("AndroidPaidDownloadRecommendations", IDEAS, mapOf("limit" to 10)).ideas() }

    fun loadPurchases() = attempt {
        val all = mutableListOf<ListedTrack>()
        var offset: Int? = 0
        while (offset != null && all.size < MAX_PURCHASES) {
            val page = ask("AndroidPaidDownloadCollection", PURCHASES, mapOf("offset" to offset, "limit" to 50))
            val tracks = page.purchasedTracks()
            all += tracks
            offset = page.nextOffset()?.takeIf { tracks.isNotEmpty() && it > offset!! }
        }
        purchases = all.distinctBy { it.id }
    }

    /** What was bought belongs to an account: nothing of the previous one is kept for [userId]. */
    fun useAccount(userId: Long) {
        if (userId == account) return
        account = userId
        ways.clear()
        files.clear()
        purchases = emptyList()
        ideas = emptyList()
        SaleLabels.clear()
    }

    /** Opens SoundCloud's payment page for the track, with [extra] on top for the artist. */
    fun buy(trackId: Long, extra: Int, onOpened: () -> Unit) {
        val sold = of(trackId)?.sold ?: return
        if (opening || sold.owned || extra !in 0..sold.maxExtra) return
        opening = true
        scope.launch {
            try {
                val input = mapOf(
                    "resourceUrn" to urn(trackId), "amountInMinorUnits" to sold.price, "tipInMinorUnits" to extra,
                    "currency" to sold.currency, "returnUrl" to "$RETURN${urn(trackId)}/checkout-completed",
                )
                val (page, reference) = checkNotNull(ask("AndroidStartPaidDownloadCheckout", BUY, mapOf("input" to input)).purchasePage()) { "SoundCloud gave no payment page" }
                keepPending("$trackId,$reference")
                openPage(page)
                onOpened()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onEnd(ArtistSupport.Outcome.NOT_OPENED)
            } finally {
                opening = false
            }
        }
    }

    /** The end of a payment page. Only what SoundCloud says of the purchase counts, never the link itself. False for a link that ends none under way. */
    fun onReturn(link: String): Boolean {
        val trackId = purchaseReturnOf(link) ?: return false
        val (bought, reference) = pending()?.split(',', limit = 2)?.takeIf { it.size == 2 } ?: return false
        if (bought.toLongOrNull() != trackId) return false
        keepPending(null)
        scope.launch {
            var outcome = ArtistSupport.Outcome.FAILED
            // The bank can be a moment behind the page.
            for (attempt in 1..3) {
                outcome = try {
                    ask("AndroidSyncPaidDownloadCheckout", SYNC, mapOf("input" to mapOf("clientReference" to reference))).purchaseOutcome()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    ArtistSupport.Outcome.FAILED
                }
                if (outcome == ArtistSupport.Outcome.PAID) break
                if (attempt < 3) delay(2_000)
            }
            if (outcome == ArtistSupport.Outcome.PAID) {
                ways.remove(trackId)
                files.remove(trackId)
                load(trackId)
                loadPurchases()
                SaleLabels.clear()
            }
            onEnd(outcome)
        }
        return true
    }

    /** Hands the file of a bought track to the browser, once SoundCloud has it ready. */
    fun download(trackId: Long, format: SoldFormat) {
        if (preparing != null) return
        preparing = format.label
        scope.launch {
            try {
                val direct = ask("AndroidDownloadPurchase", DOWNLOAD, mapOf("trackURN" to urn(trackId), "format" to format.label))
                    .child("data")?.child("downloadPurchase")?.secure("signedUrl")
                openPage(checkNotNull(direct ?: prepared(trackId, format)) { "SoundCloud gave no file" })
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onDownloadFailed()
            } finally {
                preparing = null
            }
        }
    }

    /** SoundCloud converts some files when they are first asked for. */
    private suspend fun prepared(trackId: Long, format: SoldFormat): String? {
        val variables = mapOf("input" to mapOf("trackUrn" to urn(trackId), "format" to format.label))
        var job: String? = null
        repeat(30) {
            val state = if (job == null) ask("AndroidPaidDownloadUrl", FILE_URL, variables).child("data")?.child("paidDownloadUrl") else null
            state?.secure("signedUrl")?.let { return it }
            job = job ?: state?.text("jobId") ?: return null
            delay(2_000)
            val status = ask("AndroidPaidDownloadStatus", FILE_STATUS, mapOf("input" to job!!)).child("data")?.child("paidDownloadStatus")?.text("status")
            when {
                status.equals("completed", ignoreCase = true) -> return ask("AndroidPaidDownloadUrl", FILE_URL, variables).child("data")?.child("paidDownloadUrl")?.secure("signedUrl")
                status == null || status.contains("fail", ignoreCase = true) || status.contains("error", ignoreCase = true) -> return null
            }
        }
        return null
    }

    private fun attempt(finally: () -> Unit = {}, work: suspend () -> Unit) {
        scope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Asked again the next time it is on screen.
            } finally {
                finally()
            }
        }
    }

    private suspend fun ask(name: String, query: String, variables: Map<String, Any>) = api.postGraphQl(GRAPHQL, GraphQlRequest(name, query, variables))

    private companion object {
        const val RETURN = "soundcloud://paid-download/"
        const val MAX_PURCHASES = 500
        const val MAX_CATALOGUE = 200
        fun urn(trackId: Long) = "soundcloud:tracks:$trackId"
        fun trackVariables(trackId: Long) = mapOf("urn" to urn(trackId), "keys" to mapOf("trackKeys" to listOf(mapOf("urn" to urn(trackId)))))

        const val WAYS =
            "query TrackSupport(\$urn: ID!, \$keys: AllTracksInput!) { buyModule(urn: \$urn) { type title link description linkTitle imageUrl price } allTracks(allTracksInput: \$keys) { purchaseUrl purchaseTitle } paidDownloadListing(urn: \$urn) { ... on PaidDownloadListingSuccess { listing { price maximumSliderPrice isPurchased isAvailable fileFormats { label description sizeBytes } currency allowTip } } ... on PaidDownloadListingError { errorCode } } }"
        const val FILES =
            "query AndroidPaidDownloadPurchase(\$urn: ID!) { paidDownloadPurchase(urn: \$urn) { ... on PaidDownloadPurchaseSuccess { purchase { downloadOptions { sizeBytes label description } } } ... on PaidDownloadPurchaseError { errorCode } } }"
        const val CATALOGUE =
            "query AndroidPaidDownloadListingsForCreator(\$limit: Int!, \$cursor: String!, \$creatorUrn: ID!) { paidDownloadListingsForCreator(limit: \$limit, cursor: \$cursor, creatorUrn: \$creatorUrn) { ... on PaidDownloadListingsForCreatorSuccess { nextCursor listings { price currency track { urn artworkUrlTemplate title artist } } } } }"
        const val IDEAS =
            "query AndroidPaidDownloadRecommendations(\$limit: Int) { paidDownloadRecommendations(limit: \$limit) { ... on PaidDownloadRecommendationsSuccess { recommendations { listings { track { urn artworkUrlTemplate title artist } listing { isAvailable isPurchased price currency } } } } ... on PaidDownloadRecommendationsError { errorCode } } }"
        const val PURCHASES =
            "query AndroidPaidDownloadCollection(\$offset: Int!, \$limit: Int!) { paidDownloadCollection(offset: \$offset, limit: \$limit) { ... on PaidDownloadCollectionSuccess { collection { tracks { urn artworkUrlTemplate title artist } nextOffset } } ... on PaidDownloadCollectionError { errorCode } } }"
        const val BUY =
            "mutation AndroidStartPaidDownloadCheckout(\$input: StartPaidDownloadCheckoutInput!) { startPaidDownloadCheckout(input: \$input) { ... on StartPaidDownloadCheckoutSuccess { url } ... on StartPaidDownloadCheckoutError { errorCode } } }"
        const val SYNC =
            "mutation AndroidSyncPaidDownloadCheckout(\$input: SyncPaidDownloadCheckoutInput!) { syncPaidDownloadCheckout(input: \$input) { ... on SyncPaidDownloadCheckoutSuccess { status clientReference } ... on SyncPaidDownloadCheckoutError { errorCode } } }"
        const val DOWNLOAD =
            "mutation AndroidDownloadPurchase(\$trackURN: ID!, \$format: String!) { downloadPurchase(trackURN: \$trackURN, format: \$format) { ... on DownloadPurchaseSuccess { signedUrl } ... on DownloadPurchaseError { errorCode } } }"
        const val FILE_URL =
            "query AndroidPaidDownloadUrl(\$input: PaidDownloadUrlInput!) { paidDownloadUrl(input: \$input) { ... on PaidDownloadStatePending { jobId } ... on PaidDownloadStateReady { signedUrl } } }"
        const val FILE_STATUS =
            "query AndroidPaidDownloadStatus(\$input: ID!) { paidDownloadStatus(jobId: \$input) { ... on PaidDownloadStatusSuccess { status } } }"
    }
}

private fun JsonObject.objects(name: String): List<JsonObject> =
    get(name)?.takeIf(JsonElement::isJsonArray)?.asJsonArray?.mapNotNull { it.takeIf(JsonElement::isJsonObject)?.asJsonObject }.orEmpty()

private fun JsonObject.words(name: String): String? = text(name)?.trim()?.takeIf { it.isNotEmpty() }
private fun JsonObject.secure(name: String): String? = words(name)?.takeIf { it.startsWith("https://") }
private fun String.sized(): String = replace("{size}", "t300x300")

/** Null for anything a browser should not be given: the artist types these. */
internal fun webLink(typed: String?): String? {
    val link = typed?.trim().withoutGate().trim()
    val full = if ("://" in link || link.isEmpty()) link else "https://$link"
    return full.takeIf { Regex("^https?://[^\\s/]+\\.[^\\s]+$", RegexOption.IGNORE_CASE).matches(it) }
}

/** The storefront when there is one, as it says more than the plain link. */
internal fun JsonObject.supportWays(): SupportWays {
    val data = child("data") ?: error("SoundCloud did not answer")
    val shop = data.child("buyModule")?.let { shop ->
        webLink(shop.text("link"))?.let {
            ArtistLink(it, shop.words("title"), shop.words("linkTitle"), shop.words("description"), shop.words("price"), shop.secure("imageUrl")?.sized(), shop.words("type"))
        }
    }
    val plain = data.objects("allTracks").firstOrNull()?.let { track -> webLink(track.text("purchaseUrl"))?.let { ArtistLink(it, button = track.words("purchaseTitle")) } }
    return SupportWays(shop ?: plain, data.child("paidDownloadListing")?.child("listing")?.soldTrack())
}

private fun JsonObject.soldTrack(): SoldTrack? {
    val owned = text("isPurchased") == "true"
    if (!owned && text("isAvailable") != "true") return null
    val price = words("price")?.toIntOrNull()?.takeIf { it > 0 }
    val currency = words("currency")
    if (!owned && (price == null || currency == null)) return null
    val extra = if (text("allowTip") == "true") words("maximumSliderPrice")?.toIntOrNull()?.coerceAtLeast(0) ?: 0 else 0
    return SoldTrack(price ?: 0, currency.orEmpty(), owned, extra, formats("fileFormats"))
}

private fun JsonObject.formats(name: String): List<SoldFormat> = objects(name).mapNotNull { file ->
    file.words("label")?.let { SoldFormat(it, file.words("description").orEmpty(), file.words("sizeBytes")?.toLongOrNull() ?: 0L) }
}

internal fun JsonObject.boughtFiles(): List<SoldFormat> = child("data")?.child("paidDownloadPurchase")?.child("purchase")?.formats("downloadOptions") ?: error("No purchase")

private fun JsonObject.listed(price: String? = null): ListedTrack? {
    val id = text("urn")?.substringAfterLast(':')?.toLongOrNull() ?: return null
    return ListedTrack(id, words("title") ?: return null, words("artist").orEmpty(), secure("artworkUrlTemplate")?.sized(), price)
}

internal fun JsonObject.listedTracks(): List<ListedTrack> = child("data")?.child("paidDownloadListingsForCreator")?.objects("listings").orEmpty().mapNotNull { listing ->
    listing.child("track")?.listed(listing.writtenPrice())
}

internal fun JsonObject.nextCursor(): String? = child("data")?.child("paidDownloadListingsForCreator")?.words("nextCursor")

private fun JsonObject.writtenPrice(): String? {
    val cents = words("price")?.toIntOrNull()
    val currency = words("currency")
    return if (cents != null && currency != null) SupportOffer(currency, emptyList(), 0, 0).written(cents) else null
}

/** Only what can still be bought. */
internal fun JsonObject.ideas(): List<ListedTrack> = child("data")?.child("paidDownloadRecommendations")?.child("recommendations")?.objects("listings").orEmpty().mapNotNull { idea ->
    val listing = idea.child("listing")?.takeIf { it.text("isAvailable") == "true" && it.text("isPurchased") != "true" }
    if (listing == null) null else idea.child("track")?.listed(listing.writtenPrice())
}

private fun JsonObject.collection() = child("data")?.child("paidDownloadCollection")?.child("collection")
internal fun JsonObject.purchasedTracks(): List<ListedTrack> = (collection() ?: error("No purchases")).objects("tracks").mapNotNull { it.listed() }
internal fun JsonObject.nextOffset(): Int? = collection()?.words("nextOffset")?.toIntOrNull()

/** Where to pay and SoundCloud's reference for it, or null for anything but a secure page that has one. */
internal fun JsonObject.purchasePage(): Pair<String, String>? {
    val url = child("data")?.child("startPaidDownloadCheckout")?.secure("url") ?: return null
    val reference = url.substringAfter('?', "").substringBefore('#').split('&').firstOrNull { it.startsWith("client_reference=") }
        ?.substringAfter('=')?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }?.takeIf { it.isNotBlank() } ?: return null
    return url to reference
}

/** Unlike a gift, a purchase is only done when SoundCloud says "completed". */
internal fun JsonObject.purchaseOutcome(): ArtistSupport.Outcome {
    val status = child("data")?.child("syncPaidDownloadCheckout")?.words("status") ?: return ArtistSupport.Outcome.FAILED
    return if (status.equals("completed", ignoreCase = true)) ArtistSupport.Outcome.PAID else ArtistSupport.Outcome.NOT_PAID
}

private val PURCHASE_LINK = Regex("^soundcloud://paid-download/soundcloud(?::|%3A)tracks(?::|%3A)(\\d+)/checkout-completed(?:[?#].*)?$", RegexOption.IGNORE_CASE)
internal fun purchaseReturnOf(link: String): Long? = PURCHASE_LINK.find(link)?.groupValues?.get(1)?.toLongOrNull()
