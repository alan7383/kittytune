package android.util

import java.io.File
import java.io.FileOutputStream

/** The new content only replaces the old once it is all there. */
class AtomicFile(private val file: File) {
    private val next = File(file.path + ".new")
    fun readFully(): ByteArray = file.readBytes()
    fun startWrite(): FileOutputStream { file.parentFile?.mkdirs(); return FileOutputStream(next) }
    fun finishWrite(out: FileOutputStream?) { out?.close(); if (!next.renameTo(file)) throw okio.IOException("Could not replace ${file.name}") }
    fun failWrite(out: FileOutputStream?) { out?.close(); next.delete() }
}
