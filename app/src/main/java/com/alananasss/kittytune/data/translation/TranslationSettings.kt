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
    /**
     * With the automatic choice: every service to ask, best first, this one included. Empty when the user picked one
     * service, and then no other is ever asked.
     */
    val route: List<TranslationConfig> = emptyList(),
) {
    val provider: TranslationProvider get() = TranslationProvider.find(providerId)

    val effectiveModel: String get() = model.ifBlank { provider.defaultModel }

    val isReady: Boolean
        get() = provider.canTranslate(apiKey, model) && (!provider.editableEndpoint || endpoint.isNotBlank())

    val isAutomatic: Boolean get() = route.isNotEmpty()

    /** Every service that may be asked, in order. */
    val services: List<TranslationConfig> get() = route.ifEmpty { listOf(this) }

    /** Lyrics are written as they sound. Only AI can, so the setting means nothing without one. */
    val pronounces: Boolean get() = style == TranslationStyle.PRONUNCIATION && services.any { it.provider.isAi }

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

/** One service in the list of the automatic choice. */
data class TranslationStep(val config: TranslationConfig, val enabled: Boolean) {
    val provider: TranslationProvider get() = config.provider

    /** Whether it is really asked: one without its key or address is passed over. */
    val isUsed: Boolean get() = enabled && config.isReady
}

/**
 * The one place the translation settings live. Everything that translates reads [config] when it starts, and whatever
 * shows a translation follows it, so a change reaches every screen at once.
 */
object TranslationSettings {
    private const val PROVIDER = "translation_provider"
    private const val AUTOMATIC = "translation_smart"
    private const val ORDER = "translation_smart_order"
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

    private val stepsState by lazy { MutableStateFlow(loadSteps()) }

    val config: StateFlow<TranslationConfig> get() = state.asStateFlow()

    /** The list of the automatic choice, with what is switched off or not ready. Apart from [config], which only changes when what is asked does. */
    val steps: StateFlow<List<TranslationStep>> get() = stepsState.asStateFlow()

    /** Reads the stored settings again, after a backup replaced them. */
    fun reload() {
        stepsState.value = loadSteps()
        state.value = load()
    }

    fun selectProvider(provider: TranslationProvider) = save(PROVIDER, provider.id)

    fun setAutomatic(automatic: Boolean) {
        // Written down when it is first turned on, so that the list stays put when another key or service comes along.
        if (automatic && TranslationPlatform.read(ORDER) == null) TranslationPlatform.write(ORDER, encode(loadSteps()))
        save(AUTOMATIC, automatic.toString())
    }

    /** Saves the list in the order given. */
    fun setSteps(steps: List<TranslationStep>) = save(ORDER, encode(steps))

    fun setStepEnabled(providerId: String, enabled: Boolean) =
        setSteps(steps.value.map { if (it.provider.id == providerId) it.copy(enabled = enabled) else it })

    /** Last: a service just added has not shown yet that it is better than the others. */
    fun addStep(provider: TranslationProvider) = setSteps(steps.value.filterNot { it.provider == provider } + TranslationStep(configOf(provider), true))

    fun removeStep(providerId: String) = setSteps(steps.value.filterNot { it.provider.id == providerId })

    fun resetSteps() = save(ORDER, encode(recommendedSteps()))

    /** The settings of one service, whether or not it is the one in use. */
    fun configOf(provider: TranslationProvider): TranslationConfig = loadOne(provider)

    /** Kept per service, so going back to one finds its key and model again. */
    fun setApiKey(providerId: String, key: String) {
        TranslationPlatform.writeSecret(KEY + providerId, key.trim().takeIf { it.isNotEmpty() })
        reload()
    }

    fun setModel(providerId: String, model: String) = save(MODEL + providerId, model.trim().takeIf { it.isNotEmpty() })
    fun setEndpoint(providerId: String, url: String) = save(ENDPOINT + providerId, url.trim().takeIf { it.isNotEmpty() })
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
        if (TranslationPlatform.read(AUTOMATIC) == "true") {
            val steps = loadSteps()
            // Keys are not in a backup, so a restored list can be without one ready service. It is still not for the app
            // to send texts to a service that was switched off: the first of the list says what it is missing.
            val route = steps.filter { it.isUsed }.ifEmpty { steps.filter { it.enabled }.take(1) }.map { it.config }
            route.firstOrNull()?.let { return it.copy(route = route) }
        }
        return loadOne(selectedProvider())
    }

    private fun selectedProvider() = TranslationProvider.find(TranslationPlatform.read(PROVIDER))

    private fun loadSteps(): List<TranslationStep> =
        decodeTranslationOrder(TranslationPlatform.read(ORDER)).map { (id, enabled) -> TranslationStep(loadOne(TranslationProvider.find(id)), enabled) }
            .ifEmpty { recommendedSteps() }

    /** The service the user set up themselves, then the free ones, the best translations first. Nothing that could cost money by surprise. */
    private fun recommendedSteps(): List<TranslationStep> {
        val own = listOf(selectedProvider(), TranslationProvider.find(TranslationProvider.DEEPL)).filter { it.takesKey }
            .map { loadOne(it) }.filter { it.isReady }
        val free = listOf(TranslationProvider.DEEPL_FREE, TranslationProvider.GOOGLE, TranslationProvider.MICROSOFT, TranslationProvider.YANDEX)
            .map { loadOne(TranslationProvider.find(it)) }
        return (own + free).distinctBy { it.providerId }.map { TranslationStep(it, enabled = true) }
    }

    private fun encode(steps: List<TranslationStep>) = encodeTranslationOrder(steps.map { it.provider.id to it.enabled })

    private fun loadOne(provider: TranslationProvider): TranslationConfig {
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

/** "DeepLKeyless,Google,-Yandex": best first, a minus before what is switched off. */
internal fun encodeTranslationOrder(steps: List<Pair<String, Boolean>>): String =
    steps.joinToString(",") { (id, enabled) -> if (enabled) id else "-$id" }

/** Services this version does not have, from the backup of another one, are left out. */
internal fun decodeTranslationOrder(order: String?): List<Pair<String, Boolean>> =
    order.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        .map { it.removePrefix("-") to !it.startsWith("-") }
        .filter { (id, _) -> TranslationProvider.all.any { it.id == id } }
        .distinctBy { it.first }

internal fun sha256(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
