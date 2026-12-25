package com.alananasss.kittytune.data.translation

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

// The categories follow the Metrolist project (C) 2026, GPL-3.0 (LyricsTranslationFailure.kt).

/** Why a translation did not arrive. Each one has its own message for the user, see `messageKey`. */
enum class TranslationFailure(val messageKey: String) {
    MISSING_KEY("translation_error_missing_key"),
    BAD_ENDPOINT("translation_error_endpoint"),
    AUTHENTICATION("translation_error_key"),
    ACCESS_DENIED("translation_error_denied"),
    DATA_POLICY("translation_error_privacy"),
    CREDIT_LIMIT("translation_error_credit"),
    RATE_LIMIT("translation_error_rate"),
    DAILY_LIMIT("translation_error_daily"),
    MODEL_BUSY("translation_error_busy"),
    MODEL_UNAVAILABLE("translation_error_model"),
    LANGUAGE_UNSUPPORTED("translation_error_language"),
    NETWORK("translation_error_network"),
    TIMEOUT("translation_error_timeout"),
    INVALID_RESPONSE("translation_error_response"),
    INCOMPLETE_RESPONSE("translation_error_incomplete"),
    REQUEST_FAILED("translation_error_failed"),

    /** Every service of the automatic choice was asked, and each had its own reason. */
    ALL_FAILED("translation_error_all");

    /** Waiting is what helps, so automatic requests stop for a while instead of making the refusal last longer. */
    val isLimit: Boolean get() = this == RATE_LIMIT || this == DAILY_LIMIT

    /** Worth one more try straight away; the others would get the same answer. */
    val isPassing: Boolean
        get() = this == NETWORK || this == TIMEOUT || this == INVALID_RESPONSE || this == REQUEST_FAILED
}

class TranslationException(
    val failure: TranslationFailure,
    /** For logs only. Never holds a key or the text sent. */
    message: String,
    /** When the service says it will answer again, in epoch milliseconds. */
    val retryAtMs: Long? = null,
    val httpStatus: Int? = null,
) : Exception(message)

internal fun Throwable.toTranslationException(): TranslationException = when (this) {
    is TranslationException -> this
    is SocketTimeoutException, is InterruptedIOException -> TranslationException(TranslationFailure.TIMEOUT, "Timed out")
    is IOException -> TranslationException(TranslationFailure.NETWORK, "Network error: ${javaClass.simpleName}")
    is IllegalArgumentException -> TranslationException(TranslationFailure.BAD_ENDPOINT, "Bad request: ${javaClass.simpleName}")
    else -> TranslationException(TranslationFailure.INVALID_RESPONSE, "Unreadable answer: ${javaClass.simpleName}")
}

/** Reads what a refusal means from its status, its headers and, for AI services, the error it describes. */
internal fun classifyHttpFailure(status: Int, body: String, header: (String) -> String?): TranslationFailure {
    val root = parseObject(body)
    val error = root?.obj("error") ?: root?.array("choices")?.firstObject()?.obj("error")
    val metadata = error?.obj("metadata")
    val type = metadata?.text("error_type") ?: error?.text("error_type") ?: error?.text("type")
    val message = (error?.text("message") ?: root?.text("message") ?: root?.text("error")).orEmpty().lowercase()
    val code = error?.text("code")?.toIntOrNull() ?: status
    return when {
        "data policy" in message || "privacy settings" in message -> TranslationFailure.DATA_POLICY
        "api key not valid" in message || "api_key_invalid" in body.lowercase() -> TranslationFailure.AUTHENTICATION
        type == "insufficient_quota" || "credit balance" in message || code == 402 || code == 456 -> TranslationFailure.CREDIT_LIMIT
        type == "authentication" || type == "authentication_error" || code == 401 -> TranslationFailure.AUTHENTICATION
        code == 403 -> TranslationFailure.ACCESS_DENIED
        type == "rate_limit_exceeded" || code == 429 -> when {
            "daily" in message || "per day" in message || "per-day" in message -> TranslationFailure.DAILY_LIMIT
            header("X-RateLimit-Limit") != null -> TranslationFailure.RATE_LIMIT
            "upstream" in message || metadata?.has("provider_name") == true -> TranslationFailure.MODEL_BUSY
            else -> TranslationFailure.RATE_LIMIT
        }
        type == "overloaded_error" || code == 529 || code == 503 -> TranslationFailure.MODEL_BUSY
        code == 404 -> TranslationFailure.MODEL_UNAVAILABLE
        code == 408 || code == 504 -> TranslationFailure.TIMEOUT
        else -> TranslationFailure.REQUEST_FAILED
    }
}

/** The moment a limit ends, when the service gives one. */
internal fun retryAt(now: Long, header: (String) -> String?): Long? {
    header("Retry-After")?.trim()?.toLongOrNull()?.takeIf { it in 1..86_400 }?.let { return now + it * 1_000 }
    val reset = header("X-RateLimit-Reset")?.trim()?.toLongOrNull() ?: return null
    return (if (reset < 1_000_000_000_000) reset * 1_000 else reset).takeIf { it > now && it - now <= 86_400_000 }
}

// Gson's tree, read without throwing: a service may put anything in any field. The tree needs no reflection, which the
// desktop's native build would have to be told about.

internal fun parseObject(text: String): JsonObject? =
    runCatching { JsonParser.parseString(text) }.getOrNull()?.takeIf { it.isJsonObject }?.asJsonObject

internal fun JsonObject.obj(key: String): JsonObject? = get(key)?.takeIf { it.isJsonObject }?.asJsonObject

internal fun JsonObject.array(key: String): com.google.gson.JsonArray? = get(key)?.takeIf { it.isJsonArray }?.asJsonArray

internal fun JsonObject.text(key: String): String? = get(key)?.takeIf { it.isJsonPrimitive }?.asString

internal fun com.google.gson.JsonArray.objects(): List<JsonObject> = mapNotNull { if (it.isJsonObject) it.asJsonObject else null }

internal fun com.google.gson.JsonArray.firstObject(): JsonObject? = objects().firstOrNull()
