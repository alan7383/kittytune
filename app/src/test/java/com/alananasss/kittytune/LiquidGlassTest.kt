package com.alananasss.kittytune

import androidx.compose.ui.geometry.Offset
import com.alananasss.kittytune.ui.design.MiuixComponent
import com.alananasss.kittytune.ui.design.MiuixPreferences
import com.alananasss.kittytune.ui.glass.GlassComponent
import com.alananasss.kittytune.ui.glass.GlassPreferences
import com.alananasss.kittytune.ui.glass.motion.MAX_PRESS_SCALE
import com.alananasss.kittytune.ui.glass.motion.glassPressTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LiquidGlassTest {
    private fun press(w: Float, h: Float, drag: Offset = Offset.Zero, progress: Float = 1f, swell: Float = 10f) =
        glassPressTransform(w, h, progress, drag, swellPx = swell, maxLeanPx = 10f)

    @Test
    fun `a small button never balloons however far the finger goes`() {
        for (side in listOf(60f, 90f, 120f)) for (drag in listOf(0f, 50f, 400f, 4000f)) {
            for (direction in listOf(Offset(1f, 0f), Offset(0f, -1f), Offset(0.7f, 0.7f))) {
                val t = press(side, side, direction * drag, swell = 60f)
                assertTrue("$side $drag $t", t.scaleX <= MAX_PRESS_SCALE && t.scaleY <= MAX_PRESS_SCALE)
                assertTrue("$side $drag $t", abs(t.translationX) <= side * 0.1f && abs(t.translationY) <= side * 0.1f)
            }
        }
    }

    @Test
    fun `a round button stays nearly round`() {
        val t = press(90f, 90f, Offset(900f, 0f))
        assertTrue("$t", t.scaleX / t.scaleY < 1.1f)
        val still = press(90f, 90f)
        assertEquals(still.scaleX, still.scaleY, 0f)
        assertTrue(still.scaleX > 1.05f)
    }

    @Test
    fun `a wide panel does not grow past its margins`() {
        val width = 900f
        val growth = width * (press(width, 160f, swell = 8f).scaleX - 1f)
        assertTrue("grew $growth px", growth <= 2 * 8f * 1.1f)
    }

    @Test
    fun `glass at rest is untouched`() {
        val t = press(90f, 90f, Offset(40f, 10f), progress = 0f)
        assertEquals(listOf(1f, 1f, 0f, 0f), listOf(t.scaleX, t.scaleY, t.translationX, t.translationY))
    }

    @Test
    fun `components added by an update follow their default and choices are kept`() {
        val saved = setOf(GlassComponent.BUTTONS.key)
        val migrated = GlassPreferences.storedComponents(saved, known = null)
        assertTrue(GlassComponent.TABS in migrated)
        assertFalse(GlassComponent.SLIDERS in migrated)
        val all = GlassComponent.entries.map { it.key }.toSet()
        assertEquals(setOf(GlassComponent.BUTTONS), GlassPreferences.storedComponents(saved, all))
    }

    @Test
    fun `MIUIX keeps saved choices and turns on what an update adds`() {
        val saved = setOf(MiuixComponent.NAVIGATION.key)
        val migrated = MiuixPreferences.storedComponents(saved, known = null)
        assertTrue(MiuixComponent.TABS in migrated)
        assertFalse(MiuixComponent.SWITCHES in migrated)
        val all = MiuixComponent.entries.map { it.key }.toSet()
        assertEquals(setOf(MiuixComponent.NAVIGATION), MiuixPreferences.storedComponents(saved, all))
    }
}
