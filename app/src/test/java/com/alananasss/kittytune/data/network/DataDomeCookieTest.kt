package com.alananasss.kittytune.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The HTTP DataDome cookie flow mirrors the official app's SDK instead of showing a WebView. */
class DataDomeCookieTest {

    private val signals = DataDomeCookie.DeviceSignals(
        osRelease = "14",
        osName = "UPSIDE_DOWN_CAKE",
        osVersion = 34,
        screenWidth = 1080,
        screenHeight = 2400,
        density = "2.625",
        model = "Pixel 8",
        product = "shiba",
        manufacturer = "Google",
        device = "shiba",
        hardware = "google",
        fingerprint = "google/shiba/shiba:14/AP2A.240805.005/12025142:user/release-keys",
        tags = "release-keys",
        androidId = "0123456789abcdef",
    )

    @Test
    fun `parses the cookie and lifetime from the SDK reply`() {
        val issued = DataDomeCookie.parseSdkResponse(
            """{"status":200,"cookie":"datadome=abc~def_123; Max-Age=31536000; Domain=.soundcloud.com; Path=/; Secure; SameSite=Lax"}"""
        )
        assertEquals("abc~def_123", issued?.value)
        assertEquals(31_536_000L, issued?.maxAgeSeconds)
        assertEquals("rawvalue", DataDomeCookie.parseIssuedCookie("rawvalue")?.value)
        assertNull(DataDomeCookie.parseIssuedCookie("datadome=; Max-Age=10"))
        assertNull(DataDomeCookie.parseSdkResponse("not json"))
    }

    @Test
    fun `builds the same cookie bootstrap form as the official SDK`() {
        val fields = DataDomeCookie.formFields(
            host = "api-mobile.soundcloud.com",
            cookieValue = null,
            signals = DataDomeCookie.legacySignalsFrom(signals),
            userAgent = "SoundCloud/test",
        )
        assertEquals("", fields["cid"])
        assertEquals(DataDomeCookie.CLIENT_KEY, fields["ddk"])
        assertEquals("api-mobile.soundcloud.com", fields["request"])
        assertEquals("SoundCloud/test", fields["ua"])
        assertEquals("[]", fields["events"])
        assertEquals("android-java-okhttp", fields["inte"])
        assertEquals(DataDomeCookie.SDK_VERSION, fields["ddv"])
        assertEquals(RetrofitClient.SOUNDCLOUD_APP_VERSION, fields["ddvc"])
        assertEquals("Android", fields["os"])
        assertEquals("14", fields["osr"])
        assertEquals("UPSIDE_DOWN_CAKE", fields["osn"])
        assertEquals("34", fields["osv"])
        assertEquals("1080", fields["screen_x"])
        assertEquals("2400", fields["screen_y"])
        assertEquals("2.625", fields["screen_d"])
        assertEquals("Pixel 8", fields["mdl"])
        assertEquals("0123456789abcdef", fields["d_ifv"])
        assertTrue(fields.keys.containsAll(setOf("prd", "mnf", "dev", "hrd", "fgp", "tgs", "camera")))
    }

    @Test
    fun `tells a DataDome refusal apart from SoundCloud's own forbidden answers`() {
        assertTrue(DataDomeCookie.isChallenge(403, "3", null, ""))
        assertTrue(DataDomeCookie.isChallenge(403, null, "cid", ""))
        assertTrue(DataDomeCookie.isChallenge(403, null, null, """{"url":"https://geo.captcha-delivery.com/interstitial/?x=1"}"""))
        assertTrue(DataDomeCookie.isChallenge(200, "3", null, ""))
        assertFalse(DataDomeCookie.isChallenge(403, null, null, """{"reason":"confirm_email"}"""))
        assertFalse(DataDomeCookie.isChallenge(404, null, null, "captcha-delivery.com"))
        assertFalse(DataDomeCookie.isChallenge(429, null, null, "rate"))
    }
}
