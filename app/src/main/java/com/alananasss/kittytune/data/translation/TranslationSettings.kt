package com.alananasss.kittytune.data.translation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest

/** How lyrics are rendered. Services that are not AI only know [MEANING]. */
enum class TranslationStyle { MEANING, PRONUNCIATION }

enum class TranslationTrigger { AUTOMATIC, MANUAL }

enum class Formality(val deepL: String?) {
    DEFAULT(null),
    MORE("prefer_more"),
    LESS("prefer_less");

    /** The mobile oneshot request calls the same choices formal and informal. */
    val deepLKeyless: String?
        get() = when (this) {
            DEFAULT -> null
            MORE -> "formal"
            LESS -> "informal"
        }
}

/** Everything a request depends on, read in one go so a key can never travel with another service's address. */
data class TranslationConfig(
    val providerId: String = TranslationProvider.GOOGLE,
    val apiKey: String = "",
    val endpoint: String = "",
    val model: String = "",
    val style: TranslationStyle = TranslationStyle.MEANING,
    val prompt: String = "",
    val formality: Formality = Formality.DEFAULT,
    val trigger: TranslationTrigger = TranslationTrigger.AUTOMATIC,
    /** Show the translation that came with the lyrics, when there is one in the right language. */
    val preferSource: Boolean = true,
) {
    val provider: TranslationProvider get() = TranslationProvider.find(providerId)

    val effectiveModel: String get() = model.ifBlank { provider.defaultModel }

    val isReady: Boolean
        get() = provider.canTranslate(apiKey, model) && (!provider.editableEndpoint || endpoint.isNotBlank())

    /** What changes the words of a translation. Two configurations with the same one share their cached results. */
    fun fingerprint(kind: TranslationKind): String = when {
        providerId == TranslationProvider.DEEPL || providerId == TranslationProvider.DEEPL_FREE -> "$providerId|$formality"
        !provider.isAi -> providerId
        else -> listOf(
            providerId,
            endpoint,
            effectiveModel,
            if (kind == TranslationKind.LYRICS) style else TranslationStyle.MEANING,
            sha256(prompt.trim()),
        ).joinToString("|")
    }

    /** Without the key: this ends up in logs. */
    override fun toString(): String = "TranslationConfig($providerId, model=$effectiveModel, ready=$isReady)"
}

/**
 * The one place the translation settings live. Everything that translates reads [config] when it starts, and whatever
 * shows a translation follows it, so a change reaches every screen at once.
 */
object TranslationSettings {
    private const val PROVIDER = "translation_provider"
    private const val STYLE = "translation_style"
    private const val PROMPT = "translation_prompt"
    private const val FORMALITY = "translation_formality"
    private const val TRIGGER = "translation_trigger"
    private const val PREFER_SOURCE = "translation_prefer_source"
    private const val MODEL = "translation_model_"
    private const val ENDPOINT = "translation_endpoint_"
    private const val KEY = "key_"
    private const val SIGN_IN = "openrouter_sign_in"

    private val state by lazy { MutableStateFlow(load()) }

    val config: StateFlow<TranslationConfig> get() = state.asStateFlow()

    /** Reads the stored settings again, after a backup replaced them. */
    fun reload() {
        state.value = load()
    }

    fun selectProvider(provider: TranslationProvider) = save(PROVIDER, provider.id)

    /** Kept per service, so going back to one finds its key and model again. */
    fun setApiKey(key: String) {
        TranslationPlatform.writeSecret(KEY + state.value.providerId, key.trim().takeIf { it.isNotEmpty() })
        reload()
    }

    fun setModel(model: String) = save(MODEL + state.value.providerId, model.trim().takeIf { it.isNotEmpty() })
    fun setEndpoint(url: String) = save(ENDPOINT + state.value.providerId, url.trim().takeIf { it.isNotEmpty() })
    fun setStyle(style: TranslationStyle) = save(STYLE, style.name)
    fun setPrompt(prompt: String) = save(PROMPT, prompt.trim().takeIf { it.isNotEmpty() })
    fun setFormality(formality: Formality) = save(FORMALITY, formality.name)
    fun setTrigger(trigger: TranslationTrigger) = save(TRIGGER, trigger.name)
    fun setPreferSource(prefer: Boolean) = save(PREFER_SOURCE, prefer.toString())

    /** A sign-in that is waiting for its code, kept so that leaving the app for the browser does not lose it. */
    internal var pendingSignIn: String?
        get() = TranslationPlatform.readSecret(SIGN_IN)
        set(value) = TranslationPlatform.writeSecret(SIGN_IN, value)

    private fun save(key: String, value: String?) {
        TranslationPlatform.write(key, value)
        reload()
    }

    private fun load(): TranslationConfig {
        val provider = TranslationProvider.find(TranslationPlatform.read(PROVIDER))
        return TranslationConfig(
            providerId = provider.id,
            apiKey = if (provider.takesKey) TranslationPlatform.readSecret(KEY + provider.id).orEmpty() else "",
            // Only the services meant for it take an address from the settings, so a restored backup cannot send a key elsewhere.
            endpoint = if (provider.editableEndpoint) TranslationPlatform.read(ENDPOINT + provider.id).orEmpty() else provider.endpoint,
            model = TranslationPlatform.read(MODEL + provider.id).orEmpty(),
            style = enumOr(TranslationPlatform.read(STYLE), TranslationStyle.MEANING),
            prompt = TranslationPlatform.read(PROMPT).orEmpty(),
            formality = enumOr(TranslationPlatform.read(FORMALITY), Formality.DEFAULT),
            trigger = enumOr(TranslationPlatform.read(TRIGGER), TranslationTrigger.AUTOMATIC),
            preferSource = TranslationPlatform.read(PREFER_SOURCE)?.toBooleanStrictOrNull() ?: true,
        )
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default
}

internal fun sha256(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
