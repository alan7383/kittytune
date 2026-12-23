package com.alananasss.kittytune.data.translation

import com.google.gson.JsonObject
import com.google.gson.stream.JsonReader
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import okhttp3.Request
import java.io.StringReader
import java.util.concurrent.ConcurrentHashMap

/**
 * The models a service offers right now: its own list, with prices from models.dev, and the hand-picked ones first.
 * Which models are kept follows the Metrolist project (C) 2026, GPL-3.0 (AiModelCatalog.kt).
 */
internal class AiModelCatalog(private val http: TranslationHttp, private val modelsDevUrl: String = "https://models.dev/api.json") {

    private val cache = ConcurrentHashMap<String, List<AiModelInfo>>()

    /** Throws a [TranslationException] when the service refuses and there is no hand-picked list to fall back on. */
    suspend fun models(config: TranslationConfig, refresh: Boolean = false): List<AiModelInfo> {
        val provider = config.provider
        val key = "${provider.id}|${config.endpoint}|${sha256(config.apiKey)}"
        if (!refresh) cache[key]?.let { return it }
        val curated = provider.curatedModels.map { it.info }
        val listed = try {
            fetch(config)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // Not remembered, so that the next look asks the service again.
            if (curated.isNotEmpty()) return curated
            throw error.toTranslationException()
        }
        val prices = provider.modelsDevId?.takeIf { listed.any { model -> model.inputUsdPerMTok == null } }?.let { prices(it) }.orEmpty()
        val rank = curated.withIndex().associate { (index, model) -> model.id to index }
        val models = listed
            .map { model ->
                val known = prices[model.id] ?: curated.firstOrNull { it.id == model.id }
                if (model.inputUsdPerMTok != null || known == null) model
                else model.copy(inputUsdPerMTok = known.inputUsdPerMTok, outputUsdPerMTok = known.outputUsdPerMTok)
            }
            .filter { it.id in rank || provider.editableEndpoint || !NOT_FOR_TEXT.containsMatchIn(it.id) }
            .distinctBy { it.id }
            .sortedWith(compareBy<AiModelInfo> { rank[it.id] ?: Int.MAX_VALUE }.thenByDescending { it.free }.thenBy { it.id })
        if (models.isNotEmpty()) cache[key] = models
        return models.ifEmpty { curated }
    }

    private suspend fun fetch(config: TranslationConfig): List<AiModelInfo> {
        val provider = config.provider
        if (config.apiKey.isBlank() && !provider.publicModelList && !provider.editableEndpoint) {
            throw TranslationException(TranslationFailure.MISSING_KEY, "No key")
        }
        val address = config.endpoint
            .replace(Regex("/(chat/completions|messages)$"), "/models")
            .replace(Regex("/models/[^/]+:generateContent$"), "/models")
        val url = TranslationHttp.checkedUrl(address).newBuilder().apply {
            if (provider.protocol == AiProtocol.ANTHROPIC) addQueryParameter("limit", "1000")
            if (provider.protocol == AiProtocol.GEMINI) addQueryParameter("pageSize", "1000")
        }.build()
        val request = Request.Builder().url(url).apply {
            val key = config.apiKey.trim()
            if (key.isNotEmpty()) when (provider.protocol) {
                AiProtocol.OPENAI -> headerOrFail("Authorization", "Bearer $key")
                AiProtocol.ANTHROPIC -> headerOrFail("x-api-key", key).header("anthropic-version", "2023-06-01")
                AiProtocol.GEMINI -> headerOrFail("x-goog-api-key", key)
            }
        }.build()
        val reply = http.send(request, maxBytes = MAX_LIST_BYTES)
        if (!reply.isSuccess) throw reply.toException(System.currentTimeMillis())
        val root = parseObject(reply.body) ?: throw TranslationException(TranslationFailure.INVALID_RESPONSE, "The model list is not JSON")
        return parse(root, provider.protocol)
    }

    /** Prices of one service. The file covers them all and is large, so the rest is skipped instead of being loaded. */
    private suspend fun prices(serviceId: String): Map<String, AiModelInfo> = try {
        val reply = http.send(Request.Builder().url(modelsDevUrl).build(), timeoutSeconds = 30, maxBytes = MAX_LIST_BYTES)
        var service: JsonObject? = null
        if (reply.isSuccess) JsonReader(StringReader(reply.body)).use { reader ->
            reader.beginObject()
            while (service == null && reader.hasNext()) {
                if (reader.nextName() == serviceId) service = JsonParser.parseReader(reader).asJsonObject else reader.skipValue()
            }
        }
        service?.obj("models")?.entrySet().orEmpty().mapNotNull { (id, value) ->
            val cost = value.takeIf { it.isJsonObject }?.asJsonObject?.obj("cost") ?: return@mapNotNull null
            id to AiModelInfo(id, inputUsdPerMTok = cost.text("input")?.toDoubleOrNull(), outputUsdPerMTok = cost.text("output")?.toDoubleOrNull())
        }.toMap()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyMap()
    }

    internal companion object {
        private const val MAX_LIST_BYTES = 16L * 1024 * 1024

        private val NOT_FOR_TEXT = Regex(
            "^~|deprecated|:batch|embed|realtime|audio|tts|whisper|transcri|image|safeguard|prompt-guard|moderation|ocr|imagen|veo|sora|dall-e",
            RegexOption.IGNORE_CASE,
        )

        fun parse(root: JsonObject, protocol: AiProtocol): List<AiModelInfo> = when (protocol) {
            AiProtocol.GEMINI -> root.array("models")?.objects().orEmpty()
                .filter { model -> model.array("supportedGenerationMethods")?.any { it.asString == "generateContent" } == true }
                .mapNotNull { model ->
                    val id = model.text("name")?.removePrefix("models/") ?: return@mapNotNull null
                    AiModelInfo(id, model.text("displayName") ?: id)
                }
            else -> root.array("data")?.objects().orEmpty()
                .filter { model ->
                    val output = model.obj("architecture")?.array("output_modalities")?.map { it.asString }
                    output == null || output == listOf("text")
                }
                .mapNotNull { model ->
                    val id = model.text("id") ?: return@mapNotNull null
                    val pricing = model.obj("pricing")
                    AiModelInfo(
                        id = id,
                        name = model.text("name") ?: model.text("display_name") ?: id,
                        inputUsdPerMTok = pricing?.text("prompt")?.toDoubleOrNull()?.times(1_000_000),
                        outputUsdPerMTok = pricing?.text("completion")?.toDoubleOrNull()?.times(1_000_000),
                        contextLength = model.text("context_length")?.toDoubleOrNull()?.toInt(),
                    )
                }
        }
    }
}
