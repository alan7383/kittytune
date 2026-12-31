package com.alananasss.kittytune.audio.usb

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.alananasss.kittytune.audio.AudioRoutingMatrix
import com.alananasss.kittytune.audio.automix.SignalsmithStretchProcessor

// Audio processor chain with true Bit-Perfect support.
//
// When Bit-Perfect mode is active (AudioRoutingMatrix.isBitPerfectActive() == true),
// the built-in SilenceSkippingAudioProcessor and SonicAudioProcessor, as well as the
// user's DSP processors, are fully removed from the signal path. ONLY [tail]
// (BitPerfectContainerAudioProcessor) is handed to the sink. This prevents
// 24/32-bit Hi-Res FLAC/WAV files from being silently down-converted to 16 bits.
@UnstableApi
class BitPerfectAudioProcessorChain(
    userProcessors: Array<AudioProcessor>,
    private val tail: AudioProcessor,
    private val signalsmith: SignalsmithStretchProcessor? = null,
    private val useSignalsmith: () -> Boolean = { false },
) : DefaultAudioSink.DefaultAudioProcessorChain(*userProcessors) {

    private val dspChainWithTail: Array<AudioProcessor> = arrayOf(*super.getAudioProcessors(), tail)
    private val bitPerfectDirectChain: Array<AudioProcessor> = arrayOf(tail)

    private fun signalsmithActive(): Boolean =
        signalsmith != null && SignalsmithStretchProcessor.available && useSignalsmith()

    override fun getAudioProcessors(): Array<AudioProcessor> {
        return if (AudioRoutingMatrix.isBitPerfectActive()) {
            bitPerfectDirectChain
        } else {
            dspChainWithTail
        }
    }

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        if (AudioRoutingMatrix.isBitPerfectActive()) {
            signalsmith?.setSpeed(1f)
            signalsmith?.setPitch(1f)
            super.applyPlaybackParameters(PlaybackParameters.DEFAULT)
            return PlaybackParameters.DEFAULT
        }
        if (signalsmithActive()) {
            signalsmith?.applyPlaybackParameters(playbackParameters.speed, playbackParameters.pitch)
            super.applyPlaybackParameters(PlaybackParameters.DEFAULT)
            return playbackParameters
        }
        signalsmith?.setSpeed(1f)
        signalsmith?.setPitch(1f)
        return super.applyPlaybackParameters(playbackParameters)
    }

    override fun getMediaDuration(playoutDuration: Long): Long {
        if (AudioRoutingMatrix.isBitPerfectActive()) return playoutDuration
        val ss = signalsmith
        if (ss != null && ss.isStretching()) {
            return ss.getMediaDuration(playoutDuration)
        }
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
