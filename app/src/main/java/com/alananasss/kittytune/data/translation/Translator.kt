package com.alananasss.kittytune.data.translation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** What came back: the lines that have a translation, keyed by their trimmed text, and what stopped the others. */
data class TranslationOutcome(
    val lines: Map<String, String>,
    val failure: TranslationFailure? = null,
    val providerId: String = "",
) {
    val provider: TranslationProvider get() = TranslationProvider.find(providerId)
}

/** How hard to try. */
enum class TranslationAsk {
    /** On the app's own initiative: what is known is used, and a service that said to wait is left alone. */
    NORMAL,

    /** The user pressed retry: only what is missing is asked for, whatever the service said before. */
    RETRY,

    /** The user wants it done again: everything is asked for afresh. */
    AGAIN,
}

/**
 * Everything KittyTune translates goes through here: lyrics, comments, the words glossed under them, and the
 * romanisation of lyrics. It picks the service from the settings, answers from the cache when it can, and says why when
 * it cannot. Nothing else in the app may call a translation service, which is what makes changing the service change
 * every translation.
 */
class TranslationEngine internal constructor(
    private val client: TranslationClient,
    private val cache: TranslationCache,
    private val config: () -> TranslationConfig,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private enum class Work { TRANSLATE, ROMANIZE }

    private class Limit(val untilMs: Long, val failure: TranslationFailure)

    private val limits = ConcurrentHashMap<String, Limit>()
    private val running = ConcurrentHashMap<String, Mutex>()

    /** A song, its prefetched successor and a comment may ask at once. More than two at a time looks like a robot. */
    private val slots = Semaphore(2)

    val currentConfig: TranslationConfig get() = config()

    /** @param onPartial called with everything known so far each time more arrives. */
    suspend fun translate(
        texts: List<String>,
        target: String,
        kind: TranslationKind = TranslationKind.TEXT,
        ask: TranslationAsk = TranslationAsk.NORMAL,
        config: TranslationConfig = config(),
        onPartial: suspend (Map<String, String>) -> Unit = {},
    ): TranslationOutcome = run(Work.TRANSLATE, texts, target, kind, ask, config, onPartial)

    /** The texts that are not in Latin letters, in Latin letters. */
    suspend fun romanize(
        texts: List<String>,
        ask: TranslationAsk = TranslationAsk.NORMAL,
        config: TranslationConfig = config(),
        onPartial: suspend (Map<String, String>) -> Unit = {},
    ): TranslationOutcome = run(Work.ROMANIZE, texts.filterNot(::isLatin), "latin", TranslationKind.LYRICS, ask, config, onPartial)

    /** The finished translation of exactly these texts, when there is one, without asking anybody. */
    suspend fun cached(texts: List<String>, target: String, kind: TranslationKind, config: TranslationConfig = config()): Map<String, String>? =
        withContext(Dispatchers.IO) {
            val wanted = clean(texts)
            cache.get(keyOf(Work.TRANSLATE, wanted, target, kind, config)).takeIf { known -> wanted.isNotEmpty() && wanted.all { it in known } }
        }

    private suspend fun run(
        work: Work,
        texts: List<String>,
        target: String,
        kind: TranslationKind,
        ask: TranslationAsk,
        config: TranslationConfig,
        onPartial: suspend (Map<String, String>) -> Unit,
    ): TranslationOutcome = withContext(Dispatchers.IO) {
        val wanted = clean(texts)
        if (wanted.isEmpty()) return@withContext TranslationOutcome(emptyMap(), providerId = config.providerId)
        val key = keyOf(work, wanted, target, kind, config)
        val lock = running.getOrPut(key) { Mutex() }
        try {
            // Asked for twice at once, such as by the prefetch and the song itself: the second waits and finds it done.
            lock.withLock {
                val known = cache.get(key).toMutableMap()
                val missing = if (ask == TranslationAsk.AGAIN) wanted else wanted.filter { it !in known }
                if (missing.isEmpty()) return@withLock TranslationOutcome(known, providerId = config.providerId)
                if (known.isNotEmpty() && ask != TranslationAsk.AGAIN) onPartial(known.toMap())

                val limitKey = limitKey(work, config)
                limits[limitKey]?.let { limit ->
                    if (ask == TranslationAsk.NORMAL && now() < limit.untilMs) return@withLock TranslationOutcome(known, limit.failure, config.providerId)
                }
                val failure = try {
                    slots.withPermit {
                        val onBatch: suspend (Map<String, String>) -> Unit = { batch ->
                            // Written as it comes, so what arrived is kept whatever happens to the rest.
                            cache.add(key, batch)
                            known += batch
                            onPartial(known.toMap())
                        }
                        when (work) {
                            Work.TRANSLATE -> client.translate(missing, target, kind, config, onBatch)
                            Work.ROMANIZE -> client.romanize(missing, config, onBatch)
                        }
                    }
                    limits.remove(limitKey)
                    null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    val reason = error.toTranslationException()
                    println("Translation with ${config.providerId} failed: ${reason.failure} (${reason.message})")
                    if (reason.failure.isLimit) {
                        limits[limitKey] = Limit(reason.retryAtMs ?: (now() + DEFAULT_WAIT_MS), reason.failure)
                    }
                    reason.failure
                }
                TranslationOutcome(known, failure, config.providerId)
            }
        } finally {
            if (!lock.isLocked) running.remove(key, lock)
        }
    }

    private fun clean(texts: List<String>) = texts.map { it.trim() }.filter { text -> text.any { it.isLetter() } }.distinct()

    private fun keyOf(work: Work, texts: List<String>, target: String, kind: TranslationKind, config: TranslationConfig): String {
        // Romanising is Google's for every service that is not AI, so they share what it answered.
        val who = if (work == Work.ROMANIZE && !config.provider.isAi) TranslationProvider.GOOGLE else config.fingerprint(kind)
        val language = target.replace('_', '-').lowercase()
        return listOf(FORMAT, work, who, language, sha256(texts.joinToString("\u0000"))).joinToString("|")
    }

    /** A limit belongs to the account, or to the connection: a new key or another service starts afresh. */
    private fun limitKey(work: Work, config: TranslationConfig): String =
        if (!config.provider.isAi && work == Work.ROMANIZE) TranslationProvider.GOOGLE
        else if (config.providerId == TranslationProvider.GOOGLE) TranslationProvider.GOOGLE
        else "${config.providerId}|${config.endpoint}|${sha256(config.apiKey)}"

    private fun isLatin(text: String): Boolean =
        text.all { !it.isLetter() || Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN }

    private companion object {
        /** Raise it when results made by older rules should be made again. */
        const val FORMAT = 1
        const val DEFAULT_WAIT_MS = 2 * 60_000L
    }
}

/** The app's own [TranslationEngine], on the settings the user chose. */
object Translator {
    private val http = TranslationHttp { TranslationPlatform.httpClient() }
    private val cache = TranslationCache { TranslationPlatform.cacheDir }

    val engine = TranslationEngine(TranslationClient(http), cache, { TranslationSettings.config.value })

    /** What an AI service is told unless the user wrote instructions of their own. */
    const val DEFAULT_PROMPT = AiTranslationClient.DEFAULT_PROMPT

    internal val models = AiModelCatalog(http)
    internal val openRouter = OpenRouterSignIn(http)

    suspend fun translate(texts: List<String>, target: String, kind: TranslationKind = TranslationKind.TEXT, ask: TranslationAsk = TranslationAsk.NORMAL) =
        engine.translate(texts, target, kind, ask)

    /** Sends one short line with the settings as they are, to tell the user whether they work. */
    suspend fun test(target: String): TranslationOutcome {
        val sample = if (TranslationLanguages.matches(target, "en")) "Bonjour tout le monde" else "Hello everyone"
        return engine.translate(listOf(sample), target, TranslationKind.TEXT, TranslationAsk.AGAIN)
    }

    fun clearCache() = cache.clear()
}
