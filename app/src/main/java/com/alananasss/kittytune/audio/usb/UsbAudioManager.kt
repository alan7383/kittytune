package com.alananasss.kittytune.audio.usb

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import com.alananasss.kittytune.data.local.PlayerPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class UsbAudioStatus(
    val usbDacConnected: Boolean = false,
    val usbAttached: Boolean = usbDacConnected,
    val deviceName: String? = null,
    val bitPerfectActive: Boolean = false,
    val activeSampleRate: Int = 0,
    val sampleRateHz: Int = activeSampleRate,
    val activeEncoding: Int = 0,
    val encodingLabel: String? = null,
    val volumeForcedToMax: Boolean = false,
    val reason: String = "idle",
    val failureReason: String = reason,
    val trackVerified: Boolean = false
)

object UsbAudioManager {

    private const val TAG = "UsbAudioManager"

    @Volatile
    private var initialized: Boolean = false

    private var appContext: Context? = null
    private var audioManager: AudioManager? = null
    private var prefs: PlayerPreferences? = null

    private var lastSampleRate: Int = 0
    private var lastChannelCount: Int = 2
    @Volatile
    private var lastEncoding: Int = AudioFormat.ENCODING_PCM_16BIT

    @Volatile
    var containerUpgradeTarget: Int = 0
        private set

    @Volatile
    var channelUpgradeToStereo: Boolean = false
        private set

    private var reconfigureAttempts: Int = 0

    private var currentTrackKey: String? = null

    private var trackFormatAdopted: Boolean = false

    @Volatile
    private var mismatchLatched: Boolean = false

    @Volatile
    private var suppressAutoReconfigure: Boolean = false

    @Volatile
    private var lastRoutedBitPerfect: Boolean = false

    @Volatile
    private var lastRoutedFloatOutput: Boolean = false

    @Volatile
    private var lastRoutedContainerTarget: Int = 0

    @Volatile
    private var lastRoutedChannelUpgrade: Boolean = false

    @Volatile
    private var lastPreferredDeviceId: Int = -1

    var onReconfigureRequested: (() -> Unit)? = null
    var onPreferredDeviceChanged: ((AudioDeviceInfo?) -> Unit)? = null
    var onUsbDacDisconnectedWhileActive: (() -> Unit)? = null

    private var mixerController: UsbBitPerfectController? = null

    private var volumeForcedToMax: Boolean = false
    private var savedVolumeIndex: Int = -1

    val mediaAudioAttributes: AudioAttributes by lazy {
        try {
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        } catch (_: Throwable) {
            AudioAttributes.Builder().build()
        }
    }

    private val _status = MutableStateFlow(UsbAudioStatus())
    val status: StateFlow<UsbAudioStatus> = _status.asStateFlow()

    @Volatile
    private var bypassEffectsCache: Boolean = false

    fun preferredAudioDeviceForPlayback(): AudioDeviceInfo? =
        if (bypassEffectsCache) findUsbDac() else null

    private fun publishStatus(s: UsbAudioStatus) {
        val nowBitPerfect = s.bitPerfectActive && prefs?.getUsbBitPerfect() == true
        bypassEffectsCache = nowBitPerfect
        val floatOutput = wantsFloatOutput
        val curContainer = if (nowBitPerfect) containerUpgradeTarget else 0
        val curChannelUp = nowBitPerfect && channelUpgradeToStereo
        val modeChanged = nowBitPerfect != lastRoutedBitPerfect ||
            floatOutput != lastRoutedFloatOutput ||
            curContainer != lastRoutedContainerTarget ||
            curChannelUp != lastRoutedChannelUpgrade
        lastRoutedBitPerfect = nowBitPerfect
        lastRoutedFloatOutput = floatOutput
        lastRoutedContainerTarget = curContainer
        lastRoutedChannelUpgrade = curChannelUp
        _status.value = s

        val desiredPref = if (nowBitPerfect) findUsbDac() else null
        val desiredId = desiredPref?.id ?: -1
        if (desiredId != lastPreferredDeviceId) {
            lastPreferredDeviceId = desiredId
            onPreferredDeviceChanged?.invoke(desiredPref)
        }
        if (modeChanged && !suppressAutoReconfigure) {
            onReconfigureRequested?.invoke()
        }
    }

