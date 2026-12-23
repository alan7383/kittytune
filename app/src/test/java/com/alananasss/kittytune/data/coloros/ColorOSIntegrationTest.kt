package com.alananasss.kittytune.data.coloros

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorOSIntegrationTest {
    @Test
    fun `every OPlus ROM is recognised by its own property`() {
        for (property in ColorOSIntegration.ROM_PROPERTIES) {
            assertTrue(property, ColorOSIntegration.isColorOSRom { if (it == property) "V17.0.0" else "" })
        }
    }

    @Test
    fun `other ROMs are not, even when the property lookup fails`() {
        assertFalse(ColorOSIntegration.isColorOSRom { "" })
        assertFalse(ColorOSIntegration.isColorOSRom { null })
    }
}
