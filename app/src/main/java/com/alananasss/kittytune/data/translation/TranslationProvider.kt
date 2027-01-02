package com.alananasss.kittytune.data.translation

// The provider list and its rules follow the Metrolist project (C) 2026, GPL-3.0 (AiProviderPresets.kt).
// The desktop and Android copies of this package are the same files, TranslationPlatform.kt aside: keep them in step.

/** The request format an AI service speaks. */
enum class AiProtocol { OPENAI, ANTHROPIC, GEMINI }

enum class ProviderGroup { SERVICE, GATEWAY, DIRECT, CUSTOM }

data class AiModelInfo(
    val id: String,
    val name: String = id,
    val inputUsdPerMTok: Double? = null,
    val outputUsdPerMTok: Double? = null,
    val contextLength: Int? = null,
) {
    val free: Boolean get() = inputUsdPerMTok == 0.0 && outputUsdPerMTok == 0.0
}

/** A model picked by hand, best first, with what it accepts in a request. */
data class CuratedAiModel(
    val info: AiModelInfo,
    val structuredOutput: Boolean,
    val temperature: Boolean,
    /** Lowest effort the model accepts, "off" when the service has a separate switch, null when nothing can be set. */
    val reasoningEffort: String?,
)

data class TranslationProvider(
    val id: String,
    /** The brand, shown as it is in every language. */
    val label: String,
    val group: ProviderGroup,
    val protocol: AiProtocol = AiProtocol.OPENAI,
    val endpoint: String = "",
    val modelsDevId: String? = null,
    val editableEndpoint: Boolean = false,
    val publicModelList: Boolean = false,
    /** Serves Claude models in Anthropic's format and the others in OpenAI's. */
    val mixedProtocols: Boolean = false,
    /** Its free models work without an account. */
    val keyless: Boolean = false,
    /** Where the user gets a key. */
    val keyUrl: String? = null,
) {
    val isAi: Boolean get() = group != ProviderGroup.SERVICE
    val supportsSignIn: Boolean get() = id == OPENROUTER
    val takesKey: Boolean get() = isAi || id == DEEPL

    val curatedModels: List<CuratedAiModel> get() = aiCuratedModels[id].orEmpty()
    val defaultModel: String get() = curatedModels.firstOrNull()?.info?.id.orEmpty()

    fun curatedModel(modelId: String): CuratedAiModel? = curatedModels.firstOrNull { it.info.id == modelId }

    fun isFreeModel(modelId: String): Boolean = modelId.endsWith(":free") || curatedModel(modelId)?.info?.free == true

    /** Whether a request can go out at all with this key and model. */
    fun canTranslate(apiKey: String, model: String): Boolean = when {
        !takesKey || apiKey.isNotBlank() -> true
        group == ProviderGroup.CUSTOM -> true // A server at home, such as Ollama, often asks for no key.
        else -> keyless && isFreeModel(model.ifBlank { defaultModel })
    }

    companion object {
        const val GOOGLE = "Google"
        const val DEEPL = "DeepL"
        const val DEEPL_FREE = "DeepLKeyless"
        const val YANDEX = "Yandex"
        const val MICROSOFT = "Microsoft"
        const val OPENROUTER = "OpenRouter"

        private const val GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"

        val all: List<TranslationProvider> = listOf(
            TranslationProvider(GOOGLE, "Google Translate", ProviderGroup.SERVICE),
            TranslationProvider(DEEPL_FREE, "DeepL (no key)", ProviderGroup.SERVICE),
            TranslationProvider(YANDEX, "Yandex", ProviderGroup.SERVICE),
            TranslationProvider(MICROSOFT, "Microsoft", ProviderGroup.SERVICE),
            TranslationProvider(DEEPL, "DeepL API", ProviderGroup.SERVICE, keyUrl = "https://www.deepl.com/your-account/keys"),
            TranslationProvider(
                "Kilo", "Kilo", ProviderGroup.GATEWAY, endpoint = "https://ai-gateway.kilo.ai/api/v1/chat/completions",
                publicModelList = true, keyless = true, keyUrl = "https://app.kilo.ai/profile",
            ),
            TranslationProvider(
                OPENROUTER, "OpenRouter", ProviderGroup.GATEWAY, endpoint = "https://openrouter.ai/api/v1/chat/completions",
                modelsDevId = "openrouter", publicModelList = true, keyUrl = "https://openrouter.ai/settings/keys",
            ),
            TranslationProvider(
                "OpenCodeZen", "OpenCode Zen", ProviderGroup.GATEWAY, endpoint = "https://opencode.ai/zen/v1/chat/completions",
                modelsDevId = "opencode", publicModelList = true, mixedProtocols = true, keyUrl = "https://opencode.ai/auth",
            ),
            TranslationProvider(
                "OpenCodeGo", "OpenCode Go", ProviderGroup.GATEWAY, endpoint = "https://opencode.ai/zen/go/v1/chat/completions",
                modelsDevId = "opencode-go", publicModelList = true, mixedProtocols = true, keyUrl = "https://opencode.ai/auth",
            ),
            TranslationProvider(
                "Groq", "Groq", ProviderGroup.GATEWAY, endpoint = "https://api.groq.com/openai/v1/chat/completions",
                modelsDevId = "groq", keyUrl = "https://console.groq.com/keys",
            ),
            TranslationProvider(
                "AIAPINetwork", "AI API (aiapi.network)", ProviderGroup.GATEWAY, endpoint = "https://api.aiapi.network/v1/chat/completions",
                keyUrl = "https://aiapi.network/keys",
            ),
            TranslationProvider(
                "OpenAI", "OpenAI", ProviderGroup.DIRECT, endpoint = "https://api.openai.com/v1/chat/completions",
                modelsDevId = "openai", keyUrl = "https://platform.openai.com/api-keys",
            ),
            TranslationProvider(
                "Anthropic", "Anthropic (Claude)", ProviderGroup.DIRECT, AiProtocol.ANTHROPIC, "https://api.anthropic.com/v1/messages",
                modelsDevId = "anthropic", keyUrl = "https://platform.claude.com/settings/keys",
            ),
            TranslationProvider(
                "Gemini", "Google Gemini", ProviderGroup.DIRECT, AiProtocol.GEMINI, GEMINI_URL,
                modelsDevId = "google", keyUrl = "https://aistudio.google.com/apikey",
            ),
            TranslationProvider(
                "XAi", "xAI (Grok)", ProviderGroup.DIRECT, endpoint = "https://api.x.ai/v1/chat/completions",
                modelsDevId = "xai", keyUrl = "https://console.x.ai",
            ),
            TranslationProvider(
                "Mistral", "Mistral", ProviderGroup.DIRECT, endpoint = "https://api.mistral.ai/v1/chat/completions",
                modelsDevId = "mistral", keyUrl = "https://console.mistral.ai/api-keys",
            ),
            TranslationProvider(
                "Inception", "Inception", ProviderGroup.DIRECT, endpoint = "https://api.inceptionlabs.ai/v1/chat/completions",
                modelsDevId = "inception", publicModelList = true, keyUrl = "https://platform.inceptionlabs.ai",
            ),
            TranslationProvider(
                "DeepSeek", "DeepSeek", ProviderGroup.DIRECT, endpoint = "https://api.deepseek.com/v1/chat/completions",
                modelsDevId = "deepseek", keyUrl = "https://platform.deepseek.com/api_keys",
            ),
            TranslationProvider(
                "Perplexity", "Perplexity", ProviderGroup.DIRECT, endpoint = "https://api.perplexity.ai/chat/completions",
                modelsDevId = "perplexity", keyUrl = "https://www.perplexity.ai/account/api/keys",
            ),
            TranslationProvider("CustomOpenAI", "OpenAI API", ProviderGroup.CUSTOM, editableEndpoint = true),
            TranslationProvider("CustomAnthropic", "Anthropic API", ProviderGroup.CUSTOM, AiProtocol.ANTHROPIC, editableEndpoint = true),
            TranslationProvider("CustomGemini", "Gemini API", ProviderGroup.CUSTOM, AiProtocol.GEMINI, editableEndpoint = true),
        )

        val default: TranslationProvider get() = all.first()

        fun find(id: String?): TranslationProvider = all.firstOrNull { it.id == id } ?: default
    }
}
