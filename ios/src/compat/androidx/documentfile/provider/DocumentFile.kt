package androidx.documentfile.provider

import android.content.Context
import android.net.Uri
import java.io.File

/** Folders picked by the user are plain file addresses here. */
class DocumentFile private constructor(private val file: File) {
    val name: String? get() = file.name
    val uri: Uri get() = Uri.fromFile(file)
    val isDirectory get() = file.isDirectory
    val isFile get() = file.isFile
    val type: String? get() = if (isDirectory) null else android.content.ContentResolver.getType(uri)
    fun exists() = file.exists()
    fun length() = file.length()
    fun lastModified() = file.lastModified()
    fun delete() = file.deleteRecursively()
    fun listFiles(): Array<DocumentFile> = file.listFiles().orEmpty().map { DocumentFile(it) }.toTypedArray()
    fun findFile(name: String): DocumentFile? = File(file, name).takeIf { it.exists() }?.let { DocumentFile(it) }
    fun createDirectory(name: String): DocumentFile? = File(file, name).takeIf { it.isDirectory || it.mkdirs() }?.let { DocumentFile(it) }
    fun createFile(type: String, name: String): DocumentFile? {
        val extension = when (type) { "audio/mpeg" -> ".mp3"; "audio/mp4" -> ".m4a"; "image/jpeg" -> ".jpg"; else -> "" }
        val full = if ('.' in name) name else name + extension
        return File(file, full).takeIf { it.exists() || it.createNewFile() }?.let { DocumentFile(it) }
    }
    companion object {
        fun fromTreeUri(context: Context, uri: Uri): DocumentFile? = uri.path?.let { DocumentFile(File(it)) }
        fun fromSingleUri(context: Context, uri: Uri): DocumentFile? = uri.path?.let { DocumentFile(File(it)) }
    }
}
