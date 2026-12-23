package android.content.pm

import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSFileCreationDate
import platform.Foundation.NSFileManager
import platform.Foundation.timeIntervalSince1970

class PackageInfo internal constructor(val versionName: String?, val longVersionCode: Long, val firstInstallTime: Long) { val versionCode get() = longVersionCode.toInt() }

object PackageManager {
    const val PERMISSION_GRANTED = 0
    const val PERMISSION_DENIED = -1
    const val FEATURE_CAMERA_ANY = "android.hardware.camera.any"
    fun hasSystemFeature(name: String) = name == FEATURE_CAMERA_ANY && platform.UIKit.UIImagePickerController.isSourceTypeAvailable(platform.UIKit.UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera)
    fun getLaunchIntentForPackage(name: String): android.content.Intent? = null
    class NameNotFoundException(name: String? = null) : Exception(name)
    class PackageInfoFlags private constructor() { companion object { fun of(value: Long) = PackageInfoFlags() } }
    /** Other apps are known by the address they open, from the list in project.yml. */
    private val addresses = mapOf("com.instagram.android" to "instagram-stories://", "com.facebook.katana" to "facebook-stories://", "com.whatsapp" to "whatsapp://", "com.snapchat.android" to "snapchat://", "com.twitter.android" to "twitter://", "org.telegram.messenger" to "tg://", "com.discord" to "discord://", "com.apple.MobileSMS" to "sms://")
    fun getPackageInfo(name: String, flags: PackageInfoFlags) = getPackageInfo(name, 0)
    fun getPackageInfo(name: String, flags: Int): PackageInfo {
        if (name != android.content.Context.app.packageName && addresses[name]?.let { platform.UIKit.UIApplication.sharedApplication.canOpenURL(platform.Foundation.NSURL.URLWithString(it)!!) } != true) throw NameNotFoundException(name)
        val info = NSBundle.mainBundle.infoDictionary
        // The data folder is made at the first install and kept by every update.
        val made = NSFileManager.defaultManager.attributesOfItemAtPath(platform.Foundation.NSHomeDirectory() + "/Documents", null)?.get(NSFileCreationDate) as? NSDate
        return PackageInfo(info?.get("CFBundleShortVersionString") as? String, (info?.get("CFBundleVersion") as? String)?.toLongOrNull() ?: 0, ((made?.timeIntervalSince1970 ?: 0.0) * 1000).toLong())
    }
}
