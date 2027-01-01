package com.alananasss.kittytune.data.translation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import com.google.gson.JsonParser
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType

/** What a text is, for the services that can be told. */
enum class TranslationKind { LYRICS, TEXT }

/**
 * The Android app's anonymous oneshot identity. DeepL's app sends these values in headers; the JSON request itself
 * carries no app information. The version and build match the DeepL 26.51(294) APK this profile was taken from.
 */
internal data class DeepLKeylessProfile(
    val instanceId: String,
    val sessionId: String,
    val osVersion: String,
    val deviceModel: String,
    val cpuAbi: String,
) {
    val userAgent: String get() = "DeepL/$APP_VERSION($APP_BUILD) Android $osVersion ($deviceModel;$cpuAbi)"

    companion object {
        const val APP_VERSION = "26.51"
        const val APP_BUILD = "294"
    }
}

/** Where the services answer. Replaced by a local server in the tests. */
internal data class ServiceUrls(
    val google: String = "https://translate.googleapis.com/translate_a/single",
    val deepL: String = "https://api.deepl.com/v2/translate",
    val deepLFreePlan: String = "https://api-free.deepl.com/v2/translate",
    val deepLKeyless: String = "https://oneshot-free.www.deepl.com/v1/translate",
    val yandex: String = "https://translate.yandex.net/api/v1/tr.json/translate",
    val microsoft: String = "https://api.cognitive.microsofttranslator.com/translate",
)

/**
 * Speaks to every translation service. Nothing else in the app does.
 *
 * Both calls hand over each batch as it arrives, so a refusal on the third batch does not lose the first two, and then
 * throw a [TranslationException] that says what went wrong. Batching and the service formats follow the Metrolist project
 * (C) 2026, GPL-3.0 (LyricsTranslationClient.kt).
 */
