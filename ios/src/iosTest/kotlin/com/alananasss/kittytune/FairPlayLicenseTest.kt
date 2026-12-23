package com.alananasss.kittytune

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FairPlayLicenseTest {
    @Test
    fun readsTheAssetIdFromThePlaylistKeyAddress() {
        assertEquals("7ccb5dd61b9e54db", FairPlayLicense.assetId("skd://7ccb5dd61b9e54db"))
        assertNull(FairPlayLicense.assetId("skd://"))
        assertNull(FairPlayLicense.assetId("https://example.com/key"))
    }

    @Test
    fun sendsTheRequestInTheWebPlayersShape() {
        assertEquals("spc=+/8=&assetId=abc", FairPlayLicense.requestBody(byteArrayOf(-5, -1), "abc"))
    }

    @Test
    fun decodesTheKeyMessageAndRefusesAnythingElse() {
        assertContentEquals(byteArrayOf(-5, -1), FairPlayLicense.parseResponse(" +/8=\n"))
        assertNull(FairPlayLicense.parseResponse("Forbidden!"))
        assertNull(FairPlayLicense.parseResponse(""))
    }
}
