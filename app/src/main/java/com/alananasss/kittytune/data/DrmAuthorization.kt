package com.alananasss.kittytune.data

/**
 * The right to ask SoundCloud's license server for a key, and the means to obtain it again.
 *
 * The official app never keeps a license token: every key request first calls the transcoding
 * endpoint, which answers with a new one. A token kept from the moment the stream was resolved may be
 * long dead by the time MediaDrm needs it (a preloaded track, a paused queue, a key renewed during
 * playback). The token resolved with the stream is therefore used for one key request only, and every
 * later request fetches its own.
 */
internal class DrmAuthorization(
    initialToken: String,
    private val oauthToken: () -> String? = { null },
    private val refresh: (() -> String?)? = null,
) {
    @Volatile
    var token: String = initialToken
        private set

    private var used = false

    /** Account token sent along with license requests, as the official app does. */
    fun accountToken(): String? = oauthToken()

    /** The token for a new key request. */
    @Synchronized
    fun take(): String {
        if (used) renew()
        used = true
        return token
    }

    /** Replaces a token the license server refused. Null when there is no newer one to be had. */
    @Synchronized
    fun renew(): String? {
        val fresh = refresh?.invoke()?.takeIf { it.isNotBlank() && it != token } ?: return null
        token = fresh
        used = true
        return fresh
    }
}
