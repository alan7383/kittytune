package com.alananasss.kittytune.data.local

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.alananasss.kittytune.utils.GifUtils
import java.io.File
import java.io.FileOutputStream

/**
 * Custom cover images for library folders, stored under app-private storage (`filesDir/folder_covers`)
 * with timestamped filenames so Coil reloads updated images immediately without cache-key plumbing.
 */
object FolderCovers {

    private fun coversDir(context: Context): File = File(context.filesDir, "folder_covers")

    /** Compresses and saves a cropped [bitmap] as folder [folderId]'s custom cover. */
    fun saveBitmap(context: Context, folderId: Long, bitmap: Bitmap): String? =
        saveBitmap(coversDir(context), folderId, bitmap)

    internal fun saveBitmap(baseDir: File, folderId: Long, bitmap: Bitmap): String? {
        val target = File(baseDir, "folder_${folderId}_${System.currentTimeMillis()}.jpg")
        val staged = File(baseDir, ".staging_${target.name}")
        return runCatching {
            baseDir.mkdirs()
            FileOutputStream(staged).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out))
            }
            if (!staged.renameTo(target)) {
                staged.copyTo(target, overwrite = true)
                staged.delete()
            }
            clear(baseDir, folderId, keep = target)
            target.absolutePath
        }.onFailure {
            runCatching { staged.delete() }
        }.getOrNull()
    }

    /** Copies an animated GIF from [uri] as folder [folderId]'s custom cover if within size limits. */
    fun saveGif(context: Context, folderId: Long, uri: Uri): String? {
        val size = GifUtils.contentSize(context.contentResolver, uri)
        if (size >= 0 && !GifUtils.isAcceptableGifCoverSize(size)) return null
        val baseDir = coversDir(context)
        val target = File(baseDir, "folder_${folderId}_${System.currentTimeMillis()}.gif")
        val staged = File(baseDir, ".staging_${target.name}")
        return runCatching {
            baseDir.mkdirs()
            val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(staged).use { output ->
                    val buffer = ByteArray(8 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (!GifUtils.isAcceptableGifCoverSize(total)) {
                            throw IllegalArgumentException("GIF cover exceeds max size")
                        }
                        output.write(buffer, 0, read)
                    }
                    total
                }
            } ?: return null
            if (copied <= 0L) {
                staged.delete()
                return null
            }
            if (!staged.renameTo(target)) {
                staged.copyTo(target, overwrite = true)
                staged.delete()
            }
            clear(baseDir, folderId, keep = target)
            target.absolutePath
        }.onFailure {
            runCatching { staged.delete() }
        }.getOrNull()
    }

    /** Removes all stored custom cover files for folder [folderId]. */
    fun clear(context: Context, folderId: Long) = clear(coversDir(context), folderId)

    internal fun clear(baseDir: File, folderId: Long, keep: File? = null) {
        val prefix = "folder_${folderId}_"
        val exactPrefix = "folder_${folderId}."
        val keepPath = keep?.absolutePath
        runCatching {
            baseDir.listFiles { file ->
                (file.name.startsWith(prefix) || file.name.startsWith(exactPrefix)) &&
                    file.absolutePath != keepPath
            }?.forEach { it.delete() }
        }
    }

    /** Returns the local [File] only when [path] points to an existing regular file. */
    fun existingFile(path: String?): File? {
        if (path.isNullOrBlank()) return null
        return File(path).takeIf { it.isFile }
    }
}
