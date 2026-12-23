package com.alananasss.kittytune.audio.usb

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import androidx.media3.common.C
import com.alananasss.kittytune.data.local.PlayerPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class UsbAudioStatus(
    val usbDacConnected: Boolean = false, val usbAttached: Boolean = usbDacConnected, val deviceName: String? = null, val bitPerfectActive: Boolean = false,
    val activeSampleRate: Int = 0, val sampleRateHz: Int = activeSampleRate, val activeEncoding: Int = 0, val encodingLabel: String? = null,
    val volumeForcedToMax: Boolean = false, val reason: String = "idle", val failureReason: String = reason, val trackVerified: Boolean = false,
)

/** iOS drives USB DACs itself and lets no app past its mixer, so bit-perfect mode never becomes active here. */
object UsbAudioManager {
    val containerUpgradeTarget = 0
    var onReconfigureRequested: (() -> Unit)? = null
    var onPreferredDeviceChanged: ((AudioDeviceInfo?) -> Unit)? = null
    var onUsbDacDisconnectedWhileActive: (() -> Unit)? = null
    val status: StateFlow<UsbAudioStatus> = MutableStateFlow(UsbAudioStatus())
    val isEffectsSuspendedByBitPerfect: StateFlow<Boolean> = MutableStateFlow(false)
    val automixConflictsWithBitPerfect: StateFlow<Boolean> = MutableStateFlow(false)
    val shouldBypassPcmEffects = false
    fun badgeText() = ""
    fun init(context: Context, preferences: PlayerPreferences) = Unit
    fun onSettingsChanged() = Unit
    fun findUsbDac(): AudioDeviceInfo? = null
    fun mapMedia3EncodingToAudioFormat(media3Encoding: Int) = when (media3Encoding) { C.ENCODING_PCM_24BIT -> AudioFormat.ENCODING_PCM_24BIT_PACKED; C.ENCODING_PCM_32BIT -> AudioFormat.ENCODING_PCM_32BIT; C.ENCODING_PCM_FLOAT -> AudioFormat.ENCODING_PCM_FLOAT; else -> AudioFormat.ENCODING_PCM_16BIT }
    fun mapAudioFormatToMedia3(audioFormatEncoding: Int) = when (audioFormatEncoding) { AudioFormat.ENCODING_PCM_24BIT_PACKED -> C.ENCODING_PCM_24BIT; AudioFormat.ENCODING_PCM_32BIT -> C.ENCODING_PCM_32BIT; AudioFormat.ENCODING_PCM_FLOAT -> C.ENCODING_PCM_FLOAT; else -> C.ENCODING_PCM_16BIT }
    fun onPlaybackFormatChanged(sampleRate: Int, channelCount: Int) = Unit
    fun onPlaybackFormatChanged(sampleRate: Int, channelCount: Int, media3Encoding: Int, trackKey: String? = null) = Unit
    fun onAudioTrackInitialized(sampleRate: Int, channelMask: Int, media3Encoding: Int) = Unit
    fun refresh() = Unit
    fun clearApplied() = Unit
}
