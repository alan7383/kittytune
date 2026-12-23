package com.alananasss.kittytune.data

import android.content.Context
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

/** The app's own folder in the Files app, where the person finds their music. */
internal object PublicMusicDownloads {
    const val RELATIVE_DIRECTORY = "KittyTune/"
    private val root get() = File(NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).first() as String)

    fun available(context: Context) = true
    fun stage(context: Context, name: String, mime: String, subDirectory: String? = null): String {
        val directory = File(root, safeMusicSubdirectory(subDirectory))
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create the music folder" }
        val original = File(name); var target = File(directory, name); var suffix = 1
        while (!target.createNewFile()) target = File(directory, "${original.nameWithoutExtension} (${suffix++}).${original.extension}")
        return target.absolutePath
    }
    fun input(context: Context, path: String): InputStream = File(path).inputStream()
    fun output(context: Context, path: String): OutputStream = File(path).outputStream()
    fun publish(context: Context, path: String) = Unit
    fun discard(context: Context, path: String) = File(path).let { check(!it.exists() || it.delete()) { "Cannot remove incomplete copy" } }
    fun store(context: Context, source: File, name: String, mime: String, subDirectory: String?): String {
        val destination = stage(context, name, mime, subDirectory)
        try { copyMediaVerified(source, { output(context, destination) }, { input(context, destination) }); return destination }
        catch (e: Exception) { try { discard(context, destination) } catch (cleanup: Exception) { e.addSuppressed(cleanup) }; throw e }
    }
}
