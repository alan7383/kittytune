package com.alananasss.kittytune.wear.data

import com.alananasss.kittytune.wear.common.WearConstants
import com.alananasss.kittytune.wear.common.WearLibrary
import com.alananasss.kittytune.wear.common.WearLicenseRequest
import com.alananasss.kittytune.wear.common.WearLikeRequest
import com.alananasss.kittytune.wear.common.WearQueue
import com.alananasss.kittytune.wear.common.WearReadRequest
import com.alananasss.kittytune.wear.common.WearReply
import com.alananasss.kittytune.wear.common.WearStream
import com.alananasss.kittytune.wear.common.WearTracksPage
import com.alananasss.kittytune.wear.common.WearTracksRequest
import java.nio.ByteBuffer
import java.util.Base64
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** What the watch can ask about the library and about songs it plays itself, in its own types. */
class PhoneRequests(private val link: PhoneLink) {

    suspend fun library(): WearLibrary =
        json.decodeFromString(document(WearConstants.REQUEST_LIBRARY, "", PhoneLink.SLOW_TIMEOUT_MS))

    suspend fun tracks(request: WearTracksRequest): WearTracksPage = json.decodeFromString(
        document(WearConstants.REQUEST_TRACKS, json.encodeToString(request), PhoneLink.SLOW_TIMEOUT_MS)
    )

    suspend fun queue(): WearQueue = json.decodeFromString(document(WearConstants.REQUEST_QUEUE))

    suspend fun like(ref: String, liked: Boolean) {
        document(WearConstants.REQUEST_LIKE, json.encodeToString(WearLikeRequest(ref, liked)))
    }

    suspend fun stream(ref: String): WearStream =
        json.decodeFromString(document(WearConstants.REQUEST_STREAM, ref, PhoneLink.SLOW_TIMEOUT_MS))

    suspend fun artwork(address: String): ByteArray = bytes(WearConstants.REQUEST_ARTWORK, address)

    suspend fun license(relayId: String, challenge: ByteArray): ByteArray = bytes(
        WearConstants.REQUEST_STREAM_LICENSE,
        json.encodeToString(WearLicenseRequest(relayId, Base64.getEncoder().encodeToString(challenge))),
    )

    /** A piece of a song, and how long the whole is (-1 while the phone does not know). */
    class Piece(val total: Long, val bytes: ByteArray)

    suspend fun read(relayId: String, position: Long, length: Int): Piece {
        val request = json.encodeToString(WearReadRequest(relayId, position, length))
        val buffer = ByteBuffer.wrap(bytes(WearConstants.REQUEST_STREAM_READ, request))
        val total = buffer.long
        return Piece(total, ByteArray(buffer.remaining()).also(buffer::get))
    }

    private suspend fun document(path: String, payload: String = "", timeoutMs: Long = PhoneLink.COMMAND_TIMEOUT_MS) =
        WearReply.readDocument(link.request(path, payload.toByteArray(), timeoutMs))

    private suspend fun bytes(path: String, payload: String) =
        WearReply.readBytes(link.request(path, payload.toByteArray(), PhoneLink.SLOW_TIMEOUT_MS))

    companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
