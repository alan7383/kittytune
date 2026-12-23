package com.alananasss.kittytune

import kotlin.io.encoding.Base64

/**
 * SoundCloud's FairPlay exchange, as its web player performs it for `cbc-encrypted-hls`: a GET on the
 * license address gives the application certificate, a POST turns the player's request (SPC) into the
 * key message (CKC), Base64 in both directions.
 */
object FairPlayLicense {
    const val SERVER = "https://license.media-streaming.soundcloud.cloud"
    const val CERTIFICATE_URL = "$SERVER/playback/fairplay"
    const val KEY_SYSTEM = "com.apple.streamingkeydelivery"

    /** The key's name inside the playlist's `skd://` address, null when it is not one. */
    fun assetId(keyUri: String): String? =
        keyUri.takeIf { it.startsWith("skd://") }?.removePrefix("skd://")?.ifBlank { null }

    /** The same unescaped `spc=…&assetId=…` body the web player sends as `application/json`. */
    fun requestBody(spc: ByteArray, assetId: String): String = "spc=${Base64.encode(spc)}&assetId=$assetId"

    /** The binary key message, or null when the server answered something else. */
    fun parseResponse(body: String): ByteArray? =
        runCatching { Base64.decode(body.trim()) }.getOrNull()?.takeIf { it.isNotEmpty() }
}
