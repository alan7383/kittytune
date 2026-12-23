package android.os

object Environment { fun getDataDirectory() = java.io.File(platform.Foundation.NSHomeDirectory()); const val DIRECTORY_PICTURES = "Pictures"; const val DIRECTORY_MUSIC = "Music"; const val DIRECTORY_DOWNLOADS = "Download"
    fun getExternalStoragePublicDirectory(type: String) = java.io.File(java.io.File(platform.Foundation.NSHomeDirectory(), "Documents"), type) }