    private val derivedScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val isEffectsSuspendedByBitPerfect: StateFlow<Boolean> =
        status
            .map { it.bitPerfectActive && prefs?.getUsbBitPerfect() == true }
            .distinctUntilChanged()
            .stateIn(derivedScope, SharingStarted.Eagerly, false)

    val automixConflictsWithBitPerfect: StateFlow<Boolean> =
        status
            .map { s ->
                if (!s.bitPerfectActive) return@map false
                val ctx = appContext
                val navId = com.alananasss.kittytune.data.MusicManager.contextFlow.value?.navigationId
                val playlistMix = if (ctx != null && !navId.isNullOrBlank()) {
                    runCatching {
                        com.alananasss.kittytune.audio.automix.TransitionStore.isMixModeEnabledAny(ctx, navId)
                    }.getOrNull()
                } else null
                (playlistMix ?: (prefs?.getAutomixEnabled() == true))
            }
            .distinctUntilChanged()
            .stateIn(derivedScope, SharingStarted.Eagerly, false)

    fun badgeText(): String {
        val s = _status.value
        if (!s.bitPerfectActive) return ""
        val rate = if (s.activeSampleRate > 0) {
            val khz = s.activeSampleRate / 1000.0
            khz.toString().removeSuffix(".0") + " kHz"
        } else null
        return listOfNotNull("Bit-Perfect", rate, s.encodingLabel?.takeIf { it.isNotBlank() })
            .joinToString(" • ")
    }

    val shouldBypassPcmEffects: Boolean
        get() = bypassEffectsCache

    val wantsFloatOutput: Boolean
        get() = bypassEffectsCache && lastEncoding != AudioFormat.ENCODING_PCM_16BIT

