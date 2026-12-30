package com.alananasss.kittytune.audio.automix

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer

@UnstableApi
internal class AutoMixAudioClockRenderer(
    renderer: Renderer,
    private val needsClock: () -> Boolean,
) : ForwardingRenderer(renderer) {

    override fun getDurationToProgressUs(positionUs: Long, elapsedRealtimeUs: Long): Long {
        val delayUs = super.getDurationToProgressUs(positionUs, elapsedRealtimeUs)
        return if (delayUs > MAX_DELAY_US && state == Renderer.STATE_STARTED && needsClock()) {
            MAX_DELAY_US
        } else delayUs
    }

    private companion object {
        const val MAX_DELAY_US = 30_000L
    }
}
