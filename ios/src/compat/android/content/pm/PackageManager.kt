package android.content.pm

import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSFileCreationDate
import platform.Foundation.NSFileManager
import platform.Foundation.timeIntervalSince1970

class PackageInfo internal constructor(val versionName: String?, val longVersionCode: Long, val firstInstallTime: Long)

object PackageManager {
    const val PERMISSION_GRANTED = 0
    const val PERMISSION_DENIED = -1
    class NameNotFoundException(name: String? = null) : Exception(name)
    fun getPackageInfo(name: String, flags: Int): PackageInfo {
        val info = NSBundle.mainBundle.infoDictionary
        // The data folder is made at the first install and kept by every update.
        val made = NSFileManager.defaultManager.attributesOfItemAtPath(platform.Foundation.NSHomeDirectory() + "/Documents", null)?.get(NSFileCreationDate) as? NSDate
        return PackageInfo(info?.get("CFBundleShortVersionString") as? String, (info?.get("CFBundleVersion") as? String)?.toLongOrNull() ?: 0, ((made?.timeIntervalSince1970 ?: 0.0) * 1000).toLong())
    }
}
