@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package android.media

import platform.AVFAudio.*
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue

class AudioDeviceInfo internal constructor(val type: Int, val productName: CharSequence, val id: Int) {
    val isSink get() = true
    override fun equals(other: Any?) = other is AudioDeviceInfo && other.type == type && other.productName == productName
    override fun hashCode() = type * 31 + productName.hashCode()
    companion object {
        const val TYPE_UNKNOWN = 0; const val TYPE_BUILTIN_EARPIECE = 1; const val TYPE_BUILTIN_SPEAKER = 2; const val TYPE_WIRED_HEADSET = 3; const val TYPE_WIRED_HEADPHONES = 4
        const val TYPE_LINE_ANALOG = 5; const val TYPE_LINE_DIGITAL = 6; const val TYPE_BLUETOOTH_SCO = 7; const val TYPE_BLUETOOTH_A2DP = 8; const val TYPE_HDMI = 9; const val TYPE_HDMI_ARC = 10
        const val TYPE_USB_DEVICE = 11; const val TYPE_USB_ACCESSORY = 12; const val TYPE_DOCK = 13; const val TYPE_TELEPHONY = 18; const val TYPE_AUX_LINE = 19; const val TYPE_REMOTE_SUBMIX = 25
        const val TYPE_USB_HEADSET = 22; const val TYPE_HEARING_AID = 23; const val TYPE_BLE_HEADSET = 26; const val TYPE_BLE_SPEAKER = 27
    }
}

abstract class AudioDeviceCallback {
    internal var token: Any? = null
    open fun onAudioDevicesAdded(devices: Array<out AudioDeviceInfo>) = Unit
    open fun onAudioDevicesRemoved(devices: Array<out AudioDeviceInfo>) = Unit
}

class AudioMixerAttributes internal constructor(val format: AudioFormat)

/** The audio session's current route, as Android lists its outputs. */
class AudioManager internal constructor() {
    private val session get() = AVAudioSession.sharedInstance()

