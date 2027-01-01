package com.alananasss.kittytune.wear.playback

import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.alananasss.kittytune.wear.presentation.volume.VolumeSanitizer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.pow

/**
 * The watch's own volume, in finer steps than the watch has. The system goes to the step above what was asked and the
 * player, by [gain], a little below it: the crown then turns by the same 5% here as on the phone.
 */
class WatchVolume(private val system: SystemVolume) {
    private var asked: Float? = null
    private var askedLevel = 0

    /** What was asked, until someone else moves the volume: the watch's own keys, or headphones with their own. */
    val volume: Float
        get() = asked?.takeIf { system.level == askedLevel } ?: position(system.level)

    /** How loud the player has to play for the ear to hear [volume]. */
    val gain: Float
        get() {
            val fine = asked?.takeIf { system.level == askedLevel } ?: return 1f
            return gain(fine * steps, askedLevel - system.low) { system.decibels(system.low + it) }
        }

    private val steps get() = (system.high - system.low).coerceAtLeast(1)

    fun set(volume: Float) {
        val fine = VolumeSanitizer.sanitize(volume)
        val level = (system.low + levelAbove(fine * steps)).coerceIn(system.low, system.high)
        if (system.level != level) system.level = level
        // Refused, or kept lower to protect the ears: what the system says is what is heard.
        asked = fine.takeIf { system.level == level }
        askedLevel = level
    }

    private fun position(level: Int) = ((level - system.low).toFloat() / steps).coerceIn(0f, 1f)

    internal companion object {
        private const val ON_A_STEP = 0.001f

        fun levelAbove(position: Float): Int = ceil(position - ON_A_STEP).toInt().coerceAtLeast(0)

        /** Between two of the system's steps, as far in decibels as [position] is in steps. */
        fun gain(position: Float, level: Int, decibels: (Int) -> Float): Float {
            val below = (level - position).coerceIn(0f, 1f)
            if (level <= 0 || below < ON_A_STEP) return 1f
            val quieter = decibels(level - 1)
            val louder = decibels(level)
            // Under the first step there is silence, which has no decibels.
            if (level == 1 || !quieter.isFinite() || !louder.isFinite()) return 1f - below
            return 10f.pow(-abs(louder - quieter) * below / 20f)
        }
    }
}

/** The steps the system has for music. */
interface SystemVolume {
    val low: Int
    val high: Int
    var level: Int
    fun decibels(level: Int): Float
}

class AudioManagerVolume(private val audio: AudioManager) : SystemVolume {
    override val low get() = audio.getStreamMinVolume(AudioManager.STREAM_MUSIC)
    override val high get() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    override var level: Int
        get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        set(value) = audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)

    override fun decibels(level: Int): Float = runCatching {
        audio.getStreamVolumeDb(AudioManager.STREAM_MUSIC, level, output())
    }.getOrDefault(Float.NaN)

    /** Where the music goes, as far as one can tell: headphones before the watch's own speaker. */
    private fun output(): Int {
        val types = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
        return HEADPHONES.firstOrNull { it in types } ?: AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
    }

    private companion object {
        val HEADPHONES = listOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
        )
    }
}
