package com.alananasss.kittytune.audio.usb

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.alananasss.kittytune.audio.AudioRoutingMatrix

@UnstableApi
class BitPerfectAudioProcessorChain(
    userProcessors: Array<AudioProcessor>,
    private val tail: AudioProcessor,
) : DefaultAudioSink.DefaultAudioProcessorChain(*userProcessors) {

    private val standardChain: Array<AudioProcessor> = super.getAudioProcessors() + tail
    private val bitPerfectDirectChain: Array<AudioProcessor> = arrayOf(tail)

    override fun getAudioProcessors(): Array<AudioProcessor> {
        return if (AudioRoutingMatrix.isBitPerfectActive()) {
            bitPerfectDirectChain
        } else {
            standardChain
        }
    }

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        if (AudioRoutingMatrix.isBitPerfectActive()) {
            super.applyPlaybackParameters(PlaybackParameters.DEFAULT)
            return PlaybackParameters.DEFAULT
        }
        return super.applyPlaybackParameters(playbackParameters)
    }

    override fun getMediaDuration(playoutDuration: Long): Long {
        if (AudioRoutingMatrix.isBitPerfectActive()) return playoutDuration
        return super.getMediaDuration(playoutDuration)
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean {
        if (AudioRoutingMatrix.isBitPerfectActive()) {
            super.applySkipSilenceEnabled(false)
            return false
        }
        return super.applySkipSilenceEnabled(skipSilenceEnabled)
    }
}
