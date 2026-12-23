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
    fun delete(uri: Uri, where: String?, args: Array<String>?): Int = if (file(uri)?.delete() == true) 1 else 0
    fun query(uri: Uri, projection: Array<String>?, where: String?, args: Array<String>?, order: String?): android.database.Cursor? =
        // The one thing asked of a picked file: its name.
        if (projection?.contains(android.provider.OpenableColumns.DISPLAY_NAME) == true) file(uri)?.let { android.database.OneRow(mapOf(android.provider.OpenableColumns.DISPLAY_NAME to it.name, android.provider.OpenableColumns.SIZE to it.length())) } else null

    /** A picture for the gallery is first written to a file; saying it is no longer pending hands it to Photos. */
    fun insert(uri: Uri, values: ContentValues): Uri? = if (uri == android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI) {
        // Songs go to the app's folder in Files, which is where a person finds them on iOS.
        val folder = File(platform.Foundation.NSHomeDirectory() + "/Documents/" + values.map["relative_path"]).apply { mkdirs() }
        val name = values.map["_display_name"].toString(); var file = File(folder, name); var n = 2
        while (file.exists()) file = File(folder, "${name.substringBeforeLast('.')} (${n++}).${name.substringAfterLast('.')}")
        Uri.fromFile(file)
    } else Uri.fromFile(File(Context.app.cacheDir, "gallery-${values.map[android.provider.MediaStore.MediaColumns.DISPLAY_NAME] ?: "picture.png"}"))
    fun update(uri: Uri, values: ContentValues, where: String?, args: Array<String>?): Int {
        if (values.map[android.provider.MediaStore.MediaColumns.IS_PENDING] == 0) file(uri)?.takeIf { it.name.startsWith("gallery-") }?.let { f -> android.provider.toPhotos(f) }
        return 1
    }
    fun getType(uri: Uri): String? = when (uri.toString().substringAfterLast('.').lowercase()) {
        "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "webp" -> "image/webp"; "gif" -> "image/gif"; "heic" -> "image/heic"
        "mp3" -> "audio/mpeg"; "m4a" -> "audio/mp4"; "flac" -> "audio/flac"; "wav" -> "audio/wav"; "ogg" -> "audio/ogg"; "json" -> "application/json"
        else -> null
    }
    private fun file(uri: Uri): File? = uri.path?.takeIf { uri.scheme == null || uri.scheme == "file" }?.let { File(it) }
}

class AssetFileDescriptor internal constructor(val length: Long) : java.io.Closeable { override fun close() = Unit }
