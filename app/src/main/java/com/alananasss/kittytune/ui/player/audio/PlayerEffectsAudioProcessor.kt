package com.alananasss.kittytune.ui.player.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer

/**
 * Runs the format-preserving, synchronous player effects as one sink stage.
 *
 * Children stay configured even while disabled so a live toggle works without rebuilding the sink.
 * Disabled effects need neither a PCM copy nor an output buffer. The final copy is intentional:
 * output must not outlive codec-owned input or a child's reusable buffer during sink backpressure.
 * Effects used directly (for example by export) retain their original AudioProcessor behavior.
 */
class PlayerEffectsAudioProcessor(
    private val effects: Array<BypassableAudioProcessor>,
    private val deck: FxDeck? = null,
) : BaseAudioProcessor() {
    private val pendingActive = BooleanArray(effects.size)
    private val active = BooleanArray(effects.size)

    // Android's standard quad, 5.1 and 7.1 layouts have paired fronts and
    // surrounds. Never mix center/LFE as though they were another stereo pair.
    private class PairLane(val first: Int) {
        val deck = FxDeck()
        val chain = deck.creativeChain()
    }
    private var lanes = emptyArray<PairLane>()
    private var scratch = AudioProcessor.EMPTY_BUFFER
    private var pairFormat: AudioProcessor.AudioFormat? = null

    private fun stereoFormat(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat? {
        if (deck == null || (f.channelCount != 4 && f.channelCount != 6 && f.channelCount != 8)) return null
        if (f.encoding != C.ENCODING_PCM_16BIT && f.encoding != C.ENCODING_PCM_FLOAT) return null
        return AudioProcessor.AudioFormat(f.sampleRate, 2, f.encoding)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val childFormat = stereoFormat(inputAudioFormat) ?: inputAudioFormat
        for (i in effects.indices) {
            val output = effects[i].configure(childFormat)
            // This composition is only valid for identity formats, not resamplers or buffered DSP.
            check(output == AudioProcessor.AudioFormat.NOT_SET || output == childFormat)
            pendingActive[i] = output != AudioProcessor.AudioFormat.NOT_SET
        }
        return if (pendingActive.any { it }) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        deck?.beginBlock(inputBuffer.remaining() / inputAudioFormat.bytesPerFrame, inputAudioFormat.sampleRate)
        val format = pairFormat
        if (format != null) {
            val state = deck?.appliedEffects
            if (state != null && com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(
                    com.alananasss.kittytune.audio.AudioStage.PLAYER_FX
                )
            ) {
                for (lane in lanes) {
                    lane.deck.publish(state)
                    lane.deck.beginBlock(inputBuffer.remaining() / inputAudioFormat.bytesPerFrame, format.sampleRate)
                }
                if (effects.any { it.effectEnabled }) {
                    renderSurround(inputBuffer, format)
                    return
                }
            }
            replaceOutputBuffer(inputBuffer.remaining()).put(inputBuffer).flip()
            return
        }
        val pcm = processBlock(inputBuffer)
        replaceOutputBuffer(pcm.remaining()).put(pcm).flip()
    }

    private fun processBlock(inputBuffer: ByteBuffer): ByteBuffer {
        var pcm = inputBuffer
        for (i in effects.indices) {
            val effect = effects[i]
            if (active[i] && effect.effectEnabled) {
                effect.queueInput(pcm)
                // All BypassableAudioProcessor effects consume one complete block and emit it
                // synchronously. Keep this invariant explicit if an effect changes in the future.
                check(!pcm.hasRemaining())
                pcm = effect.output
            }
        }
        return pcm
    }

    private fun renderSurround(input: ByteBuffer, format: AudioProcessor.AudioFormat) {
        val stride = inputAudioFormat.bytesPerFrame
        val frames = input.remaining() / stride
        val pairSize = format.bytesPerFrame
        val bytes = frames * pairSize
        if (scratch.capacity() < bytes) {
            scratch = ByteBuffer.allocateDirect(bytes).order(java.nio.ByteOrder.nativeOrder())
        }
        val output = replaceOutputBuffer(input.remaining())
        output.put(input).flip()
        for (index in 0..lanes.size) {
            val lane = if (index == 0) null else lanes[index - 1]
            val offset = (lane?.first ?: 0) * (pairSize / 2)
            scratch.clear()
            if (pairSize == 4) {
                repeat(frames) { scratch.putInt(output.getInt(it * stride + offset)) }
            } else {
                repeat(frames) { scratch.putLong(output.getLong(it * stride + offset)) }
            }
            scratch.flip()
            val rendered = (lane?.chain ?: this).processBlock(scratch)
            if (pairSize == 4) {
                repeat(frames) { output.putInt(it * stride + offset, rendered.int) }
            } else {
                repeat(frames) { output.putLong(it * stride + offset, rendered.long) }
            }
        }
    }

    private fun clearPairs() {
        lanes.forEach { it.chain.reset() }
        lanes = emptyArray()
        pairFormat = null
        scratch = AudioProcessor.EMPTY_BUFFER
    }

    override fun onQueueEndOfStream() {
        lanes.forEach { it.chain.queueEndOfStream() }
        effects.forEach { it.queueEndOfStream() }
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        clearPairs()
        pairFormat = stereoFormat(inputAudioFormat)
        pairFormat?.let { format ->
            // The original processors own the front pair. Build only the
            // additional histories here, never in the middle of a PCM block.
            val indices = when (inputAudioFormat.channelCount) {
                4 -> intArrayOf(2)
                6 -> intArrayOf(4)
                else -> intArrayOf(4, 6)
            }
            lanes = Array(indices.size) { i ->
                PairLane(indices[i]).also {
                    it.chain.configure(format)
                    it.chain.flush(streamMetadata)
                }
            }
        }
        pendingActive.copyInto(active)
        effects.forEach { it.flush(streamMetadata) }
    }

    override fun onReset() {
        clearPairs()
        active.fill(false)
        pendingActive.fill(false)
        effects.forEach { it.reset() }
    }
}
