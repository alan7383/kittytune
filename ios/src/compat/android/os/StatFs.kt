package android.os

import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSFileSystemSize

class StatFs(path: String) {
    private val all = NSFileManager.defaultManager.attributesOfFileSystemForPath(path, null).orEmpty()
    private fun blocks(key: String?) = ((all[key] as? Number)?.toLong() ?: 0L) / blockSizeLong
    val blockSizeLong get() = 4096L
    val blockCountLong get() = blocks(NSFileSystemSize)
    val availableBlocksLong get() = blocks(NSFileSystemFreeSize)
}
