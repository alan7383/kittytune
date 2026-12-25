package com.alananasss.kittytune.data.translation

import com.alananasss.kittytune.util.SmartTranslation

/** Where the translation of the lyrics on screen stands. Shown to the user, who otherwise only sees text appear or not. */
data class LyricsTranslationStatus(
    val stage: Stage = Stage.OFF,
    val providerId: String = TranslationProvider.GOOGLE,
    /** Lines that needed a translation and got one, of all that needed one. */
    val done: Int = 0,
    val wanted: Int = 0,
    val failure: TranslationFailure? = null,
    /** Lines whose translation came with the lyrics instead of from the service. */
    val fromSource: Int = 0,
    /** Who really translated, with the automatic choice: not always the first of the list, and not always only one. */
    val services: List<String> = emptyList(),
) {
    enum class Stage {
        OFF,

        /** Set to translate by hand, and nobody has asked yet. */
        WAITING,
        WORKING,
        DONE,

        /** Every line is already in the reader's language. */
        NOTHING,

        /** Some lines are missing, see [failure]. */
        PARTIAL,
        FAILED,
    }

    val serviceLabel: String get() = services.ifEmpty { listOf(providerId) }.joinToString(" + ") { TranslationProvider.find(it).label }

    /** Everything on screen came with the lyrics, so the service had no part in it. */
    val allFromSource: Boolean get() = stage == Stage.DONE && fromSource > 0 && fromSource == wanted

    /** What pressing the button should do: finish what is missing, or redo what is there. */
    val nextAsk: TranslationAsk
        get() = when (stage) {
            Stage.DONE, Stage.NOTHING -> TranslationAsk.AGAIN
            else -> TranslationAsk.RETRY
        }
}

/** The lyrics to translate and what is already known about them. */
class LyricsToTranslate(
    val lines: List<String>,
    /** Translations that came with the lyrics, by line. */
    val source: Map<String, String> = emptyMap(),
    /** The listener's own lyrics: their translation is right by definition, whatever language it looks like. */
    val sourceIsOwn: Boolean = false,
    /** More of them, from where the lyrics came from. Only called when they are wanted. */
    val moreFromSource: suspend () -> Map<String, String> = { emptyMap() },
)

/** Translates one song's lyrics and reports as it goes. The same for every place lyrics come from. */
object LyricsTranslation {

    /**
     * @param ask null when the app decides by itself, else what the user asked for.
     * @param onUpdate what to show under each line, by its trimmed text, and how far it got. The last call is the result.
     */
    suspend fun run(
        lyrics: LyricsToTranslate,
        target: String,
        ask: TranslationAsk? = null,
        engine: TranslationEngine = Translator.engine,
        onUpdate: suspend (Map<String, String>, LyricsTranslationStatus) -> Unit,
    ) {
        val config = engine.currentConfig
        val status = LyricsTranslationStatus(LyricsTranslationStatus.Stage.WORKING, config.providerId)
        onUpdate(emptyMap(), status)

        // "Again" is about the service's own answer, and a pronunciation is something no source carries.
        val wantsSource = config.preferSource && ask != TranslationAsk.AGAIN &&
            !config.pronounces
        val known = when {
            !wantsSource -> emptyMap()
            lyrics.sourceIsOwn -> lyrics.source
            else -> SmartTranslation.inLanguage(lyrics.source + lyrics.moreFromSource(), target)
        }

        val mode = when {
            ask == TranslationAsk.AGAIN -> SmartTranslation.Mode.EVERYTHING
            ask == null && config.trigger == TranslationTrigger.MANUAL -> SmartTranslation.Mode.KNOWN_ONLY
            else -> SmartTranslation.Mode.WHAT_IS_NEEDED
        }
        fun statusOf(result: SmartTranslation.Result, finished: Boolean): LyricsTranslationStatus {
            val done = result.wanted - result.missing
            val stage = when {
                !finished -> LyricsTranslationStatus.Stage.WORKING
                result.wanted == 0 -> LyricsTranslationStatus.Stage.NOTHING
                result.missing == 0 -> LyricsTranslationStatus.Stage.DONE
                mode == SmartTranslation.Mode.KNOWN_ONLY -> LyricsTranslationStatus.Stage.WAITING
                done == 0 -> LyricsTranslationStatus.Stage.FAILED
                else -> LyricsTranslationStatus.Stage.PARTIAL
            }
            // Refused while redoing a finished song: the old translation is still there, and the user still wants to know.
            val failure = result.failure ?: TranslationFailure.INCOMPLETE_RESPONSE.takeIf {
                stage == LyricsTranslationStatus.Stage.FAILED || stage == LyricsTranslationStatus.Stage.PARTIAL
            }
            return status.copy(stage = stage, done = done, wanted = result.wanted, failure = failure, fromSource = result.fromSource, services = result.services)
        }

        val result = SmartTranslation.forLines(lyrics.lines, target, known, mode, ask ?: TranslationAsk.NORMAL, engine) { partial ->
            onUpdate(partial.lines, statusOf(partial, finished = false))
        }
        onUpdate(result.lines, statusOf(result, finished = true))
    }
}
