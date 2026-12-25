package com.alananasss.kittytune.util

import com.alananasss.kittytune.data.translation.TranslationAsk
import com.alananasss.kittytune.data.translation.TranslationEngine
import com.alananasss.kittytune.data.translation.TranslationFailure
import com.alananasss.kittytune.data.translation.TranslationKind
import com.alananasss.kittytune.data.translation.Translator
import com.alananasss.kittytune.ui.player.lyrics.LyricsUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Translation of lyrics that touches only what the reader cannot already read (round 3 of the tester's list, 19).
 *
 * The old way sent every line to the translator, so a Russian reader got Russian lines "translated" into Russian and
 * a line with one English word turned into a rewritten sentence. Here each line is one of three things:
 *
 *  - **in the reader's language**: left alone, nothing is shown under it;
 *  - **a foreign sentence**: translated whole, by its meaning, and shown under it;
 *  - **the reader's language with a few foreign words in it**: only those words are glossed, `word — meaning`.
 *
 * The desktop and Android copies are the same file: the same reader should see the same translations in both.
 */
object SmartTranslation {

    /** How a line stands against the reader's language. */
    enum class Kind { NATIVE, FOREIGN, MIXED }

    enum class Mode {
        WHAT_IS_NEEDED,

        /** Every line whole, for the listener who asked: telling languages apart is a guess, and this is the way past it. */
        EVERYTHING,

        /** Nothing is asked of the service, only what it already answered is shown. */
        KNOWN_ONLY,
    }

    /**
     * @property lines what to show under each line, keyed by its trimmed text; lines that are the reader's own are absent.
     * @property wanted how many lines need a translation, [missing] of which have none.
     */
    data class Result(
        val lines: Map<String, String>,
        val wanted: Int,
        val missing: Int,
        val fromSource: Int = 0,
        val failure: TranslationFailure? = null,
        /** Who translated [lines], or, before it is finished, who is at it. Empty when nobody had to. */
        val services: List<String> = emptyList(),
    )

    /**
     * @param known whole-sentence translations already at hand (the lyrics provider's own), preferred over the machine's.
     * @param onPartial called as batches arrive.
     */
    suspend fun forLines(
        lines: List<String>,
        readerLanguage: String,
        known: Map<String, String> = emptyMap(),
        mode: Mode = Mode.WHAT_IS_NEEDED,
        ask: TranslationAsk = TranslationAsk.NORMAL,
        engine: TranslationEngine = Translator.engine,
        onPartial: suspend (Result) -> Unit = {},
    ): Result = withContext(Dispatchers.Default) {
        val texts = lines.map { it.trim() }.filter { text -> text.any { it.isLetter() } }.distinct()
        if (texts.isEmpty()) return@withContext Result(emptyMap(), 0, 0)

        // All of it was translated on demand before: that is what the listener wanted to see for this song.
        val everything = if (mode == Mode.EVERYTHING) null else engine.cached(texts, readerLanguage, TranslationKind.LYRICS)

        // The song as a whole decides the lines that cannot be placed alone: "yeah" is no language, but in a Spanish song
        // it is not the reader's either way, and in a Russian one it is a foreign word in Russian.
        val songIsForeign = foreign(texts.joinToString(". "), readerLanguage, wholeSong = true)
        val kinds = texts.associateWith { if (mode == Mode.EVERYTHING || everything != null) Kind.FOREIGN else classify(it, readerLanguage, songIsForeign) }
        val whole = kinds.filterValues { it == Kind.FOREIGN }.keys.toList()
        val wordsOf = kinds.filterValues { it == Kind.MIXED }.keys.associateWith { WordGloss.foreignWords(it, readerLanguage) }
        val fromSource = whole.mapNotNull { line -> known[line]?.trim()?.takeIf { it.isNotBlank() }?.let { line to it } }.toMap()
        val toTranslate = whole.filter { it !in fromSource }
        val words = wordsOf.values.flatten().distinctBy { it.lowercase() }

        var services = everything?.contributors.orEmpty()
        fun resultOf(translated: Map<String, String>, meanings: Map<String, String>, failure: TranslationFailure? = null): Result {
            val shown = mutableMapOf<String, String>()
            // A translation that is the line again says nothing, so it is not shown.
            (fromSource + translated).forEach { (line, translation) ->
                if (translation.isNotBlank() && !LyricsUtils.isDuplicateTranslation(line, translation)) shown[line] = translation.trim()
            }
            val meaningOf = meanings.mapKeys { it.key.lowercase() }
            for ((line, foreignWords) in wordsOf) {
                val pairs = foreignWords.mapNotNull { word ->
                    val meaning = meaningOf[word.lowercase()]?.trim().orEmpty()
                    if (meaning.isBlank() || meaning.equals(word, ignoreCase = true)) null else word to meaning
                }
                if (pairs.isNotEmpty()) shown[line] = pairs.joinToString("   ·   ") { (word, meaning) -> "$word — $meaning" }
            }
            val missing = toTranslate.count { it !in translated } +
                wordsOf.values.count { line -> line.any { it.lowercase() !in meaningOf } }
            return Result(shown, whole.size + wordsOf.size, missing, fromSource.size, failure, services)
        }

        var translated = everything?.lines?.filterKeys { it !in fromSource }.orEmpty()
        var meanings = emptyMap<String, String>()
        if (fromSource.isNotEmpty() || translated.isNotEmpty()) onPartial(resultOf(translated, meanings))
        var failure: TranslationFailure? = null

        if (mode == Mode.KNOWN_ONLY) {
            if (everything == null) engine.cached(toTranslate, readerLanguage, TranslationKind.LYRICS)?.let {
                translated = it.lines
                services = it.contributors
            }
            engine.cached(words, readerLanguage, TranslationKind.TEXT)?.let {
                meanings = it.lines
                services = (services + it.contributors).distinct()
            }
        } else {
            val done = mutableListOf<String>().apply { addAll(services) }
            val onService: suspend (String) -> Unit = {
                services = listOf(it)
                onPartial(resultOf(translated, meanings))
            }
            if (everything == null && toTranslate.isNotEmpty()) {
                val outcome = engine.translate(toTranslate, readerLanguage, TranslationKind.LYRICS, ask, onService = onService) {
                    translated = it
                    onPartial(resultOf(translated, meanings))
                }
                translated = outcome.lines
                failure = outcome.failure
                done += outcome.contributors
            }
            // The service just said no: asking it for the words as well would only be refused again.
            if (words.isNotEmpty() && failure == null) {
                val outcome = engine.translate(words, readerLanguage, TranslationKind.TEXT, ask, onService = onService)
                meanings = outcome.lines
                failure = outcome.failure
                done += outcome.contributors
            }
            services = done.distinct()
        }
        resultOf(translated, meanings, failure)
    }

    /** Which of the three a line is. Public so the choice can be tested without a network. */
    fun classify(line: String, reader: String, songIsForeign: Boolean): Kind = when {
        // In a foreign song the reader's words are the guests, so the sentence is what needs translating.
        !songIsForeign && WordGloss.isMixed(line, reader) -> Kind.MIXED
        foreign(line, reader, wholeSong = false) -> Kind.FOREIGN
        // Not clearly the reader's, in a song that is not: the detector leaving a line out is no reason to skip it.
        songIsForeign && line.any { it.isLetter() } && !SongLanguage.isClearly(line, reader) -> Kind.FOREIGN
        else -> Kind.NATIVE
    }

    /** [translations] if they are in [reader]'s language: some sources only have one, whatever the reader speaks. */
    fun inLanguage(translations: Map<String, String>, reader: String): Map<String, String> {
        if (translations.isEmpty()) return translations
        return if (foreign(translations.values.joinToString(". "), reader, wholeSong = true)) emptyMap() else translations
    }

    private fun foreign(text: String, reader: String, wholeSong: Boolean): Boolean = runCatching {
        if (wholeSong) SongLanguage.isForeignSong(text, reader) else LanguageDetection.needsTranslation(text, reader)
    }.getOrDefault(false)
}
