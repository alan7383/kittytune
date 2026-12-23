package android.content

import android.net.Uri
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Content addresses are file addresses on iOS: pickers hand over copies inside the app's own folder. */
object ContentResolver {
    fun openInputStream(uri: Uri): InputStream? = file(uri)?.takeIf { it.exists() }?.inputStream()
    fun openOutputStream(uri: Uri, mode: String = "w"): OutputStream? = file(uri)?.outputStream()
    fun openAssetFileDescriptor(uri: Uri, mode: String): AssetFileDescriptor? = file(uri)?.takeIf { it.exists() }?.let { AssetFileDescriptor(it.length()) }
    fun takePersistableUriPermission(uri: Uri, flags: Int) = Unit
    fun getType(uri: Uri): String? = when (uri.toString().substringAfterLast('.').lowercase()) {
        "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "webp" -> "image/webp"; "gif" -> "image/gif"; "heic" -> "image/heic"
        "mp3" -> "audio/mpeg"; "m4a" -> "audio/mp4"; "flac" -> "audio/flac"; "wav" -> "audio/wav"; "ogg" -> "audio/ogg"; "json" -> "application/json"
        else -> null
    }
    private fun file(uri: Uri): File? = uri.path?.takeIf { uri.scheme == null || uri.scheme == "file" }?.let { File(it) }
}

class AssetFileDescriptor internal constructor(val length: Long) : java.io.Closeable { override fun close() = Unit }
