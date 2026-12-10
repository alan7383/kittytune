package com.alananasss.kittytune.data

import android.net.Uri
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.drm.ExoMediaDrm
import androidx.media3.exoplayer.drm.MediaDrmCallback
import androidx.media3.exoplayer.drm.MediaDrmCallbackException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

/** SoundCloud's license server answered, and refused. [serverCode] is its own name for the reason. */
internal class LicenseRefusedException(val httpCode: Int, val serverCode: String?) :
    IOException("License request failed (code=$httpCode${serverCode?.let { ", reason=$it" }.orEmpty()})")

/**
 * Widevine callback for SoundCloud streams, following the official app's `SoundCloudMediaDrmCallback`.
 *
 * The key request produced by MediaDrm is POSTed to the license server together with a license token
 * obtained from the transcoding endpoint; see [DrmAuthorization] for how long such a token is kept.
 */
@UnstableApi
internal class SoundCloudDrmCallback(
    private val isOffline: Boolean = false,
    private val authorization: () -> DrmAuthorization?,
) : MediaDrmCallback {

    /** For a one-off session whose token was resolved just before. */
    constructor(licenseAuthToken: String) : this(
        authorization = DrmAuthorization(licenseAuthToken).let { fixed -> { fixed } }
    )

    private val client: OkHttpClient
        get() = com.alananasss.kittytune.data.network.ProxyManager.getOkHttpClient()

    override fun executeKeyRequest(uuid: UUID, request: ExoMediaDrm.KeyRequest): MediaDrmCallback.Response {
        // soundtune:// items resolve their stream after MediaSource creation, so the authorization is
        // read when MediaDrm actually needs it, not when the queue is prepared.
        val grant = authorization() ?: throw IOException("Missing SoundCloud DRM license token")
        val endpoint = if (isOffline) PERSISTABLE_URL else PLAYBACK_URL
        return retryable(endpoint) {
            val body = requestWithRenewal(grant) { token -> requestLicense(endpoint, token, grant, request.data) }
            Log.d(TAG, "Widevine license acquired (${body.size} bytes, offline=$isOffline)")
            MediaDrmCallback.Response(body)
        }
    }

    override fun executeProvisionRequest(uuid: UUID, request: ExoMediaDrm.ProvisionRequest): MediaDrmCallback.Response {
        Log.d(TAG, "executeProvisionRequest")
        val httpRequest = Request.Builder()
            .url(request.defaultUrl + "&signedRequest=" + String(request.data))
            .post(ByteArray(0).toRequestBody(OCTET_STREAM))
            .build()
        return retryable(request.defaultUrl) {
            client.newCall(httpRequest).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Provision request failed (code=${response.code})")
                MediaDrmCallback.Response(response.body.bytes())
            }
        }
    }

    private fun requestLicense(endpoint: String, token: String, grant: DrmAuthorization, challenge: ByteArray): ByteArray {
        val httpRequest = Request.Builder()
            .url("$endpoint?license_token=$token")
            .apply { grant.accountToken()?.let { header("Authorization", "OAuth $it") } }
            .post(challenge.toRequestBody(OCTET_STREAM))
            .build()
        return client.newCall(httpRequest).execute().use { response ->
            if (!response.isSuccessful) {
                val reason = serverErrorCode(runCatching { response.body.string() }.getOrNull())
                Log.e(TAG, "License request refused (code=${response.code}, reason=$reason, offline=$isOffline)")
                throw LicenseRefusedException(response.code, reason)
            }
            response.body.bytes()
        }
    }

    /** A connection that drops is reported the way Media3 retries on its own; a refusal is final. */
    private inline fun <T> retryable(url: String, block: () -> T): T = try {
        block()
    } catch (refused: LicenseRefusedException) {
        throw refused
    } catch (e: IOException) {
        val uri = Uri.parse(url)
        throw MediaDrmCallbackException(DataSpec(uri), uri, emptyMap(), 0L, e)
    }

    companion object {
        private const val TAG = "SoundCloudDrmCallback"
        private const val LICENSE_SERVER = "https://license.media-streaming.soundcloud.cloud"
        private const val PLAYBACK_URL = "$LICENSE_SERVER/playback/widevine"
        private const val PERSISTABLE_URL = "$LICENSE_SERVER/persistable/widevine"
        private val OCTET_STREAM = "application/octet-stream".toMediaType()

        /** Runs [request], giving a refused token one chance to be replaced. Rate limiting is respected. */
        internal fun <T> requestWithRenewal(grant: DrmAuthorization, request: (String) -> T): T = try {
            request(grant.take())
        } catch (refused: LicenseRefusedException) {
            if (refused.httpCode == 429) throw refused
            val fresh = grant.renew() ?: throw refused
            request(fresh)
        }

        internal fun serverErrorCode(body: String?): String? = try {
            body?.takeIf { it.trimStart().startsWith("{") }?.let { JSONObject(it).optString("code") }?.ifBlank { null }
        } catch (_: org.json.JSONException) {
            null
        }
    }
}
