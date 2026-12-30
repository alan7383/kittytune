package com.alananasss.kittytune.audio.automix

import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class DjStemAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var vocalLevel: Float = 1.0f
        private set

    @Volatile
    var drumLevel: Float = 1.0f
        private set

    @Volatile
    var bassLevel: Float = 1.0f
        private set

    @Volatile
    var isEnabled: Boolean = false
        private set

    private var currentVocal = 1.0f
    private var currentDrum = 1.0f
    private var currentBass = 1.0f

    private var sampleRate = 44100

    companion object {
        const val BASS_CROSSOVER_HZ = 160.0
        private const val BYPASS_XFADE_MS = 15f
        private const val DRUM_SUSTAIN_GAIN = 0.35f
    }

    private var bassSplitL: LinkwitzRiley4? = null
    private var bassSplitR: LinkwitzRiley4? = null

    private var bp_b0 = 0f
    private var bp_b1 = 0f
    private var bp_b2 = 0f
    private var bp_a1 = 0f
    private var bp_a2 = 0f
    private var bp_x1 = 0f
    private var bp_x2 = 0f
    private var bp_y1 = 0f
    private var bp_y2 = 0f

    private var hp_b0 = 0f
    private var hp_b1 = 0f
    private var hp_b2 = 0f
    private var hp_a1 = 0f
    private var hp_a2 = 0f
    private var hp_x1 = 0f
    private var hp_x2 = 0f
    private var hp_y1 = 0f
    private var hp_y2 = 0f

    private var fastEnv = 0f
    private var slowEnv = 0f
    private var transientGain = DRUM_SUSTAIN_GAIN

    private var wetBlend = 0f

    fun setStems(vocal: Float, drum: Float, bass: Float) {
        this.vocalLevel = vocal.coerceIn(0.0f, 2.5f)
        this.drumLevel = drum.coerceIn(0.0f, 2.0f)
        this.bassLevel = bass.coerceIn(0.0f, 2.0f)
        this.isEnabled = (abs(vocalLevel - 1.0f) > 0.01f ||
                          abs(drumLevel - 1.0f) > 0.01f ||
                          abs(bassLevel - 1.0f) > 0.01f)
    }

    private val isSettling: Boolean
        get() = abs(currentVocal - vocalLevel) > 0.001f ||
                abs(currentDrum - drumLevel) > 0.001f ||
                abs(currentBass - bassLevel) > 0.001f

    fun setStemLevels(vocal: Float, drum: Float, bass: Float) = setStems(vocal, drum, bass)

    fun triggerDropBassCut() {
        setStems(vocal = vocalLevel, drum = drumLevel, bass = 0.0f)
    }

    fun resetStems() {
        setStems(1.0f, 1.0f, 1.0f)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        setupFilters(inputAudioFormat.sampleRate)
        if (!com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(com.alananasss.kittytune.audio.AudioStage.DJ_STEM)) {
            return inputAudioFormat
        }
        if (inputAudioFormat.encoding != androidx.media3.common.C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun onFlush() {
        if (!isEnabled && !isSettling) resetState()
    }

    override fun onReset() {
        resetState()
    }

    private fun resetState() {
        clearFilterMemory()
        wetBlend = 0f
        currentVocal = vocalLevel
        currentDrum = drumLevel
        currentBass = bassLevel
    }

    private fun clearFilterMemory() {
        bassSplitL?.reset(); bassSplitR?.reset()
        bp_x1 = 0f; bp_x2 = 0f; bp_y1 = 0f; bp_y2 = 0f
        hp_x1 = 0f; hp_x2 = 0f; hp_y1 = 0f; hp_y2 = 0f
        fastEnv = 0f
        slowEnv = 0f
        transientGain = DRUM_SUSTAIN_GAIN
    }

    private fun setupFilters(sr: Int) {
        sampleRate = if (sr > 0) sr else 44100
        val fs = sampleRate.toDouble()

        bassSplitL = LinkwitzRiley4(sampleRate, BASS_CROSSOVER_HZ)
        bassSplitR = LinkwitzRiley4(sampleRate, BASS_CROSSOVER_HZ)

        val f_bp = 1200.0
        val w0_bp = 2.0 * PI * f_bp / fs
        val cos_bp = cos(w0_bp)
        val sin_bp = sin(w0_bp)
        val alpha_bp = sin_bp / (2.0 * 0.8)
        val a0_bp = 1.0 + alpha_bp
        bp_b0 = (alpha_bp / a0_bp).toFloat()
        bp_b1 = 0f
        bp_b2 = (-alpha_bp / a0_bp).toFloat()
        bp_a1 = ((-2.0 * cos_bp) / a0_bp).toFloat()
        bp_a2 = ((1.0 - alpha_bp) / a0_bp).toFloat()

        val f_hp = 4500.0
        val w0_hp = 2.0 * PI * f_hp / fs
        val cos_hp = cos(w0_hp)
        val sin_hp = sin(w0_hp)
        val alpha_hp = sin_hp / (2.0 * 0.7071)
        val a0_hp = 1.0 + alpha_hp
        hp_b0 = (((1.0 + cos_hp) / 2.0) / a0_hp).toFloat()
        hp_b1 = ((-(1.0 + cos_hp)) / a0_hp).toFloat()
        hp_b2 = (((1.0 + cos_hp) / 2.0) / a0_hp).toFloat()
        hp_a1 = ((-2.0 * cos_hp) / a0_hp).toFloat()
        hp_a2 = ((1.0 - alpha_hp) / a0_hp).toFloat()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        if (!com.alananasss.kittytune.audio.AudioRoutingMatrix.isRouted(com.alananasss.kittytune.audio.AudioStage.DJ_STEM) ||
            inputAudioFormat.encoding != androidx.media3.common.C.ENCODING_PCM_16BIT
        ) {
            val passthrough = replaceOutputBuffer(remaining)
            passthrough.put(inputBuffer)
            passthrough.flip()
            return
        }

        val engaged = isEnabled || isSettling
        if ((!engaged && wetBlend <= 0f) || inputAudioFormat.channelCount != 2) {
            clearFilterMemory()
            wetBlend = 0f
            val buffer = replaceOutputBuffer(remaining)
            buffer.put(inputBuffer)
            buffer.flip()
            return
        }

        val buffer = replaceOutputBuffer(remaining)
        val smoothCoeff = (220.5f / sampleRate).coerceIn(0.0005f, 0.5f)
        val fastEnvCoeff = (0.02f * 44100f / sampleRate).coerceIn(0.0005f, 0.5f)
        val slowEnvCoeff = (0.001f * 44100f / sampleRate).coerceIn(0.00002f, 0.5f)
        val xfadeStep = 1000f / (BYPASS_XFADE_MS * sampleRate)
        val gateAttack = (44.1f / sampleRate).coerceAtMost(0.5f)
        val gateRelease = (4.41f / sampleRate).coerceAtMost(0.5f)

        val splitL = bassSplitL ?: LinkwitzRiley4(sampleRate, 160.0).also { bassSplitL = it }
        val splitR = bassSplitR ?: LinkwitzRiley4(sampleRate, 160.0).also { bassSplitR = it }

        while (inputBuffer.remaining() >= 4) {
            val inL = inputBuffer.short.toFloat()
            val inR = inputBuffer.short.toFloat()

            currentVocal += smoothCoeff * (vocalLevel - currentVocal)
            currentDrum += smoothCoeff * (drumLevel - currentDrum)
            currentBass += smoothCoeff * (bassLevel - currentBass)

            val lowL = splitL.low(inL)
            val lowR = splitR.low(inR)
            val highL = splitL.high(inL)
            val highR = splitR.high(inR)

            val mid = 0.5f * (highL + highR)
            val side = 0.5f * (highL - highR)

            val vocalBand = bp_b0 * mid + bp_b1 * bp_x1 + bp_b2 * bp_x2 - bp_a1 * bp_y1 - bp_a2 * bp_y2
            bp_x2 = bp_x1; bp_x1 = mid; bp_y2 = bp_y1; bp_y1 = vocalBand

            val highSig = hp_b0 * mid + hp_b1 * hp_x1 + hp_b2 * hp_x2 - hp_a1 * hp_y1 - hp_a2 * hp_y2
            hp_x2 = hp_x1; hp_x1 = mid; hp_y2 = hp_y1; hp_y1 = highSig

            val absHigh = abs(highSig)
            fastEnv += fastEnvCoeff * (absHigh - fastEnv)
            slowEnv += slowEnvCoeff * (absHigh - slowEnv)
            val isTransient = fastEnv > (slowEnv * 1.6f)
            val gateTarget = if (isTransient) 1f else DRUM_SUSTAIN_GAIN
            val gateCoeff = if (gateTarget > transientGain) gateAttack else gateRelease
            transientGain += gateCoeff * (gateTarget - transientGain)
            val drumTransient = highSig * transientGain

            val remainderMid = mid - vocalBand

            val newMid = (vocalBand * currentVocal) +
                         (drumTransient * (currentDrum - 1.0f)) +
                         (remainderMid * (0.5f + 0.5f * currentDrum))

            val newSide = side * (0.6f + 0.4f * currentVocal)

            var outL = newMid + newSide + lowL * currentBass
            var outR = newMid - newSide + lowR * currentBass

            wetBlend = if (engaged) min(1f, wetBlend + xfadeStep) else max(0f, wetBlend - xfadeStep)
            outL = inL + (outL - inL) * wetBlend
            outR = inR + (outR - inR) * wetBlend

            buffer.putShort(softClipPcm16(outL))
            buffer.putShort(softClipPcm16(outR))
        }

        if (inputBuffer.hasRemaining()) {
            inputBuffer.position(inputBuffer.limit())
        }

        buffer.flip()
    }
}
