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
    /** Who answered, or, when nobody did, who was asked first. */
    val providerId: String = "",
    /** Every service with a part in [lines]. More than one when the automatic choice had to finish what another began. */
    val contributors: List<String> = emptyList(),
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

    /** Services of the automatic choice that just failed, and until when the others go first. */
    private val resting = ConcurrentHashMap<String, Long>()

    /** A song, its prefetched successor and a comment may ask at once. More than two at a time looks like a robot. */
    private val slots = Semaphore(2)

    val currentConfig: TranslationConfig get() = config()

    /**
     * @param onService called with the service that is about to be asked, each time it is another one.
     * @param onPartial called with everything known so far each time more arrives.
     */
    suspend fun translate(
        texts: List<String>,
        target: String,
        kind: TranslationKind = TranslationKind.TEXT,
        ask: TranslationAsk = TranslationAsk.NORMAL,
        config: TranslationConfig = config(),
        onService: suspend (String) -> Unit = {},
        onPartial: suspend (Map<String, String>) -> Unit = {},
    ): TranslationOutcome = run(Work.TRANSLATE, texts, target, kind, ask, config, onService, onPartial)

    /** The texts that are not in Latin letters, in Latin letters. */
    suspend fun romanize(
        texts: List<String>,
        ask: TranslationAsk = TranslationAsk.NORMAL,
        config: TranslationConfig = config(),
        onPartial: suspend (Map<String, String>) -> Unit = {},
    ): TranslationOutcome = run(Work.ROMANIZE, texts.filterNot(::isLatin), "latin", TranslationKind.LYRICS, ask, config, {}, onPartial)

    /** The finished translation of exactly these texts, when there is one, without asking anybody. */
    suspend fun cached(texts: List<String>, target: String, kind: TranslationKind, config: TranslationConfig = config()): TranslationOutcome? =
        withContext(Dispatchers.IO) {
            val wanted = clean(texts)
            known(stepsOf(Work.TRANSLATE, kind, config), Work.TRANSLATE, wanted, target, kind)
                .takeIf { known -> wanted.isNotEmpty() && wanted.all { it in known.lines } }
        }

    /** The services to ask for this, in the user's order. */
    private fun stepsOf(work: Work, kind: TranslationKind, config: TranslationConfig): List<TranslationConfig> {
        val steps = config.services
        return when {
            // Google romanises for every service that is not AI: once is enough.
            work == Work.ROMANIZE -> steps.distinctBy { if (it.provider.isAi) it.providerId else TranslationProvider.GOOGLE }
            // The meaning is no replacement for the pronunciation, and it is all the others have.
            kind == TranslationKind.LYRICS && config.pronounces -> steps.filter { it.provider.isAi }
            else -> steps
        }
    }

    /** What the services answered before, the one the user prefers first. */
    private fun known(steps: List<TranslationConfig>, work: Work, wanted: List<String>, target: String, kind: TranslationKind): TranslationOutcome {
        val lines = mutableMapOf<String, String>()
        val contributors = mutableListOf<String>()
        for (step in steps) {
            val more = cache.get(keyOf(work, wanted, target, kind, step)).filterKeys { it !in lines }
            if (more.isEmpty()) continue
            lines += more
            contributors += step.providerId
        }
        return TranslationOutcome(lines, providerId = contributors.firstOrNull() ?: steps.first().providerId, contributors = contributors)
    }

    /**
     * Asks the services one after the other until every text has its translation. Each keeps its answers under its own
     * name, so a change of order or a service switched off never mixes up whose words they are.
     */
    private suspend fun run(
        work: Work,
        texts: List<String>,
        target: String,
        kind: TranslationKind,
        ask: TranslationAsk,
        config: TranslationConfig,
        onService: suspend (String) -> Unit,
        onPartial: suspend (Map<String, String>) -> Unit,
    ): TranslationOutcome = withContext(Dispatchers.IO) {
        val wanted = clean(texts)
        val steps = stepsOf(work, kind, config)
        val before = known(steps, work, wanted, target, kind)
        val lines = before.lines.toMutableMap()
        val contributors = if (ask == TranslationAsk.AGAIN) mutableListOf() else before.contributors.toMutableList()
        var missing = if (ask == TranslationAsk.AGAIN) wanted else wanted.filter { it !in lines }
        if (missing.isEmpty()) return@withContext before
        if (lines.isNotEmpty() && ask != TranslationAsk.AGAIN) onPartial(lines.toMap())

        val failures = mutableListOf<TranslationFailure>()
        // One that just failed goes last instead of making every song wait for it, but it is still there if the others fail.
        val (last, first) = steps.partition { isResting(work, target, it) }
        val order = first + last
        for (step in order) {
            onService(step.providerId)
            val outcome = runOne(work, wanted, missing, target, kind, ask, step, retry = step == order.last()) { partial ->
                // Its older answers to lines another service already did stay out of the way.
                missing.forEach { line -> partial[line]?.let { lines[line] = it } }
                onPartial(lines.toMap())
            }
            val answered = missing.filter { it in outcome.lines }
            if (answered.isNotEmpty()) {
                answered.forEach { lines[it] = outcome.lines.getValue(it) }
                contributors += step.providerId
                missing = missing - answered.toSet()
            }
            rest(work, target, step, outcome.failure)
            if (missing.isEmpty()) break
            outcome.failure?.let { failures += it }
        }
        TranslationOutcome(
            lines,
            failure = when {
                missing.isEmpty() || failures.isEmpty() -> null
                else -> failures.distinct().singleOrNull() ?: TranslationFailure.ALL_FAILED
            },
            providerId = contributors.firstOrNull() ?: steps.first().providerId,
            contributors = contributors.distinct(),
        )
    }

    private fun isResting(work: Work, target: String, step: TranslationConfig): Boolean {
        val key = limitKey(work, step)
        return listOfNotNull(limits[key]?.untilMs, resting[key], resting["$key|$target"]).any { now() < it }
    }

    private fun rest(work: Work, target: String, step: TranslationConfig, failure: TranslationFailure?) {
        val key = limitKey(work, step)
        when (failure) {
            null -> resting.remove(key)
            // Said how long to wait, see [limits].
            TranslationFailure.RATE_LIMIT, TranslationFailure.DAILY_LIMIT -> Unit
            // About this text, not about the service.
            TranslationFailure.INVALID_RESPONSE, TranslationFailure.INCOMPLETE_RESPONSE -> Unit
            // It can still do the other languages.
            TranslationFailure.LANGUAGE_UNSUPPORTED -> resting["$key|$target"] = now() + UNSUPPORTED_REST_MS
            else -> resting[key] = now() + DEFAULT_WAIT_MS
        }
    }

    /**
     * Asks one service.
     *
     * @param all the whole text, which names the place in the cache, so that a song is one entry whoever did which part.
     * @param wanted the part of it to ask for. What it knew before is only given back when it was not asked to do
     *   it [TranslationAsk.AGAIN], so that an old answer never passes for a new one.
     */
    private suspend fun runOne(
        work: Work,
        all: List<String>,
        wanted: List<String>,
        target: String,
        kind: TranslationKind,
        ask: TranslationAsk,
        config: TranslationConfig,
        retry: Boolean,
        onPartial: suspend (Map<String, String>) -> Unit,
    ): TranslationOutcome {
        fun outcome(lines: Map<String, String>, failure: TranslationFailure? = null) = TranslationOutcome(lines, failure, config.providerId)
        val key = keyOf(work, all, target, kind, config)
        val lock = running.getOrPut(key) { Mutex() }
        return try {
            // Asked for twice at once, such as by the prefetch and the song itself: the second waits and finds it done.
            lock.withLock {
                val known = if (ask == TranslationAsk.AGAIN) mutableMapOf() else cache.get(key).toMutableMap()
                val missing = wanted.filter { it !in known }
                if (missing.isEmpty()) return@withLock outcome(known)

                val limitKey = limitKey(work, config)
                limits[limitKey]?.let { limit ->
                    if (ask == TranslationAsk.NORMAL && now() < limit.untilMs) return@withLock outcome(known, limit.failure)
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
                            Work.TRANSLATE -> client.translate(missing, target, kind, config, retry, onBatch)
                            Work.ROMANIZE -> client.romanize(missing, config, retry, onBatch)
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
                outcome(known, failure)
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
        const val UNSUPPORTED_REST_MS = 60 * 60_000L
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

    /** Sends one short line with these settings, to tell the user whether they work. */
    suspend fun test(target: String, config: TranslationConfig = TranslationSettings.config.value): TranslationOutcome {
        val sample = if (TranslationLanguages.matches(target, "en")) "Bonjour tout le monde" else "Hello everyone"
        return engine.translate(listOf(sample), target, TranslationKind.TEXT, TranslationAsk.AGAIN, config)
    }

    fun clearCache() = cache.clear()
}
