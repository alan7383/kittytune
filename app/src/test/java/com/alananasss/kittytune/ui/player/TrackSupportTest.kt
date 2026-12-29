package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.data.SaleLabel
import com.alananasss.kittytune.data.saleLabels
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSupportTest {
    private fun json(text: String) = JsonParser.parseString(text).asJsonObject
    private fun ways(shop: String = "null", link: String = "null", listing: String = """{"price":null,"isPurchased":false,"isAvailable":false}""") =
        json("""{"data":{"buyModule":$shop,"allTracks":[{"purchaseUrl":$link,"purchaseTitle":"Get it"}],"paidDownloadListing":{"listing":$listing}}}""").supportWays()

    @Test
    fun `most tracks offer nothing`() = assertEquals(SupportWays(null, null), ways())

    @Test
    fun `the storefront goes before the plain link`() {
        val shop = """{"type":"VINYL","title":"LP","link":"https://a.bandcamp.com/lp","description":"","linkTitle":"BUY","imageUrl":"https://i1.sndcdn.com/a-{size}.jpg","price":"0.00"}"""
        val link = ways(shop, "\"https://b.com/x\"").link!!
        assertEquals("a.bandcamp.com", link.host)
        assertEquals("https://i1.sndcdn.com/a-t300x300.jpg", link.image)
        assertNull(link.description)
        assertTrue(link.isFree)
        assertFalse(link.copy(price = "10 EUR").isFree)
        assertFalse(link.copy(price = "ask").isFree)
    }

    @Test
    fun `a plain link is taken out of SoundCloud's redirection`() {
        val link = ways(link = "\"https://gate.sc?url=https://lnk.to/Rockabye\"").link!!
        assertEquals(ArtistLink("https://lnk.to/Rockabye", button = "Get it"), link)
    }

    @Test
    fun `only web pages are opened`() {
        assertEquals("https://a.com/x", webLink(" a.com/x "))
        for (wrong in listOf(null, "", "file:///etc/passwd", "javascript:alert(1)", "intent://a.com#Intent;end", "https://", "https://a b.com")) assertNull(wrong, webLink(wrong))
    }

    @Test
    fun `a track is sold only with a price`() {
        val sold = ways(listing = """{"price":"199","maximumSliderPrice":"2000","isPurchased":false,"isAvailable":true,"currency":"EUR","allowTip":true,"fileFormats":[{"label":"original","description":"wav","sizeBytes":42000000}]}""").sold!!
        assertEquals(199, sold.price)
        assertEquals(2000, sold.maxExtra)
        assertEquals("WAV", sold.best)
        assertNull(ways(listing = """{"price":null,"isPurchased":false,"isAvailable":true,"currency":"EUR"}""").sold)
        // Withdrawn from sale since: what was bought stays.
        assertTrue(ways(listing = """{"price":null,"isPurchased":true,"isAvailable":false}""").sold!!.owned)
    }

    @Test
    fun `the payment page is secure and has a reference`() {
        fun page(url: String) = json("""{"data":{"startPaidDownloadCheckout":{"url":"$url"}}}""").purchasePage()
        assertEquals("https://pay.com/?a=1&client_reference=r%2C1" to "r,1", page("https://pay.com/?a=1&client_reference=r%2C1"))
        assertNull(page("https://pay.com/?a=1"))
        assertNull(page("http://pay.com/?client_reference=r"))
    }

    @Test
    fun `a purchase ends only on SoundCloud's word`() {
        fun end(status: String) = json("""{"data":{"syncPaidDownloadCheckout":{"status":$status}}}""").purchaseOutcome()
        assertEquals(ArtistSupport.Outcome.PAID, end("\"COMPLETED\""))
        assertEquals(ArtistSupport.Outcome.NOT_PAID, end("\"incomplete\""))
        assertEquals(ArtistSupport.Outcome.FAILED, end("null"))
        assertEquals(7L, purchaseReturnOf("soundcloud://paid-download/soundcloud:tracks:7/checkout-completed?a=b"))
        assertEquals(7L, purchaseReturnOf("soundcloud://paid-download/soundcloud%3Atracks%3A7/checkout-completed"))
        assertNull(purchaseReturnOf("soundcloud://paid-download/soundcloud:users:7/checkout-completed"))
    }

    @Test
    fun `only sold and bought tracks get a mark`() {
        val answer = """{"data":{"allTracks":[{"urn":"soundcloud:tracks:1","paidDownload":"AVAILABLE"},{"urn":"soundcloud:tracks:2","paidDownload":"OWNED"},{"urn":"soundcloud:tracks:3","paidDownload":"NOT_AVAILABLE"},{"urn":"soundcloud:tracks:4"},null]}}"""
        assertEquals(mapOf(1L to SaleLabel.FOR_SALE, 2L to SaleLabel.OWNED), json(answer).saleLabels())
    }

    @Test
    fun `ideas leave out what is bought or withdrawn`() {
        fun idea(id: Int, open: Boolean, bought: Boolean) = """{"track":{"urn":"soundcloud:tracks:$id","title":"T","artist":"A"},"listing":{"isAvailable":$open,"isPurchased":$bought,"price":"200","currency":"EUR"}}"""
        val answer = """{"data":{"paidDownloadRecommendations":{"recommendations":{"listings":[${idea(1, true, false)},${idea(2, true, true)},${idea(3, false, false)}]}}}}"""
        assertEquals(listOf(1L), json(answer).ideas().map { it.id })
    }

    @Test
    fun `an artist's catalogue has pages`() {
        val answer = """{"data":{"paidDownloadListingsForCreator":{"nextCursor":"next","listings":[{"price":"200","currency":"EUR","track":{"urn":"soundcloud:tracks:5","title":"T","artist":"A"}}]}}}"""
        assertEquals("next", json(answer).nextCursor())
        assertEquals(5L, json(answer).listedTracks().single().id)
        assertNull(json(answer.replace("\"next\"", "null")).nextCursor())
    }
}
