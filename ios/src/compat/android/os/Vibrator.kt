@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package android.os

import platform.CoreHaptics.CHHapticEngine
import platform.CoreHaptics.CHHapticEvent
import platform.CoreHaptics.CHHapticEventParameter
import platform.CoreHaptics.CHHapticEventParameterIDHapticIntensity
import platform.CoreHaptics.CHHapticEventParameterIDHapticSharpness
import platform.CoreHaptics.CHHapticEventTypeHapticContinuous
import platform.CoreHaptics.CHHapticEventTypeHapticTransient
import platform.CoreHaptics.CHHapticPattern
import platform.CoreHaptics.CHHapticPatternPlayerProtocol

/** Android's vibrations as Core Haptics events: each piece has a start and a length in ms, a strength and a sharpness. */
class VibrationEffect internal constructor(internal val pieces: List<Piece>) {
    internal class Piece(val at: Long, val length: Long, val strength: Float, val sharpness: Float)
    class Composition internal constructor() {
        private val pieces = ArrayList<Piece>(); private var at = 0L
        fun addPrimitive(id: Int, scale: Float = 1f, delay: Int = 0) = apply {
            at += delay
            val (length, sharpness) = when (id) { PRIMITIVE_CLICK -> 0L to 0.6f; PRIMITIVE_THUD -> 60L to 0.05f; PRIMITIVE_SPIN -> 120L to 0.3f; PRIMITIVE_QUICK_RISE -> 100L to 0.4f; PRIMITIVE_SLOW_RISE -> 300L to 0.3f; PRIMITIVE_QUICK_FALL -> 80L to 0.4f; PRIMITIVE_TICK -> 0L to 0.9f; else -> 0L to 0.2f }
            pieces += Piece(at, length, scale, sharpness); at += maxOf(length, 12)
        }
        fun compose() = VibrationEffect(pieces)
        companion object { const val PRIMITIVE_CLICK = 1; const val PRIMITIVE_THUD = 2; const val PRIMITIVE_SPIN = 3; const val PRIMITIVE_QUICK_RISE = 4; const val PRIMITIVE_SLOW_RISE = 5; const val PRIMITIVE_QUICK_FALL = 6; const val PRIMITIVE_TICK = 7; const val PRIMITIVE_LOW_TICK = 8 }
    }
    companion object {
        const val DEFAULT_AMPLITUDE = -1; const val EFFECT_CLICK = 0; const val EFFECT_DOUBLE_CLICK = 1; const val EFFECT_TICK = 2; const val EFFECT_HEAVY_CLICK = 5
        private fun strength(amplitude: Int) = if (amplitude < 0) 0.6f else amplitude / 255f
        fun createOneShot(milliseconds: Long, amplitude: Int) = VibrationEffect(listOf(Piece(0, milliseconds, strength(amplitude), 0.3f)))
        fun createWaveform(timings: LongArray, amplitudes: IntArray, repeat: Int): VibrationEffect {
            var at = 0L
            return VibrationEffect(timings.indices.mapNotNull { i -> val start = at; at += timings[i]; if (amplitudes[i] == 0 || timings[i] == 0L) null else Piece(start, timings[i], strength(amplitudes[i]), 0.3f) })
        }
        fun createWaveform(timings: LongArray, repeat: Int) = createWaveform(timings, IntArray(timings.size) { if (it % 2 == 0) 0 else DEFAULT_AMPLITUDE }, repeat)
        fun createPredefined(id: Int) = VibrationEffect(when (id) { EFFECT_DOUBLE_CLICK -> listOf(Piece(0, 0, 0.7f, 0.6f), Piece(100, 0, 0.7f, 0.6f)); EFFECT_TICK -> listOf(Piece(0, 0, 0.4f, 0.9f)); EFFECT_HEAVY_CLICK -> listOf(Piece(0, 0, 1f, 0.4f)); else -> listOf(Piece(0, 0, 0.7f, 0.6f)) })
        fun startComposition() = Composition()
    }
}

class Vibrator internal constructor() {
    private val able = CHHapticEngine.capabilitiesForHardware().supportsHaptics
    private val lock = Any()
    private var engine: CHHapticEngine? = null
    private var playing: CHHapticPatternPlayerProtocol? = null
    fun hasVibrator() = able
    fun hasAmplitudeControl() = able
    fun areAllPrimitivesSupported(vararg ids: Int) = able
    fun arePrimitivesSupported(vararg ids: Int) = BooleanArray(ids.size) { able }
    fun vibrate(milliseconds: Long) = vibrate(VibrationEffect.createOneShot(milliseconds, VibrationEffect.DEFAULT_AMPLITUDE))
    fun vibrate(effect: VibrationEffect) { if (able && effect.pieces.isNotEmpty()) synchronized(lock) {
        // The system stops the engine in the background or during a call: starting it again is free when it runs.
        val ready = engine ?: CHHapticEngine(andReturnError = null).also { it.playsHapticsOnly = true; it.autoShutdownEnabled = true; engine = it }
        if (!ready.startAndReturnError(null)) { engine = null; return@synchronized }
        val events = effect.pieces.map { p ->
            val parameters = listOf(CHHapticEventParameter(CHHapticEventParameterIDHapticIntensity, p.strength.coerceIn(0f, 1f)), CHHapticEventParameter(CHHapticEventParameterIDHapticSharpness, p.sharpness))
            if (p.length < 25) CHHapticEvent(CHHapticEventTypeHapticTransient, parameters, p.at / 1000.0) else CHHapticEvent(CHHapticEventTypeHapticContinuous, parameters, p.at / 1000.0, p.length / 1000.0)
        }
        playing = ready.createPlayerWithPattern(CHHapticPattern(events = events, parameters = emptyList<Any>(), error = null), null)?.also { it.startAtTime(0.0, null) }
    } }
    fun cancel() = synchronized(lock) { playing?.stopAtTime(0.0, null); playing = null }
}
class VibratorManager internal constructor() { val defaultVibrator = Vibrator() }
