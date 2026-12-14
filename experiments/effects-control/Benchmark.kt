package com.alananasss.kittytune.ui.player.audio

import com.alananasss.kittytune.ui.player.AudioEffectsState
import kotlin.math.pow

object EffectsControlBenchmark {
    @JvmStatic fun main(args: Array<String>) {
        val old = listOf(LegacyFxDeck(), LegacyFxDeck())
        val fresh = listOf(FxDeck(), FxDeck())
        val states = List(101) { AudioEffectsState(is8DEnabled = true, eightDSpeed = it / 100f) }
        // Both setters receive exactly the same control stream; no PCM playback claim.
        fun run(optimized: Boolean, count: Int): Long {
            val start = System.nanoTime()
            repeat(count) { i ->
                val state = states[i % states.size]
                if (optimized) fresh.forEach { it.applyEffects(state) }
                else old.forEach { it.applyEffects(state) }
            }
            return System.nanoTime() - start
        }
        repeat(5) { run(false, 500); run(true, 500) }
        println("process,round,updates,two_decks_before_ns,two_decks_after_ns")
        repeat(15) { round ->
            val first = run(round % 2 == 0, 2000)
            val second = run(round % 2 != 0, 2000)
            val before = if (round % 2 == 0) second else first
            val after = if (round % 2 == 0) first else second
            println("${args[0]},$round,2000,$before,$after")
        }
        java.lang.ref.Reference.reachabilityFence(old)
        java.lang.ref.Reference.reachabilityFence(fresh)
    }
}

object EffectsCurveBenchmark {
    @JvmStatic fun main(args: Array<String>) {
        val states = List(101) { j -> List(16) { i -> ((i * 3 + j) % 25 - 12).toFloat() } }
        val frequencies = FloatArray(129) { i -> (25.0 * 800.0.pow((i.toFloat() / 128f).toDouble())).toFloat() }
        var checksum = 0.0
        fun run(fresh: Boolean, count: Int): Long {
            val start = System.nanoTime()
            repeat(count) { i ->
                val gains = states[i % states.size]
                if (fresh) {
                    val curve = EqualizerCurveData(gains, -1.5f)
                    checksum += curve.samples.sum() + curve.nodes.sum()
                } else {
                    for (f in frequencies) checksum += EqualizerAudioProcessor.computeResponseDbAt(f, gains, -1.5f)
                    for (f in EqualizerAudioProcessor.BAND_FREQUENCIES) checksum += EqualizerAudioProcessor.computeResponseDbAt(f, gains, -1.5f)
                }
            }
            return System.nanoTime() - start
        }
        repeat(5) { run(false, 100); run(true, 100) }
        println("process,round,curves,before_ns,after_ns")
        repeat(15) { round ->
            val first = run(round % 2 == 0, 500)
            val second = run(round % 2 != 0, 500)
            println("${args[0]},$round,500,${if (round % 2 == 0) second else first},${if (round % 2 == 0) first else second}")
        }
        System.err.println("checksum=$checksum; curve construction only; redraws reuse cached samples")
    }
}
