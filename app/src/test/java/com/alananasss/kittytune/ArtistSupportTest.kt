package com.alananasss.kittytune

import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.domain.GraphQlRequest
import com.google.gson.JsonParser
import java.lang.reflect.Proxy
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.alananasss.kittytune.ui.player.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistSupportTest {
    private fun json(text: String) = JsonParser.parseString(text).asJsonObject

    @Test
    fun `most artists take no support, the others say how much`() {
        assertNull(json("""{"data":{"fanSupportTippingConfig":null}}""").supportOffer())
        val offer = json("""{"data":{"fanSupportTippingConfig":{"currency":"EUR","amountPresets":[50,500,1000],"minAmount":100,"maxAmount":10000}}}""").supportOffer()!!
        assertEquals(SupportOffer("EUR", listOf(500, 1000), 100, 10000), offer)
        assertEquals("€5", offer.written(500, Locale.US))
        assertEquals("€2.50", offer.written(250, Locale.US))
    }

    @Test
    fun `only an amount the artist takes can be typed`() {
        val offer = SupportOffer("EUR", emptyList(), 100, 10000)
        assertEquals(250, offer.amountOf(" 2,50 "))
        assertEquals(100, offer.amountOf("1"))
        assertEquals(10000, offer.amountOf("100.00"))
        for (wrong in listOf("", "0.99", "100.01", "2.505", "-5", "abc", "1e9")) assertNull(offer.amountOf(wrong))
    }

    @Test
    fun `the payment page has to be a secure one`() {
        fun page(url: String) = json("""{"data":{"startWebHostedCheckout":{"hostedCheckoutUrl":"$url","sessionId":"s"}}}""").checkoutPage()
        assertEquals("https://eu.adyen.link/a", page("https://eu.adyen.link/a"))
        assertNull(page("http://eu.adyen.link/a"))
        assertNull(json("""{"data":{"startWebHostedCheckout":{"errorCode":"NO"}}}""").checkoutPage())
        assertNull(json("""{"errors":[{}],"data":null}""").checkoutPage())
    }

    @Test
    fun `the link back names the artist and the payment`() {
        val back = "/donation/checkout-completed?source=player&sessionId=CS1&sessionResult=a%2Bb%3D"
        for (artist in listOf("soundcloud:users:7", "soundcloud%3Ausers%3A7")) assertEquals(SupportReturn(7, "CS1", "a+b="), supportReturnOf("soundcloud://creator-commerce/$artist$back"))
        for (other in listOf("soundcloud://musicapi/auth?data64=x", "https://soundcloud.com/a", "soundcloud://creator-commerce/soundcloud:users:7/donation/checkout-completed?source=player")) assertNull(supportReturnOf(other))
    }

    @Test
    fun `thanks only go to a payment SoundCloud confirms`() {
        fun end(status: String) = json("""{"data":{"syncWebHostedCheckoutStatus":{"status":$status}}}""").supportOutcome()
        for (paid in listOf("completed", "PAID", "authorised")) assertEquals(ArtistSupport.Outcome.PAID, end("\"$paid\""))
        for (not in listOf("REFUSED", "canceled", "expired", "paymentPending", "UNPAID")) assertEquals(ArtistSupport.Outcome.NOT_PAID, end("\"$not\""))
        assertEquals(ArtistSupport.Outcome.FAILED, end("null"))
        assertEquals(ArtistSupport.Outcome.FAILED, json("""{"errors":[{}],"data":null}""").supportOutcome())
    }

    @Test
    fun `a payment under way survives being written down`() {
        assertEquals(PendingSupport(7, 8, 9), PendingSupport.of(PendingSupport(7, 8, 9).toString()))
        assertNull(PendingSupport.of(null))
        assertNull(PendingSupport.of("7,8"))
    }

    @Suppress("UNCHECKED_CAST")
    private fun flow(status: String, check: (support: ArtistSupport, sent: List<GraphQlRequest>, ends: List<ArtistSupport.Outcome>, opened: List<String>) -> Unit) {
        val sent = mutableListOf<GraphQlRequest>()
        val api = Proxy.newProxyInstance(SoundCloudApi::class.java.classLoader, arrayOf(SoundCloudApi::class.java)) { _, _, args ->
            val request = args[1] as GraphQlRequest
            sent += request
            json(
                when (request.operationName) {
                    "AndroidTippingConfig" -> """{"data":{"fanSupportTippingConfig":{"currency":"EUR","amountPresets":[500],"minAmount":100,"maxAmount":10000}}}"""
                    "AndroidStartWebHostedCheckout" -> """{"data":{"startWebHostedCheckout":{"hostedCheckoutUrl":"https://pay","sessionId":"CS1"}}}"""
                    "AndroidSyncWebHostedCheckoutStatus" -> """{"data":{"syncWebHostedCheckoutStatus":{"sessionId":"CS1","status":"$status"}}}"""
                    else -> """{"data":{}}"""
                },
            )
        } as SoundCloudApi
        val ends = mutableListOf<ArtistSupport.Outcome>()
        val opened = mutableListOf<String>()
        var pending: PendingSupport? = null
        val support = ArtistSupport(CoroutineScope(Dispatchers.Unconfined), api, { opened += it }, { pending }, { pending = it }, { ends += it })
        support.load(7)
        support.pay(PendingSupport(7, 8, 9), 500) {}
        check(support, sent, ends, opened)
    }

    private fun back(artist: Int) = "soundcloud://creator-commerce/soundcloud:users:$artist/donation/checkout-completed?source=player&sessionId=CS1&sessionResult=x"

    @Test
    fun `a confirmed payment leaves the emoji on its second, once`() = flow("completed") { support, sent, ends, opened ->
        assertEquals(listOf("https://pay"), opened)
        assertEquals(false, support.onReturn(back(6)))
        assertEquals(2, sent.size)
        assertEquals(true, support.onReturn(back(7)))
        assertEquals(false, support.onReturn(back(7)))
        assertEquals(listOf(ArtistSupport.Outcome.PAID), ends)
        assertEquals(4, sent.size)
        val left = sent.last().variables.toString()
        for (part in listOf("soundcloud:tracks:8", "ts:9", "1f4b8")) assertEquals(left, true, part in left)
    }

    @Test
    fun `a refused payment leaves nothing`() = flow("refused") { support, sent, ends, _ ->
        support.onReturn(back(7))
        assertEquals(listOf(ArtistSupport.Outcome.NOT_PAID), ends)
        assertEquals("AndroidSyncWebHostedCheckoutStatus", sent.last().operationName)
    }

    @Test
    fun `an amount the artist does not take opens nothing`() = flow("completed") { support, sent, _, opened ->
        support.pay(PendingSupport(7), 50) {}
        support.pay(PendingSupport(5), 500) {}
        assertEquals(1, opened.size)
        assertEquals(2, sent.size)
    }
}
