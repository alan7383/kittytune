package com.alananasss.kittytune.data

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

internal data class MediaFingerprint(val size: Long, val sha256: String)

internal fun fingerprint(input: InputStream): MediaFingerprint = input.use {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var size = 0L
    while (true) {
        val count = it.read(buffer)
        if (count < 0) break
        digest.update(buffer, 0, count)
        size += count
    }
    MediaFingerprint(size, digest.digest().joinToString("") { byte -> "%02x".format(byte) })
}

/** Close the write handle before reading back; never remove the source on failure. */
internal fun copyMediaVerified(source: File, output: () -> OutputStream, readBack: () -> InputStream): MediaFingerprint {
    val size = source.length()
    val modified = source.lastModified()
    require(source.isFile && size > 0) { "Empty or missing source audio" }
    val digest = MessageDigest.getInstance("SHA-256")
    var copied = 0L
    output().use { out -> source.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            out.write(buffer, 0, count)
            digest.update(buffer, 0, count)
            copied += count
        }
    } }
    check(copied == size && source.length() == size && source.lastModified() == modified) { "Source changed during copy" }
    val expected = MediaFingerprint(copied, digest.digest().joinToString("") { byte -> "%02x".format(byte) })
    check(fingerprint(readBack()) == expected) { "Audio copy verification failed" }
    return expected
}
