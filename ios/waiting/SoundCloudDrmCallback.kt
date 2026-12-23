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
import com.alananasss.kittytune.FairPlayLicense

/** SoundCloud's license server answered, and refused. [serverCode] is its own name for the reason. */
internal class LicenseRefusedException(val httpCode: Int, val serverCode: String?) :
    IOException("License request failed (code=$httpCode${serverCode?.let { ", reason=$it" }.orEmpty()})")

/**
 * FairPlay callback for SoundCloud streams, following its web player and the Android callback of the same name.
 *
 * The key request produced by the system is POSTed to the license server together with a license token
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
            val body = requestWithRenewal(grant) { token -> requestLicense(endpoint, token, grant, request) }
            Log.d(TAG, "FairPlay license acquired (${body.size} bytes, offline=$isOffline)")
            MediaDrmCallback.Response(body)
        }
    }

    override fun certificate(): ByteArray = kept ?: client.newCall(Request.Builder().url(PLAYBACK_URL).build()).execute().use { response ->
        if (!response.isSuccessful) throw LicenseRefusedException(response.code, "certificate")
        response.body.bytes().also { kept = it }
    }

    private fun requestLicense(endpoint: String, token: String, grant: DrmAuthorization, challenge: ExoMediaDrm.KeyRequest): ByteArray {
        val httpRequest = Request.Builder()
            .url("$endpoint?license_token=$token")
            .apply { grant.accountToken()?.let { header("Authorization", "OAuth $it") } }
            .post(FairPlayLicense.requestBody(challenge.data, challenge.assetId).toRequestBody(JSON))
            .build()
        return client.newCall(httpRequest).execute().use { response ->
            if (!response.isSuccessful) {
                val reason = serverErrorCode(runCatching { response.body.string() }.getOrNull())
                Log.e(TAG, "License request refused (code=${response.code}, reason=$reason, offline=$isOffline)")
                throw LicenseRefusedException(response.code, reason)
            }
            FairPlayLicense.parseResponse(response.body.string()) ?: throw IOException("Not a FairPlay key")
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
        @kotlin.concurrent.Volatile private var kept: ByteArray? = null
        private const val TAG = "SoundCloudDrmCallback"
        private const val LICENSE_SERVER = "https://license.media-streaming.soundcloud.cloud"
        private const val PLAYBACK_URL = "$LICENSE_SERVER/playback/fairplay"
        private const val PERSISTABLE_URL = "$LICENSE_SERVER/persistable/fairplay"
        private val JSON = "application/json".toMediaType()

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
