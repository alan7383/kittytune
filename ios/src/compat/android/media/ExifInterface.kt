package android.media

import okhttp3.toNSData
import platform.CoreFoundation.CFRelease
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateWithData

class ExifInterface(input: java.io.InputStream) {
    private val orientation: Int?
    init {
        @Suppress("UNCHECKED_CAST")
        val data = CFBridgingRetain(input.readBytes().toNSData()) as platform.CoreFoundation.CFDataRef?
        val source = CGImageSourceCreateWithData(data, null)
        val found = source?.let { CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(it, 0u, null)) } as? Map<Any?, *>
        orientation = (found?.get("Orientation") as? Number)?.toInt()
        source?.let { CFRelease(it) }; data?.let { CFRelease(it) }
    }
    fun getAttributeInt(tag: String, otherwise: Int) = if (tag == TAG_ORIENTATION) orientation ?: otherwise else otherwise
    companion object { const val TAG_ORIENTATION = "Orientation"; const val ORIENTATION_NORMAL = 1; const val ORIENTATION_ROTATE_180 = 3; const val ORIENTATION_ROTATE_90 = 6; const val ORIENTATION_ROTATE_270 = 8 }
}
