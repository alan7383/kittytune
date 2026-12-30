package com.alananasss.kittytune.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoNetworkTest {
    @Test
    fun onlyFreeNetworksCountAsWifi() {
        assertEquals(AutoNetwork.READY, autoNetwork(online = true, metered = false, cellular = false, wifiOnly = true))
        assertEquals(AutoNetwork.WAITING_FOR_WIFI, autoNetwork(online = true, metered = true, cellular = false, wifiOnly = true))
        assertEquals(AutoNetwork.WAITING_FOR_WIFI, autoNetwork(online = true, metered = false, cellular = true, wifiOnly = true))
        assertEquals(AutoNetwork.READY, autoNetwork(online = true, metered = true, cellular = true, wifiOnly = false))
        assertEquals(AutoNetwork.OFFLINE, autoNetwork(online = false, metered = false, cellular = false, wifiOnly = false))
    }
}
