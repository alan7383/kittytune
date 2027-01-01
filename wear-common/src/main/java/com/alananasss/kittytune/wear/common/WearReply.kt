package com.alananasss.kittytune.wear.common

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** The phone answered that it could not do it. */
class WearPhoneException(message: String) : Exception(message)

/** The phone runs a KittyTune from before this request existed. */
class WearPhoneOutdatedException : Exception("KittyTune on the phone is too old")

/**
 * The envelope of every answer that is not a playback state. Its first byte tells a compressed document, raw
 * bytes and an error apart, and never matches the JSON an older phone sends for a request it does not know.
 */
object WearReply {
    private const val DOCUMENT: Byte = 1
    private const val BYTES: Byte = 2
    private const val ERROR: Byte = 3

    /** Lists of songs repeat themselves a lot; compressed they cross Bluetooth in a fraction of the time. */
    fun document(json: String): ByteArray {
        val output = ByteArrayOutputStream()
        output.write(DOCUMENT.toInt())
        GZIPOutputStream(output).use { it.write(json.toByteArray(Charsets.UTF_8)) }
        return output.toByteArray()
    }

    fun bytes(data: ByteArray): ByteArray = byteArrayOf(BYTES) + data

    fun error(message: String): ByteArray = byteArrayOf(ERROR) + message.toByteArray(Charsets.UTF_8)

    fun readDocument(reply: ByteArray): String = open(reply, DOCUMENT) {
        GZIPInputStream(ByteArrayInputStream(it)).use { stream -> stream.readBytes() }.toString(Charsets.UTF_8)
    }

    fun readBytes(reply: ByteArray): ByteArray = open(reply, BYTES) { it }

    private fun <T> open(reply: ByteArray, expected: Byte, read: (ByteArray) -> T): T {
        val body = if (reply.isEmpty()) reply else reply.copyOfRange(1, reply.size)
        return when (reply.firstOrNull()) {
            expected -> read(body)
            ERROR -> throw WearPhoneException(body.toString(Charsets.UTF_8))
            else -> throw WearPhoneOutdatedException()
        }
    }
}
