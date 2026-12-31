package com.alananasss.kittytune.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/** Pairing with, and finding again, a device behind a firewall that refuses incoming calls. */
class SyncCallbackTest {
    private val phone = PairingPayload("192.168.1.50", 47653, "phone-secret-phone-secret", "phone", "Phone", "android", listOf("192.168.1.50"))

    @Test fun onlyTheDeviceWhoseCodeWasScannedReadsWhoIsWaiting() {
        val sealed = SyncCallback.seal(phone, "pc", "pc-secret")
        assertEquals(phone, SyncCallback.open(sealed, "pc", "pc-secret"))
        assertNull(SyncCallback.open(sealed, "pc", "another-secret"))
        assertNull(SyncCallback.open(sealed, "another-pc", "pc-secret"))
        assertNull(SyncCallback.open("not base64 !", "pc", "pc-secret"))
        assertNull(SyncCallback.open("", "pc", "pc-secret"))
        assertFalse("the secret never travels in the clear", sealed.contains("phone-secret"))
    }

    @Test fun everyOtherAddressOfTheNetworkIsAsked() {
        fun around(ip: String, prefix: Int) = SyncDiscovery.neighboursOf(InetAddress.getByName(ip), prefix).map { it.hostAddress }
        val home = around("192.168.1.121", 24)
        assertEquals(253, home.size)
        assertEquals("192.168.1.1" to "192.168.1.254", home.first() to home.last())
        assertFalse("192.168.1.121" in home)
        assertEquals(listOf("10.0.0.1"), around("10.0.0.2", 30))

        val wide = around("10.4.6.9", 22)
        assertEquals(1021, wide.size)
        assertTrue("its own /24 comes first", wide.take(255).all { it.startsWith("10.4.6.") })
        assertTrue("10.4.4.1" in wide && "10.4.7.254" in wide)

        assertEquals("a network this large is not swept whole", 253, around("172.16.5.4", 16).size)
        assertEquals(emptyList<String>(), around("10.0.0.2", 32))
    }
}