internal class TranslationClient(
    private val http: TranslationHttp,
    private val urls: ServiceUrls = ServiceUrls(),
    private val now: () -> Long = System::currentTimeMillis,
    private val pause: suspend (Long) -> Unit = { delay(it) },
    private val keylessProfile: () -> DeepLKeylessProfile = { TranslationPlatform.deepLKeylessProfile() },
) {
    private val ai = AiTranslationClient(http, now)
    private val keyless by lazy(keylessProfile)

    /** @param retry false when somebody else can be asked instead: a second try would only make the user wait for them. */
    suspend fun translate(
        texts: List<String>,
        target: String,
        kind: TranslationKind,
        config: TranslationConfig,
        retry: Boolean = true,
        onBatch: suspend (Map<String, String>) -> Unit,
    ) {
        requireReady(config)
        when (config.providerId) {
            TranslationProvider.GOOGLE -> batches(texts, GOOGLE_BATCH_CHARS, maxLines = 200) { batch ->
                onBatch(withRetry(retry) { google(batch, target) })
            }
            TranslationProvider.DEEPL -> batches(texts, 60_000, maxLines = 50) { batch ->
                onBatch(withRetry(retry) { deepL(batch, target, config) })
            }
            TranslationProvider.DEEPL_FREE -> batches(texts, KEYLESS_BATCH_CHARS, maxLines = 50) { batch ->
                onBatch(withRetry(retry) { deepLKeyless(batch, target, config) })
            }
            TranslationProvider.YANDEX -> batches(texts, 9_000, maxLines = 50) { batch ->
                onBatch(withRetry(retry) { yandex(batch, target) })
            }
            TranslationProvider.MICROSOFT -> batches(texts, 9_000, maxLines = 50) { batch ->
                onBatch(withRetry(retry) { microsoft(batch, target) })
            }
            else -> batches(texts, AI_BATCH_CHARS, AI_BATCH_LINES) { batch ->
                onBatch(withRetry(retry) { ai.translate(batch, target, kind, config) })
            }
        }
    }

    /** The texts in Latin letters. An AI service does it itself; the others cannot, so Google does it for them. */
    suspend fun romanize(texts: List<String>, config: TranslationConfig, retry: Boolean = true, onBatch: suspend (Map<String, String>) -> Unit) {
        if (config.provider.isAi) {
            requireReady(config)
            batches(texts, AI_BATCH_CHARS, AI_BATCH_LINES) { batch -> onBatch(withRetry(retry) { ai.romanize(batch, config) }) }
        } else {
            batches(texts, GOOGLE_BATCH_CHARS, maxLines = 50) { batch -> onBatch(withRetry(retry) { googleRomanization(batch) }) }
        }
    }

    private fun requireReady(config: TranslationConfig) {
        if (config.provider.editableEndpoint && config.endpoint.isBlank()) {
            throw TranslationException(TranslationFailure.BAD_ENDPOINT, "No address")
        }
        if (!config.isReady) throw TranslationException(TranslationFailure.MISSING_KEY, "No key")
    }

    // --- Google -------------------------------------------------------------------------------------------------------

    private suspend fun google(texts: List<String>, target: String): Map<String, String> {
        // One text keeps its own line breaks; several are told apart by them.
        if (texts.size == 1) return mapOf(texts[0] to googleAnswer(texts[0], target).trim())
        val answer = googleAnswer(texts.joinToString("\n") { it.oneLine() }, target).trim('\n').split("\n")
        if (answer.size == texts.size) return texts.zip(answer.map { it.trim() }).toMap()
        // It merged or split lines. Pairing them up anyway put translations under the wrong words, so ask in halves.
        val half = texts.size / 2
        return google(texts.take(half), target) + google(texts.drop(half), target)
    }

    private suspend fun googleAnswer(text: String, target: String): String =
        googleSegments(text, TranslationLanguages.google(target), "t").joinToString("") { it.getOrNull(0).orEmpty() }

    private suspend fun googleRomanization(texts: List<String>): Map<String, String> {
        val joined = texts.joinToString(" | ") { it.oneLine().replace('|', '/') }
        val segments = googleSegments(joined, "en", "rm")
        // Slot 3 is how the text itself reads, slot 2 how its translation does.
        val reading = segments.joinToString("") { it.getOrNull(3) ?: it.getOrNull(2).orEmpty() }.trim()
        if (texts.size == 1) return if (reading.isBlank()) mapOf(texts[0] to texts[0]) else mapOf(texts[0] to reading)
        val answer = reading.split('|').map { it.trim() }
        if (answer.size == texts.size && answer.none { it.isBlank() }) return texts.zip(answer).toMap()
        val half = texts.size / 2
        return googleRomanization(texts.take(half)) + googleRomanization(texts.drop(half))
    }

    private suspend fun googleSegments(text: String, target: String, want: String): List<List<String?>> {
        val url = TranslationHttp.checkedUrl(urls.google).newBuilder()
            .addQueryParameter("client", "gtx").addQueryParameter("sl", "auto")
            .addQueryParameter("tl", target).addQueryParameter("dt", want).build()
        val request = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0")
            .post(FormBody.Builder().add("q", text).build()).build()
        val reply = http.send(request)
        // Its refusals are a web page, sometimes a redirect to one, and never say why in a way a program can read.
        if (reply.status in 300..399 || reply.status == 403 || reply.status == 429) {
            throw TranslationException(TranslationFailure.RATE_LIMIT, "Google refused (${reply.status})", retryAt(now(), reply::header), reply.status)
        }
        if (!reply.isSuccess) throw reply.toException(now())
        val root = runCatching { JsonParser.parseString(reply.body).asJsonArray }.getOrNull()
            ?: throw TranslationException(TranslationFailure.INVALID_RESPONSE, "Google sent no JSON")
        val segments = root.firstOrNull()?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return segments.filter { it.isJsonArray }.map { segment ->
            segment.asJsonArray.map { if (it.isJsonPrimitive) it.asString else null }
        }
    }

    // --- DeepL --------------------------------------------------------------------------------------------------------

    private suspend fun deepL(texts: List<String>, target: String, config: TranslationConfig): Map<String, String> {
        val key = config.apiKey.trim()
        val body = com.google.gson.JsonObject().apply {
            add("text", jsonStrings(texts))
            addProperty("target_lang", TranslationLanguages.deepL(target))
            addProperty("preserve_formatting", true)
            config.formality.deepL?.let { addProperty("formality", it) }
        }
        val request = Request.Builder()
            // Keys of the free plan end in ":fx" and have an address of their own.
            .url(TranslationHttp.checkedUrl(if (key.endsWith(":fx")) urls.deepLFreePlan else urls.deepL))
            .headerOrFail("Authorization", "DeepL-Auth-Key $key")
            .post(TranslationHttp.jsonBody(body)).build()
        return deepLAnswer(texts, http.send(request, timeoutSeconds = 30), badKeyStatus = 403)
    }

    /**
     * The stateless request DeepL's Android app makes without an account. Unlike the browser-extension request this
     * replaced, the identity is in the client headers and the body is OneShotTranslationRequestDto. The app does not
     * send an Authorization header in the anonymous branch, so neither do we. Unofficial: DeepL can change or close it
     * at any time.
     */
    private suspend fun deepLKeyless(texts: List<String>, target: String, config: TranslationConfig): Map<String, String> {
        val answers = LinkedHashMap<String, String>()
        val short = ArrayList<String>()

        suspend fun sendShort() {
            if (short.isEmpty()) return
            batches(short, KEYLESS_BATCH_CHARS, maxLines = 50) { batch ->
                answers.putAll(deepLKeylessBatch(batch, target, config))
            }
            short.clear()
        }

        for (text in texts) {
            if (text.length <= KEYLESS_BATCH_CHARS) {
                short += text
            } else {
                sendShort()
                answers[text] = deepLKeylessLong(text, target, config)
            }
        }
        sendShort()
        return answers
    }

    /**
     * The anonymous endpoint caps one request at about 1,500 UTF-16 code units. A single comment or lyric line can be
     * longer, so split it at natural boundaries and put the separately translated parts back together.
     */
    private suspend fun deepLKeylessLong(text: String, target: String, config: TranslationConfig): String {
        val parts = splitKeyless(text, KEYLESS_BATCH_CHARS)
        val unique = parts.map { it.text }.distinct()
        val translated = LinkedHashMap<String, String>()
        batches(unique, KEYLESS_BATCH_CHARS, maxLines = 50) { batch ->
            translated.putAll(deepLKeylessBatch(batch, target, config))
        }
        return buildString {
            parts.forEachIndexed { index, part ->
                append(
                    translated[part.text]
                        ?: throw TranslationException(TranslationFailure.INVALID_RESPONSE, "DeepL lost part of a long text"),
                )
                if (index != parts.lastIndex) append(part.separator)
            }
        }
    }

    private fun splitKeyless(text: String, limit: Int): List<KeylessPart> {
        val parts = ArrayList<KeylessPart>()
        var start = 0
        while (start < text.length) {
            if (text.length - start <= limit) {
                parts += KeylessPart(text.substring(start), "")
                break
            }

            var end = start + limit
            // Never cut a surrogate pair in half: both halves must travel in the same request.
            if (Character.isHighSurrogate(text[end - 1])) end--
            var contentEnd = -1
            var next = -1
            val from = start + limit / 2

            // Prefer ending after a sentence, then after any whitespace, then after smaller punctuation.
            for (index in end - 1 downTo from) {
                if (text[index] in KEYLESS_SENTENCE_ENDS && (index + 1 >= text.length || text[index + 1].isWhitespace())) {
                    contentEnd = index + 1
                    next = contentEnd
                    while (next < text.length && text[next].isWhitespace()) next++
                    break
                }
            }
            if (contentEnd < 0) {
                for (index in end - 1 downTo from) {
                    if (text[index].isWhitespace()) {
                        contentEnd = index
                        next = index
                        while (next < text.length && text[next].isWhitespace()) next++
                        break
                    }
                }
            }
            if (contentEnd < 0) {
                for (index in end - 1 downTo from) {
                    if (text[index] in KEYLESS_SENTENCE_ENDS || text[index] in KEYLESS_CLAUSE_ENDS) {
                        contentEnd = index + 1
                        next = contentEnd
                        break
                    }
                }
            }

            if (contentEnd <= start || next <= start) {
                // One enormous word or token: this is the only case where there is no natural boundary to use.
                val separator = if (text[end - 1].isLetter() && text[end].isLetter()) " " else ""
                parts += KeylessPart(text.substring(start, end), separator)
                start = end
            } else {
                parts += KeylessPart(text.substring(start, contentEnd), text.substring(contentEnd, next))
                start = next
            }
        }
        return parts
    }

    /** One request of the anonymous DeepL DTO; every text must fit in a single anonymous allowance. */
    private suspend fun deepLKeylessBatch(texts: List<String>, target: String, config: TranslationConfig): Map<String, String> {
        val profile = keyless
        val body = com.google.gson.JsonObject().apply {
            add("text", jsonStrings(texts))
            addProperty("target_lang", TranslationLanguages.deepLKeyless(target))
            config.formality.deepLKeyless?.let { addProperty("formality", it) }
            addProperty("usage_type", "translate")
        }
        val request = Request.Builder().url(TranslationHttp.checkedUrl(urls.deepLKeyless))
            .header("Accept", "*/*")
            .header("X-Instance", profile.instanceId)
            .header("Client-Id", profile.instanceId)
            .header("User-Agent", profile.userAgent)
            .header("x-app-os-name", "Android")
            .header("x-app-os-version", profile.osVersion)
            .header("x-app-version", DeepLKeylessProfile.APP_VERSION)
            .header("x-app-build", DeepLKeylessProfile.APP_BUILD)
            .header("x-app-device", profile.deviceModel)
            .header("x-app-instance-id", profile.instanceId)
            .header("x-app-session-id", profile.sessionId)
            .post(TranslationHttp.jsonBody(body)).build()
        return deepLAnswer(texts, http.send(request, timeoutSeconds = 30), badKeyStatus = null)
    }

    private data class KeylessPart(val text: String, val separator: String)

    private fun deepLAnswer(texts: List<String>, reply: HttpReply, badKeyStatus: Int?): Map<String, String> {
        if (!reply.isSuccess) {
            val error = reply.toException(now())
            val failure = when {
                reply.status == badKeyStatus -> TranslationFailure.AUTHENTICATION
                reply.status == 400 && "target_lang" in reply.body -> TranslationFailure.LANGUAGE_UNSUPPORTED
                // Without a key there is nobody to authenticate: a refusal is about the connection.
                badKeyStatus == null && reply.status in setOf(401, 403) -> TranslationFailure.RATE_LIMIT
                else -> error.failure
            }
            throw TranslationException(failure, "DeepL: HTTP ${reply.status}", error.retryAtMs, reply.status)
        }
        val answer = parseObject(reply.body)?.array("translations")?.objects()?.map { it.text("text").orEmpty().trim() }
        if (answer == null || answer.size != texts.size) {
            throw TranslationException(TranslationFailure.INVALID_RESPONSE, "DeepL answered ${answer?.size} of ${texts.size} lines")
        }
        return texts.zip(answer).toMap()
    }

    // --- Yandex -------------------------------------------------------------------------------------------------------

    /**
     * Yandex's own free mobile endpoint: no key, a device id and the app's user-agent, the way its phone app asks. It
     * detects the source language itself. The format follows the AyuGram/exteragram project (C) 2026, GPL-3.0.
     */
    private suspend fun yandex(texts: List<String>, target: String): Map<String, String> {
        val deviceId = java.util.UUID.randomUUID().toString().replace("-", "")
        val form = FormBody.Builder().add("lang", TranslationLanguages.yandex(target)).add("format", "plain")
        texts.forEach { form.add("text", it) }
        val request = Request.Builder()
            .url("${urls.yandex}?srv=android&id=$deviceId-0-0")
            .header("User-Agent", YANDEX_USER_AGENT)
            .post(form.build()).build()
        val reply = http.send(request, timeoutSeconds = 30)
        val root = parseObject(reply.body)
        val code = root?.text("code")?.toIntOrNull() ?: reply.status
        // No key means nobody to authenticate: a refusal is the connection being turned away, like Google's.
        if (!reply.isSuccess || code !in 200..299) {
            val failure = if (code in setOf(401, 403, 429, 1052)) TranslationFailure.RATE_LIMIT else reply.toException(now()).failure
            throw TranslationException(failure, "Yandex: code $code", reply.toException(now()).retryAtMs, reply.status)
        }
        val answer = root?.array("text")?.mapNotNull { if (it.isJsonPrimitive) it.asString.trim() else null }
        if (answer == null || answer.size != texts.size) {
            throw TranslationException(TranslationFailure.INVALID_RESPONSE, "Yandex answered ${answer?.size} of ${texts.size} lines")
        }
        return texts.zip(answer).toMap()
    }

    // --- Microsoft ----------------------------------------------------------------------------------------------------

    /**
     * Microsoft's own free endpoint, reached the way its Android app does: no account, the request signed with the
     * shared secret every client of this endpoint carries. It detects the source language itself. The format and the
     * signing key follow the AyuGram/exteragram project (C) 2026, GPL-3.0.
     */
    private suspend fun microsoft(texts: List<String>, target: String): Map<String, String> {
        val path = "api.cognitive.microsofttranslator.com/translate?api-version=3.0&from=&to=" +
            TranslationLanguages.microsoft(target) + "&textType=plain"
        val body = com.google.gson.JsonArray().apply {
            texts.forEach { add(com.google.gson.JsonObject().apply { addProperty("Text", it) }) }
        }
        val request = Request.Builder()
            .url("https://$path")
            .header("X-Mt-Signature", microsoftSignature(path))
            .header("User-Agent", "okhttp/4.5.0")
            .post(body.toString().toRequestBody(JSON_UTF8))
            .build()
        val reply = http.send(request, timeoutSeconds = 30)
        if (!reply.isSuccess) throw reply.toException(now())
        val array = runCatching { JsonParser.parseString(reply.body).asJsonArray }.getOrNull()
        val answer = array?.objects()?.map { it.array("translations")?.firstObject()?.text("text").orEmpty().trim() }
        if (answer == null || answer.size != texts.size) {
            throw TranslationException(TranslationFailure.INVALID_RESPONSE, "Microsoft answered ${answer?.size} of ${texts.size} lines")
        }
        return texts.zip(answer).toMap()
    }

    /** The X-Mt-Signature the endpoint expects: HMAC-SHA256 over the request, the way the Microsoft Translator app signs it. */
    private fun microsoftSignature(url: String): String {
        val guid = java.util.UUID.randomUUID().toString().replace("-", "")
        val date = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", java.util.Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("GMT") }.format(java.util.Date())
        val escaped = java.net.URLEncoder.encode(url, "UTF-8")
        val toSign = "MSTranslatorAndroidApp$escaped$date$guid".lowercase().toByteArray(Charsets.UTF_8)
        val key = java.util.Base64.getDecoder().decode(MS_KEY + "=".repeat((4 - MS_KEY.length % 4) % 4))
        val mac = hmacSha256(key, toSign)
        val signature = java.util.Base64.getEncoder().encodeToString(mac)
        return "MSTranslatorAndroidApp::$signature::$date::$guid"
    }

    /** HMAC-SHA256 built on [MessageDigest], so it needs no JCE provider lookup (the native image has none). */
    private fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray {
        val block = 64
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val shortened = if (key.size > block) digest.digest(key) else key
        val padded = shortened.copyOf(block)
        val inner = ByteArray(block) { (padded[it].toInt() xor 0x36).toByte() }
        val outer = ByteArray(block) { (padded[it].toInt() xor 0x5c).toByte() }
        digest.reset(); digest.update(inner); val innerHash = digest.digest(message)
        digest.reset(); digest.update(outer); return digest.digest(innerHash)
    }

    // --- Shared -------------------------------------------------------------------------------------------------------

    private suspend fun batches(texts: List<String>, maxChars: Int, maxLines: Int, send: suspend (List<String>) -> Unit) {
        var batch = mutableListOf<String>()
        var chars = 0
        for (text in texts) {
            if (batch.isNotEmpty() && (chars + text.length > maxChars || batch.size >= maxLines)) {
                send(batch)
                batch = mutableListOf()
                chars = 0
            }
            batch += text
            chars += text.length
        }
        if (batch.isNotEmpty()) send(batch)
    }

    /** One more try for what may have been a hiccup. A refusal is not one: asking again only makes it last. */
    private suspend fun withRetry(retry: Boolean, request: suspend () -> Map<String, String>): Map<String, String> = try {
        request()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (first: Exception) {
        if (!retry || !first.toTranslationException().failure.isPassing) throw first.toTranslationException()
        pause(RETRY_DELAY_MS)
        try {
            request()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (second: Exception) {
            throw second.toTranslationException()
        }
    }

    private companion object {
        /** Its limit is 5,000. Most songs fit in one request, and fewer requests is what keeps it answering. */
        const val GOOGLE_BATCH_CHARS = 4_000
        /** The anonymous DeepL cap is about 1,500 UTF-16 units; leave room for the formatting around it. */
        const val KEYLESS_BATCH_CHARS = 1_400
        const val KEYLESS_SENTENCE_ENDS = ".!?;…。！？；"
        const val KEYLESS_CLAUSE_ENDS = ",，、:："
        const val AI_BATCH_CHARS = 6_000
        const val AI_BATCH_LINES = 80
        const val RETRY_DELAY_MS = 1_000L
        val JSON_UTF8 = "application/json; charset=UTF-8".toMediaType()
        /** Microsoft Translator's own app signing key, the same one every client of this endpoint uses (not a user's). */
        const val MS_KEY = "oik6PdDdMnOXemTbwvMn9de/h9lFnfBaCWbGMMZqqoSaQaqUOqjVGm5NqsmjcBI1x+sS9ugjB55HEJWRiFXYFw"
        const val YANDEX_USER_AGENT = "ru.yandex.translate/21.15.4.21402814 (Xiaomi Redmi K20 Pro; Android 11)"
    }
}

internal fun String.oneLine(): String = replace(Regex("""\s*\n\s*"""), " ")

internal fun jsonStrings(texts: List<String>) = com.google.gson.JsonArray().apply { texts.forEach { add(it) } }

/** A key pasted with a stray character cannot be sent as a header at all: that is a wrong key, not a crash. */
internal fun Request.Builder.headerOrFail(name: String, value: String): Request.Builder = try {
    header(name, value)
} catch (_: IllegalArgumentException) {
    throw TranslationException(TranslationFailure.AUTHENTICATION, "The key has characters a key cannot have")
}