    private val emergencyDisconnectReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    if (findUsbDac() == null) {
                        Log.w(TAG, "USB DAC detached: $action")
                        handleDeviceDetached()
                    } else {
                        Log.i(TAG, "Non-DAC USB device detached, USB DAC still present: ignored")
                    }
                }
                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                    if (findUsbDac() == null) {
                        Log.w(TAG, "Becoming noisy and no USB DAC left: $action")
                        handleDeviceDetached()
                    } else {
                        Log.i(TAG, "Becoming noisy, USB DAC still present: ignored")
                    }
                }
            }
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            val devices = addedDevices ?: return
            if (devices.any { isUsbAudioDevice(it) }) {
                resetMismatchState()
                refresh()
            } else if (devices.any { it.isSink } && findUsbDac() != null) {
                refresh()
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            val devices = removedDevices ?: return
            if (devices.any { isUsbAudioDevice(it) }) {
                if (findUsbDac() == null) {
                    handleDeviceDetached()
                } else {
                    refresh()
                }
            } else if (devices.any { it.isSink } && findUsbDac() != null) {
                refresh()
            }
        }
    }

    private fun resetMismatchState() {
        reconfigureAttempts = 0
        mismatchLatched = false
        trackFormatAdopted = false
    }

    private fun handleDeviceDetached() {
        val wasActive = _status.value.bitPerfectActive
        resetMismatchState()
        restoreMediaVolume()
        clearApplied()
        onPreferredDeviceChanged?.invoke(null)
        if (wasActive) {
            onUsbDacDisconnectedWhileActive?.invoke()
        }
        refresh()
    }

    fun init(context: Context, preferences: PlayerPreferences) {
        prefs = preferences
        if (initialized) {
            refresh()
            return
        }
        initialized = true
        val appCtx = context.applicationContext
        appContext = appCtx
        audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        mixerController = UsbBitPerfectController(appCtx)
        recoverVolumeAfterAbnormalExit()

        audioManager?.registerAudioDeviceCallback(deviceCallback, null)

        val filter = IntentFilter().apply {
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(
            appCtx,
            emergencyDisconnectReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Api31Impl.registerModeListener(appCtx, audioManager) {
                refresh()
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Api34Impl.registerMixerListener(appCtx, audioManager) {
                clearApplied()
                if (isCallActive()) {
                    restoreMediaVolume()
                    val dac = findUsbDac()
                    publishStatus(
                        UsbAudioStatus(
                            usbDacConnected = dac != null,
                            usbAttached = dac != null || hasUsbAudioInterface(),
                            deviceName = dac?.productName?.toString(),
                            bitPerfectActive = false,
                            reason = "call_active",
                            failureReason = "call_active",
                        )
                    )
                } else {
                    refresh()
                }
            }
        }
        refresh()
    }

    private fun recoverVolumeAfterAbnormalExit() {
        val saved = prefs?.getUsbSavedVolumeIndex() ?: return
        if (saved < 0) return
        val am = audioManager ?: return
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, saved.coerceIn(0, max), 0)
        } catch (_: Exception) {}
        prefs?.clearUsbSavedVolumeIndex()
    }

    fun onSettingsChanged() {
        resetMismatchState()
        refresh()
    }

    private fun isUsbAudioDevice(device: AudioDeviceInfo): Boolean {
        if (!device.isSink) return false
        return device.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            device.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            device.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
    }

    fun findUsbDac(): AudioDeviceInfo? {
        val am = audioManager ?: return null
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { isUsbAudioDevice(it) }
            .minByOrNull { it.id }
    }

    fun hasUsbAudioInterface(): Boolean {
        val ctx = appContext ?: return false
        return try {
            val usbMgr = ctx.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
            usbMgr.deviceList.values.any { device ->
                (0 until device.interfaceCount).any { idx ->
                    val intf = device.getInterface(idx)
                    intf.interfaceClass == UsbConstants.USB_CLASS_AUDIO && intf.interfaceSubclass == 2
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    fun isUsbAudioPresent(): Boolean = findUsbDac() != null || hasUsbAudioInterface()

    fun isCallActive(): Boolean = mixerController?.isCallActive() == true

    fun mapMedia3EncodingToAudioFormat(media3Encoding: Int): Int {
        return when (media3Encoding) {
            C.ENCODING_PCM_16BIT -> AudioFormat.ENCODING_PCM_16BIT
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_24BIT_BIG_ENDIAN -> AudioFormat.ENCODING_PCM_24BIT_PACKED
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_32BIT_BIG_ENDIAN -> AudioFormat.ENCODING_PCM_32BIT
            C.ENCODING_PCM_FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
            else -> AudioFormat.ENCODING_PCM_16BIT
        }
    }

    fun mapAudioFormatToMedia3(audioFormatEncoding: Int): Int {
        return when (audioFormatEncoding) {
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> C.ENCODING_PCM_24BIT
            AudioFormat.ENCODING_PCM_32BIT -> C.ENCODING_PCM_32BIT
            AudioFormat.ENCODING_PCM_FLOAT -> C.ENCODING_PCM_FLOAT
            else -> C.ENCODING_PCM_16BIT
        }
    }

    fun onPlaybackFormatChanged(sampleRate: Int, channelCount: Int) {
        onPlaybackFormatChanged(sampleRate, channelCount, C.ENCODING_PCM_16BIT)
    }

    fun onPlaybackFormatChanged(
        sampleRate: Int,
        channelCount: Int,
        media3Encoding: Int,
        trackKey: String? = null,
    ) {
        val sameTrack = trackKey != null && trackKey == currentTrackKey
        if (sameTrack && trackFormatAdopted) return

        if (!sameTrack) {
            currentTrackKey = trackKey
            trackFormatAdopted = false
            reconfigureAttempts = 0
            mismatchLatched = false
        }
        lastSampleRate = sampleRate
        lastChannelCount = channelCount
        lastEncoding = mapMedia3EncodingToAudioFormat(media3Encoding)
        refresh()
    }

    fun onAudioTrackInitialized(sampleRate: Int, channelMask: Int, media3Encoding: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val mixerFmt = Api34Impl.getAppliedFormat() ?: return

        val trackAudioFormatEncoding = mapMedia3EncodingToAudioFormat(media3Encoding)

        val matches = mixerFmt.sampleRate == sampleRate &&
            mixerFmt.channelMask == channelMask &&
            mixerFmt.encoding == trackAudioFormatEncoding

        Log.i(
            TAG,
            "AudioTrack ${sampleRate}Hz/ch=$channelMask/enc=$trackAudioFormatEncoding vs mixer " +
                "${mixerFmt.sampleRate}Hz/ch=${mixerFmt.channelMask}/enc=${mixerFmt.encoding} -> match=$matches"
        )

        if (matches) {
            mismatchLatched = false
            val s = _status.value
            if (s.bitPerfectActive && !s.trackVerified) publishStatus(s.copy(trackVerified = true))
            return
        }

        if (mismatchLatched) return

        val realChannels = Integer.bitCount(channelMask).coerceAtLeast(1)
        if (reconfigureAttempts < 1) {
            reconfigureAttempts++
            lastSampleRate = sampleRate
            if (!(channelUpgradeToStereo && lastChannelCount == 1 && realChannels == 2)) {
                lastChannelCount = realChannels
            }
            val narrower = PcmContainerConverter.bitDepth(trackAudioFormatEncoding) <
                PcmContainerConverter.bitDepth(lastEncoding)
            if (!narrower &&
                (containerUpgradeTarget == 0 || trackAudioFormatEncoding != containerUpgradeTarget)
            ) {
                lastEncoding = trackAudioFormatEncoding
            }
            trackFormatAdopted = true
            suppressAutoReconfigure = true
            try {
                refresh()
            } finally {
                suppressAutoReconfigure = false
            }
            onReconfigureRequested?.invoke()
            return
        }

        latchMismatch()
    }

    private fun latchMismatch() {
        mismatchLatched = true
        trackFormatAdopted = true
        clearApplied()
        restoreMediaVolume()
        val s = _status.value
        publishStatus(
            s.copy(
                bitPerfectActive = false,
                trackVerified = false,
                reason = "track_format_mismatch",
                failureReason = "track_format_mismatch"
            )
        )
    }

    fun refresh() {
        val dac = findUsbDac()
        val enabledInPrefs = prefs?.getUsbBitPerfect() == true

        if (dac == null) {
            val usbPresentOnBus = hasUsbAudioInterface()
            resetMismatchState()
            clearApplied()
            restoreMediaVolume()
            val reason = if (usbPresentOnBus) "usb_enumerating" else "no_usb_dac"
            publishStatus(UsbAudioStatus(
                usbDacConnected = false,
                usbAttached = usbPresentOnBus,
                deviceName = null,
                bitPerfectActive = false,
                reason = reason,
                failureReason = reason
            ))
            return
        }

        if (!enabledInPrefs) {
            resetMismatchState()
            clearApplied()
            restoreMediaVolume()
            publishStatus(UsbAudioStatus(
                usbDacConnected = true,
                usbAttached = true,
                deviceName = dac.productName?.toString(),
                bitPerfectActive = false,
                reason = "disabled_by_user",
                failureReason = "disabled_by_user"
            ))
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            containerUpgradeTarget = 0
            publishStatus(UsbAudioStatus(
                usbDacConnected = true,
                usbAttached = true,
                deviceName = dac.productName?.toString(),
                bitPerfectActive = false,
                reason = "android_version",
                failureReason = "android_version"
            ))
            return
        }

        if (isCallActive()) {
            clearApplied()
            restoreMediaVolume()
            publishStatus(UsbAudioStatus(
                usbDacConnected = true,
                usbAttached = true,
                deviceName = dac.productName?.toString(),
                bitPerfectActive = false,
                reason = "call_active",
                failureReason = "call_active"
            ))
            return
        }

        if (mixerController?.isMediaRoutedTo(dac) == false) {
            clearApplied()
            restoreMediaVolume()
            publishStatus(UsbAudioStatus(
                usbDacConnected = true,
                usbAttached = true,
                deviceName = dac.productName?.toString(),
                bitPerfectActive = false,
                reason = "routed_elsewhere",
                failureReason = "routed_elsewhere"
            ))
            return
        }

        if (lastSampleRate <= 0) {
            containerUpgradeTarget = 0
            channelUpgradeToStereo = false
            publishStatus(UsbAudioStatus(
                usbDacConnected = true,
                usbAttached = true,
                deviceName = dac.productName?.toString(),
                bitPerfectActive = false,
                reason = "waiting_for_track",
                failureReason = "waiting_for_track"
            ))
            return
        }

        tryApplyBitPerfect(dac, lastSampleRate, lastChannelCount, lastEncoding)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun tryApplyBitPerfect(
        dac: AudioDeviceInfo,
        wantedRate: Int,
        wantedChannels: Int,
        wantedEncoding: Int
    ) {
        val wantedChannelMask = if (wantedChannels == 1) {
            AudioFormat.CHANNEL_OUT_MONO
        } else {
            AudioFormat.CHANNEL_OUT_STEREO
        }

        if (mismatchLatched) {
            publishStatus(UsbAudioStatus(
                usbDacConnected = true,
                usbAttached = true,
                deviceName = dac.productName?.toString(),
                bitPerfectActive = false,
                reason = "track_format_mismatch",
                failureReason = "track_format_mismatch"
            ))
            return
        }

        val controller = mixerController ?: return
        val selection = controller.selectBitPerfectMixer(
            dac, wantedRate, wantedChannelMask, wantedEncoding
        )

        if (selection == null) {
            clearApplied()
            restoreMediaVolume()
            publishStatus(UsbAudioStatus(
                usbDacConnected = true,
                usbAttached = true,
                deviceName = dac.productName?.toString(),
                bitPerfectActive = false,
                reason = "format_unsupported_${wantedRate}Hz",
                failureReason = "format_unsupported_${wantedRate}Hz"
            ))
            return
        }

        val applied = controller.applyMixer(dac, selection.mixer)
        if (applied) {
            val mixerFmt = Api34Impl.getAppliedFormat()
            if (mixerFmt == null) {
                clearApplied()
                restoreMediaVolume()
                publishStatus(UsbAudioStatus(
                    usbDacConnected = true,
                    usbAttached = true,
                    deviceName = dac.productName?.toString(),
                    bitPerfectActive = false,
                    reason = "set_mixer_failed",
                    failureReason = "set_mixer_failed"
                ))
                return
            }
            containerUpgradeTarget = if (selection.containerUpgrade) {
                mixerFmt.encoding
            } else {
                0
            }
            channelUpgradeToStereo = selection.monoToStereo
            val atMaxVolume = forceMediaVolumeToMax()
            val depthPart = if (selection.containerUpgrade) {
                "${encodingLabel(lastEncoding)} → ${encodingLabel(mixerFmt.encoding)}"
            } else {
                encodingLabel(mixerFmt.encoding)
            }
            val fullEncodingLabel = if (selection.monoToStereo) {
                "$depthPart (Mono → Stereo)"
            } else {
                depthPart
            }
            publishStatus(UsbAudioStatus(
                usbDacConnected = true,
                usbAttached = true,
                deviceName = dac.productName?.toString(),
                bitPerfectActive = true,
                activeSampleRate = mixerFmt.sampleRate,
                sampleRateHz = mixerFmt.sampleRate,
                activeEncoding = mixerFmt.encoding,
                encodingLabel = fullEncodingLabel,
                volumeForcedToMax = atMaxVolume,
                reason = when {
                    !atMaxVolume -> "volume_not_max"
                    selection.lossy -> "active_float_quantized"
                    selection.containerUpgrade || selection.monoToStereo -> "active_container_upgrade"
                    else -> "active"
                },
                failureReason = if (atMaxVolume) "active" else "volume_not_max"
            ))
        } else {
            clearApplied()
            restoreMediaVolume()
            publishStatus(UsbAudioStatus(
                usbDacConnected = true,
                usbAttached = true,
                deviceName = dac.productName?.toString(),
                bitPerfectActive = false,
                reason = "set_mixer_failed",
                failureReason = "set_mixer_failed"
            ))
        }
    }

    private fun encodingLabel(encoding: Int): String = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> "16-bit"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24-bit"
        AudioFormat.ENCODING_PCM_32BIT -> "32-bit"
        AudioFormat.ENCODING_PCM_FLOAT -> "Float"
        else -> ""
    }

    private fun forceMediaVolumeToMax(): Boolean {
        val am = audioManager ?: return false
        if (mixerController?.isVolumeFixed() == true) {
            return true
        }
        return try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (prefs?.getUsbForceMaxVolume() != true) {
                restoreMediaVolume()
                return am.getStreamVolume(AudioManager.STREAM_MUSIC) >= max
            }
            if (!volumeForcedToMax) {
                savedVolumeIndex = current
                prefs?.setUsbSavedVolumeIndex(current)
                volumeForcedToMax = true
            }
            if (current != max) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
            }
            am.getStreamVolume(AudioManager.STREAM_MUSIC) >= max
        } catch (_: Exception) {
            false
        }
    }

    private fun restoreMediaVolume() {
        if (!volumeForcedToMax) return
        val am = audioManager ?: return
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = savedVolumeIndex.coerceIn(0, max)
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) != target) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            }
        } catch (_: Exception) {}
        volumeForcedToMax = false
        savedVolumeIndex = -1
        prefs?.clearUsbSavedVolumeIndex()
    }

    fun clearApplied() {
        containerUpgradeTarget = 0
        channelUpgradeToStereo = false
        mixerController?.resetMixer()
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private object Api31Impl {
        private var modeListener: AudioManager.OnModeChangedListener? = null

        fun registerModeListener(context: Context, am: AudioManager?, onModeChanged: () -> Unit) {
            if (am == null) return
            try {
                val listener = AudioManager.OnModeChangedListener { _ ->
                    try {
                        onModeChanged()
                    } catch (e: Exception) {
                        Log.w(TAG, "Audio mode listener failed", e)
                    }
                }
                modeListener = listener
                am.addOnModeChangedListener(
                    androidx.core.content.ContextCompat.getMainExecutor(context),
                    listener,
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed registering audio mode listener", e)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private object Api34Impl {
        private var listener: AudioManager.OnPreferredMixerAttributesChangedListener? = null

        fun getAppliedFormat(): AudioFormat? {
            val controller = mixerController ?: return null
            return controller.appliedMixerFormat()
        }

        fun registerMixerListener(context: Context, am: AudioManager?, onRevoked: () -> Unit) {
            if (am == null) return
            try {
                listener = AudioManager.OnPreferredMixerAttributesChangedListener { _, _, _ ->
                    try {
                        val controller = mixerController
                        val currentFmt = controller?.appliedMixerFormat()
                        val dac = findUsbDac()
                        if (currentFmt != null && dac != null) {
                            val currentPref = am.getPreferredMixerAttributes(mediaAudioAttributes, dac)
                            if (currentPref == null || currentPref.format != currentFmt) {
                                Log.w(TAG, "Bit-perfect mixer revoked by Android Audio HAL")
                                onRevoked()
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Mixer listener failed", e)
                    }
                }
                am.addOnPreferredMixerAttributesChangedListener(
                    androidx.core.content.ContextCompat.getMainExecutor(context),
                    listener!!
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed registering mixer listener", e)
            }
        }
    }
}
