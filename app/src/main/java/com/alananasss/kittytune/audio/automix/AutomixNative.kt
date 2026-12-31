package com.alananasss.kittytune.audio.automix

import android.util.Log

object AutomixNative {

    private const val TAG = "AutomixNative"

    val available: Boolean by lazy {
        try {
            System.loadLibrary("kittytune_automix")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "libkittytune_automix failed to load; falling back to Kotlin DSP", t)
            false
        }
    }

    val melCount: Int by lazy { if (available) nativeMelCount() else 128 }
    val melSampleRate: Double by lazy { if (available) nativeMelSampleRate() else 22_050.0 }
    val melHop: Int by lazy { if (available) nativeMelHop() else 441 }
    val melFrameRate: Double get() = melSampleRate / melHop

    data class MelSpec(val values: FloatArray, val frames: Int, val mels: Int)

    fun resample(samples: FloatArray, inputRate: Double, outputRate: Double): FloatArray? {
        if (!available || samples.isEmpty() || inputRate <= 0.0 || outputRate <= 0.0) return null
        if (kotlin.math.abs(inputRate - outputRate) < 1.0) return samples
        return runCatching { nativeResample(samples, inputRate, outputRate) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
    }

    fun computeMel(samples: FloatArray, sampleRate: Double = melSampleRate): MelSpec? {
        if (!available || samples.isEmpty()) return null
        val values = runCatching { nativeMelCompute(samples, sampleRate) }.getOrNull() ?: return null
        if (values.isEmpty()) return null
        return MelSpec(values, frames = values.size / melCount, mels = melCount)
    }

    @JvmStatic private external fun nativeResample(samples: FloatArray, inputRate: Double, outputRate: Double): FloatArray
    @JvmStatic private external fun nativeMelCompute(samples: FloatArray, sampleRate: Double): FloatArray
    @JvmStatic private external fun nativeMelCount(): Int
    @JvmStatic private external fun nativeMelSampleRate(): Double
    @JvmStatic private external fun nativeMelHop(): Int
}