    /** Another app talking (a call, a voice message) is all the callers want to know. */
    val mode: Int get() = if (session.secondaryAudioShouldBeSilencedHint) MODE_IN_COMMUNICATION else MODE_NORMAL
    /** Only the system's own slider may move the volume. */
    fun setStreamVolume(stream: Int, volume: Int, flags: Int) = platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) {
        val slider = volumeView.subviews.firstOrNull { it is platform.UIKit.UISlider } as? platform.UIKit.UISlider
        slider?.setValue((volume / 100f).coerceIn(0f, 1f), false); slider?.sendActionsForControlEvents(platform.UIKit.UIControlEventValueChanged)
    }
    private val volumeView by lazy { platform.MediaPlayer.MPVolumeView(platform.CoreGraphics.CGRectMake(-2000.0, -2000.0, 1.0, 1.0)).also { platform.UIKit.UIApplication.sharedApplication.keyWindow?.addSubview(it) } }
    fun getProperty(name: String): String? = if (name == PROPERTY_OUTPUT_SAMPLE_RATE) session.sampleRate.toInt().toString() else null
    /** iOS mixes at the rate of the session and offers no other. */
    fun getSupportedMixerAttributes(device: AudioDeviceInfo): List<AudioMixerAttributes> = emptyList()
    fun getStreamMaxVolume(stream: Int) = 100
    fun getStreamVolume(stream: Int) = (session.outputVolume * 100).toInt()
    val isMusicActive: Boolean get() = session.otherAudioPlaying

    fun getDevices(flags: Int): Array<AudioDeviceInfo> = (session.currentRoute.outputs as List<*>).filterIsInstance<AVAudioSessionPortDescription>().map { port ->
        AudioDeviceInfo(when (port.portType) {
            AVAudioSessionPortHeadphones -> AudioDeviceInfo.TYPE_WIRED_HEADPHONES
            AVAudioSessionPortBluetoothA2DP -> AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            AVAudioSessionPortBluetoothLE -> AudioDeviceInfo.TYPE_BLE_HEADSET
            AVAudioSessionPortBluetoothHFP -> AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            AVAudioSessionPortUSBAudio -> AudioDeviceInfo.TYPE_USB_DEVICE
            AVAudioSessionPortHDMI -> AudioDeviceInfo.TYPE_HDMI
            AVAudioSessionPortLineOut -> AudioDeviceInfo.TYPE_LINE_ANALOG
            AVAudioSessionPortCarAudio -> AudioDeviceInfo.TYPE_AUX_LINE
            AVAudioSessionPortAirPlay -> AudioDeviceInfo.TYPE_REMOTE_SUBMIX
            AVAudioSessionPortBuiltInReceiver -> AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            AVAudioSessionPortBuiltInSpeaker -> AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            else -> AudioDeviceInfo.TYPE_UNKNOWN
        }, port.portName, port.UID.hashCode())
    }.toTypedArray()

    /** Android calls back at once with what is there, then at each change. */
    fun registerAudioDeviceCallback(callback: AudioDeviceCallback, handler: Any?) {
        var known = getDevices(GET_DEVICES_OUTPUTS)
        callback.onAudioDevicesAdded(known)
        callback.token = NSNotificationCenter.defaultCenter.addObserverForName(AVAudioSessionRouteChangeNotification, null, NSOperationQueue.mainQueue) {
            val now = getDevices(GET_DEVICES_OUTPUTS)
            val added = now.filter { it !in known }; val removed = known.filter { it !in now }
            known = now
            if (added.isNotEmpty()) callback.onAudioDevicesAdded(added.toTypedArray())
            if (removed.isNotEmpty()) callback.onAudioDevicesRemoved(removed.toTypedArray())
        }
    }
    fun unregisterAudioDeviceCallback(callback: AudioDeviceCallback) { callback.token?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }; callback.token = null }

    fun interface OnAudioFocusChangeListener { fun onAudioFocusChange(focusChange: Int) }
    /** iOS gives the focus to whoever plays; what matters here is hearing about calls and other interruptions. */
    fun requestAudioFocus(request: AudioFocusRequest): Int { abandonAudioFocusRequest(request)
        request.token = NSNotificationCenter.defaultCenter.addObserverForName(AVAudioSessionInterruptionNotification, null, NSOperationQueue.mainQueue) { note ->
            val began = (note?.userInfo?.get(AVAudioSessionInterruptionTypeKey) as? Number)?.toLong() == 1L
            val resume = ((note?.userInfo?.get(AVAudioSessionInterruptionOptionKey) as? Number)?.toLong() ?: 0) and 1L != 0L
            request.listener?.onAudioFocusChange(if (began) AUDIOFOCUS_LOSS_TRANSIENT else if (resume) AUDIOFOCUS_GAIN else AUDIOFOCUS_LOSS)
        }
        return AUDIOFOCUS_REQUEST_GRANTED }
    fun abandonAudioFocusRequest(request: AudioFocusRequest): Int { request.token?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }; request.token = null; return AUDIOFOCUS_REQUEST_GRANTED }

    companion object {
        const val PROPERTY_OUTPUT_SAMPLE_RATE = "android.media.property.OUTPUT_SAMPLE_RATE"
        const val AUDIOFOCUS_GAIN = 1; const val AUDIOFOCUS_LOSS = -1; const val AUDIOFOCUS_LOSS_TRANSIENT = -2; const val AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK = -3; const val AUDIOFOCUS_REQUEST_FAILED = 0; const val AUDIOFOCUS_REQUEST_GRANTED = 1
        const val GET_DEVICES_INPUTS = 1; const val GET_DEVICES_OUTPUTS = 2
        const val MODE_NORMAL = 0; const val MODE_RINGTONE = 1; const val MODE_IN_CALL = 2; const val MODE_IN_COMMUNICATION = 3
        const val STREAM_MUSIC = 3
    }
}

class AudioAttributes private constructor() {
    class Builder { fun setUsage(v: Int) = this
        fun setContentType(v: Int) = this
        fun setFlags(v: Int) = this
        fun build() = AudioAttributes() }
    companion object { const val USAGE_MEDIA = 1; const val USAGE_ASSISTANCE_SONIFICATION = 13; const val CONTENT_TYPE_MUSIC = 2; const val CONTENT_TYPE_SONIFICATION = 4 }
}
class AudioFocusRequest private constructor(internal val listener: AudioManager.OnAudioFocusChangeListener?) {
    internal var token: Any? = null
    class Builder(gain: Int) { private var listener: AudioManager.OnAudioFocusChangeListener? = null
        fun setAudioAttributes(v: AudioAttributes) = this
        fun setAcceptsDelayedFocusGain(v: Boolean) = this
        fun setWillPauseWhenDucked(v: Boolean) = this
        fun setOnAudioFocusChangeListener(v: AudioManager.OnAudioFocusChangeListener) = apply { listener = v }
        fun build() = AudioFocusRequest(listener) }
}
