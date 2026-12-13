package com.alananasss.kittytune.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

internal object PublicMusicDownloads {
    const val RELATIVE_DIRECTORY = "Music/KittyTune/"

    fun available(context: Context): Boolean = Build.VERSION.SDK_INT >= 29 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun stage(context: Context, name: String, mime: String, subDirectory: String? = null): String {
        check(available(context)) { "Public Music storage permission unavailable" }
        val folder = safeMusicSubdirectory(subDirectory)
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, RELATIVE_DIRECTORY + folder)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            return context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)?.toString()
                ?: throw IOException("Cannot create audio in Music/KittyTune")
        }
        @Suppress("DEPRECATION")
        val directory = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "KittyTune/$folder")
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create Music/KittyTune" }
        var target = File(directory, name)
        var suffix = 1
        while (!target.createNewFile()) {
            val original = File(name)
            target = File(directory, "${original.nameWithoutExtension} (${suffix++}).${original.extension}")
        }
        return target.absolutePath
    }

    fun input(context: Context, path: String): InputStream =
        if (path.startsWith("content://")) context.contentResolver.openInputStream(Uri.parse(path))
            ?: throw IOException("Cannot read copied audio") else File(path).inputStream()

    fun output(context: Context, path: String): OutputStream =
        if (path.startsWith("content://")) context.contentResolver.openOutputStream(Uri.parse(path), "rwt")
            ?: throw IOException("Cannot write copied audio") else File(path).outputStream()

    fun publish(context: Context, path: String) {
        if (path.startsWith("content://")) {
            check(context.contentResolver.update(Uri.parse(path), ContentValues().apply {
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Audio.Media.IS_PENDING, 0)
            }, null, null) == 1) { "Cannot publish copied audio" }
        } else {
            MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
        }
    }

    fun discard(context: Context, path: String) {
        if (path.startsWith("content://")) context.contentResolver.delete(Uri.parse(path), null, null)
        else File(path).let { check(!it.exists() || it.delete()) { "Cannot remove incomplete copy" } }
    }

    fun store(context: Context, source: File, name: String, mime: String, subDirectory: String?): String {
        val destination = stage(context, name, mime, subDirectory)
        try {
            copyMediaVerified(source, { output(context, destination) }, { input(context, destination) })
            publish(context, destination)
            return destination
        } catch (e: Exception) {
            try { discard(context, destination) } catch (cleanup: Exception) { e.addSuppressed(cleanup) }
            throw e
        }
    }
}
