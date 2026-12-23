package com.alananasss.kittytune.data.translation

import com.google.gson.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okio.ByteString.Companion.toByteString
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Signs in to OpenRouter without the user having to make a key: they approve in the browser, copy the code it shows and
 * paste it back. The code is useless without the secret this side kept (PKCE). Follows the Metrolist project (C) 2026,
 * GPL-3.0 (OpenRouterAuth.kt).
 */
internal class OpenRouterSignIn(
    private val http: TranslationHttp,
    private val keysUrl: String = "https://openrouter.ai/api/v1/auth/keys",
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** What to open in the browser, and what to keep until the code comes back. */
    class Start(val url: String, val pending: String)

    fun start(): Start {
        val secret = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })
        val url = "https://openrouter.ai/auth".toHttpUrl().newBuilder()
            .addQueryParameter("code_challenge", challenge(secret))
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("key_label", AiTranslationClient.APP_NAME)
            .build()
        return Start(url.toString(), "${now()}:$secret")
    }

    fun isPending(pending: String?): Boolean = secretOf(pending) != null

    /** The key for [code]. */
    suspend fun exchange(pending: String?, code: String): String {
        val secret = secretOf(pending) ?: throw TranslationException(TranslationFailure.AUTHENTICATION, "The sign-in expired")
        val body = JsonObject().apply {
            addProperty("code", code.trim())
            addProperty("code_verifier", secret)
            addProperty("code_challenge_method", "S256")
        }
        val reply = http.send(Request.Builder().url(keysUrl).post(TranslationHttp.jsonBody(body)).build())
        if (!reply.isSuccess) throw reply.toException(now())
        return parseObject(reply.body)?.text("key")?.takeIf { it.isNotBlank() }
            ?: throw TranslationException(TranslationFailure.INVALID_RESPONSE, "No key in the answer")
    }

    private fun secretOf(pending: String?): String? {
        val startedAt = pending?.substringBefore(':')?.toLongOrNull() ?: return null
        return pending.substringAfter(':').takeIf { it.isNotEmpty() && now() - startedAt in 0..VALID_MS }
    }

    internal companion object {
        private const val VALID_MS = 10 * 60_000L

        fun challenge(secret: String): String = encode(MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()))

        private fun encode(bytes: ByteArray): String = bytes.toByteString().base64Url().trimEnd('=')
    }
}
