package android

import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

object Manifest {
    object permission {
        const val CAMERA = "android.permission.CAMERA"
        const val RECORD_AUDIO = "android.permission.RECORD_AUDIO"
        const val POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
        const val READ_MEDIA_AUDIO = "android.permission.READ_MEDIA_AUDIO"
        const val READ_EXTERNAL_STORAGE = "android.permission.READ_EXTERNAL_STORAGE"
        const val WRITE_EXTERNAL_STORAGE = "android.permission.WRITE_EXTERNAL_STORAGE"
    }

    /** iOS only tells this later, and the callers ask at once: read at the start, then after each request. */
    private var notifications = false
    fun refresh() = UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { notifications = it?.authorizationStatus == UNAuthorizationStatusAuthorized }

    /** Files and the local network have no permission to ask for beforehand here. */
    internal fun has(name: String): Boolean = when (name) {
        permission.CAMERA -> AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) == AVAuthorizationStatusAuthorized
        permission.RECORD_AUDIO -> AVAudioSession.sharedInstance().recordPermission == AVAudioSessionRecordPermissionGranted
        permission.POST_NOTIFICATIONS -> notifications
        else -> true
    }

    internal fun request(name: String, done: (Boolean) -> Unit) {
        val answer = { granted: Boolean -> dispatch_async(dispatch_get_main_queue()) { done(granted) } }
        when (name) {
            permission.CAMERA -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { answer(it) }
            permission.RECORD_AUDIO -> AVAudioSession.sharedInstance().requestRecordPermission { answer(it) }
            permission.POST_NOTIFICATIONS -> UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge) { granted, _ -> notifications = granted; answer(granted) }
            else -> answer(true)
        }
    }
}
