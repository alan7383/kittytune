package com.alananasss.kittytune.ui.player.slider

import androidx.compose.runtime.mutableStateOf
import com.alananasss.kittytune.data.CrossfadePlayback
import com.alananasss.kittytune.data.PlaybackTrackKey
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MixTransitionTest {
    @Test
    fun glowFollowsTheSelectedRecordingAndClearsOnCancel() {
        val track = PlaybackTrackKey("soundcloud", "42")
        val otherRecording = PlaybackTrackKey("local", "42")
        val fade = CrossfadePlayback(1L, track, progress = 0.5f)
        val playback = mutableStateOf<CrossfadePlayback?>(fade)
        val beatsLeft = mutableStateOf<Int?>(null)
        val countdown = mutableStateOf(0.8f)
        val pulse = mutableStateOf(1f)
        val mix = MixTransition(track, playback, beatsLeft, countdown, pulse)
        mix.follow(fade, 0.1f)

        assertTrue(mix.glowIntensity() > 0f)
        assertEquals(0f, MixTransition(otherRecording, playback, beatsLeft, countdown, pulse).glowIntensity())

        playback.value = null
        assertEquals(0f, mix.glowIntensity())
        playback.value = CrossfadePlayback(2L, track)
        assertEquals(0f, mix.glowIntensity())
    }

    @Test
    fun cancelledCountdownHidesGlowBeforeTheTweenFinishes() {
        val playback = mutableStateOf<CrossfadePlayback?>(null)
        val beatsLeft = mutableStateOf<Int?>(2)
        val mix = MixTransition(
            PlaybackTrackKey("soundcloud", "42"), playback, beatsLeft, mutableStateOf(1f), mutableStateOf(1f),
        )
        assertTrue(mix.glowIntensity() > 0f)
        beatsLeft.value = null
        assertEquals(0f, mix.glowIntensity())
    }
}
