package android.media

import platform.AVFAudio.*
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue

class AudioDeviceInfo internal constructor(val type: Int, val productName: CharSequence, val id: Int) {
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

/** The audio session's current route, as Android lists its outputs. */
class AudioManager internal constructor() {
    private val session get() = AVAudioSession.sharedInstance()

    /** Another app talking (a call, a voice message) is all the callers want to know. */
    val mode: Int get() = if (session.secondaryAudioShouldBeSilencedHint) MODE_IN_COMMUNICATION else MODE_NORMAL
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

    companion object {
        const val GET_DEVICES_INPUTS = 1; const val GET_DEVICES_OUTPUTS = 2
        const val MODE_NORMAL = 0; const val MODE_RINGTONE = 1; const val MODE_IN_CALL = 2; const val MODE_IN_COMMUNICATION = 3
        const val STREAM_MUSIC = 3
    }
}
