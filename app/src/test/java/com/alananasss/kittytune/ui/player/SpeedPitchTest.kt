package com.alananasss.kittytune.ui.player

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class SpeedPitchTest {
    @Test fun unlinkKeepsPitchWhenSpeedDrops() {
        val fixed = AudioEffectsState(speed = 1.25f).withPitchLink(false).copy(speed = 1.1f)
        assertEquals(1.25f, fixed.playbackPitch, 0f)
        assertEquals(1.1f, fixed.withPitchLink(true).playbackPitch, 0f)
        assertEquals(1f, fixed.copy(isPitchEnabled = false).playbackPitch, 0f)
    }

    @Test fun oldAndNewPresets() {
        val gson = Gson()
        val old = gson.fromJson("""{"speed":1.25,"isPitchEnabled":true}""", AudioEffectsState::class.java)
        assertEquals(1.25f, old.playbackPitch, 0f)
        val custom = old.copy(fixedPitch = 0.873f)
        assertEquals(custom, gson.fromJson(gson.toJson(custom), AudioEffectsState::class.java))
        assertEquals(1f, old.copy(isPitchEnabled = false).withPitchLink(false).playbackPitch, 0f)
    }

    @Test fun validateManualInputs() {
        for (text in listOf("0,873", "0.873")) assertEquals(0.873f, parseMultiplier(text)!!, 0f)
        for (text in listOf("", "NaN", "1e0", "0.499", "1.2345", "2.001")) assertNull(parseMultiplier(text))
        assertEquals(0.5f, parseMultiplier(".5")!!, 0f)
        assertEquals(2f, parseMultiplier("2")!!, 0f)
    }

    @Test fun sliderStepsDoNotQuantizeManualEntry() {
        assertEquals(14, multiplierSteps(1f, 10))
        assertEquals(29, multiplierSteps(1f, 20))
        assertEquals(59, multiplierSteps(1f, 40))
        assertEquals(0, multiplierSteps(0.873f, 40))
        assertEquals(0.875f, snapMultiplier(0.873f, 40), 0f)
    }

    @Test fun formatMultiplierAvoidsFloatNoise() {
        assertEquals("1×", multiplierText(1f))
        assertEquals("1.1×", multiplierText(1.1000001f))
        assertEquals("0.873×", multiplierText(0.873f))
        assertEquals("0.025×", multiplierText(1f / 40))
    }
}
