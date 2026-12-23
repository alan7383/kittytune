package com.alananasss.kittytune.util

import java.util.Locale

/**
 * What language a song is in, as far as translating it goes. [LanguageDetection] answers for one comment, and errs on the
 * side of offering nothing; a whole song gives enough text to be sure without a detector for its language.
 *
 * The desktop and Android copies are the same file: the same reader should see the same translations in both.
 */
object SongLanguage {

    /**
     * The small words every sentence is made of. They are only counted as whole words, over a
     * whole song, where they are frequent enough to name the language and their absence is enough to rule one out.
     */
    private val FUNCTION_WORDS = mapOf(
        "en" to "the i you a an and to of in it is my me your we on that for be this with don't i'm all so but it's no not just like when what are do can if they her his she he up out was have got know now",
        "fr" to "le la les un une des du de et à a je tu il elle on nous vous ils est es suis que qui qui pas ne dans sur pour avec mon ma mes ton ta tes se me te ce c'est j'ai mais plus tout comme sans moi toi au aux y en si",
        "es" to "el la los las un una de del y a en que no me te se mi tu yo es por para con lo como más pero si cuando esta estoy eres soy todo ya le su sin quiero porque sé",
        "de" to "der die das ein eine einen und ich du er sie es wir ihr ist bin bist nicht mit auf für in zu den dem mich dich mir dir mein dein so wie wenn was war sind hab habe nur noch kein doch im am",
        "it" to "il lo la i gli le un una di e a che non mi ti si è sono sei con per in ma come più se quando io tu mio mia tuo tua nel della del ho hai ci lei lui questo cosa anche",
        "pt" to "o a os as um uma de do da e que não eu você me te se é em no na com por para meu minha seu sua mais mas como quando tá vou sou tem ela ele pra só",
        "nl" to "de het een en ik je jij hij ze we is niet van in op met voor dat die wat er maar mijn jouw als te naar ben zijn heb nog wel geen aan om me mij",
        "tr" to "bir ve bu ben sen o biz ne de da için gibi beni seni bana sana çok ama var yok mi mı daha her benim senin kadar değil şimdi hep diye artık olsun ki",
        "hu" to "a az és hogy nem én te ő mi egy van volt de is ha már csak meg ez mert vagy ki el le fel még mint engem téged minden most nincs kell majd rám neked nekem",
        "vi" to "anh em không là và có của một người đã cho yêu trong đi với những ta mà khi này đến như lòng còn mình về thôi nhau tình bao lại đời nào sẽ được vì",
        "pl" to "i w na nie to się z do że ja ty jest jak co mnie cię mi ci ale tak mam za po już tylko wiem dla od być gdy bo ten tej moje twoje jestem kiedy",
        "ro" to "și si nu eu tu în in la de pe că ca mai cu o un ce mă te e sunt ești am ai din dar când pentru tot fără sa să mea ta asta vreau",
        "sv" to "och jag du det är en ett att i på som för inte med den mig dig vi så av men har kan om när vill min din nu bara var ska allt här från",
        "id" to "yang aku kau dan di ku mu tak ini itu dengan untuk ada kita akan dari cinta hati tidak bisa jangan lagi saat bila hanya semua telah selalu kamu saja",
        "cs" to "a je se na to že já ty v s z jsem jsi mi mě tě ti co jak ale už tak ne když jen za do pro si být má by kde",
    ).mapValues { (_, words) -> words.split(' ').toSet() }

    /** From this many words on, a language that is there shows. */
    private const val ENOUGH_WORDS = 20
    private const val ENOUGH_WORDS_FOR_A_LINE = 3
    private val MENTION_OR_LINK = Regex("(@[\\w.\\-]+)|(https?://\\S+)|(\\bwww\\.\\S+)")

    /**
     * Whether a whole song is in another language than [reader]'s. More text than a comment, so it also catches the
     * languages [LanguageDetection.needsTranslation] has no keywords for, by how few of the reader's own small words there are.
     */
    fun isForeignSong(text: String, reader: String): Boolean {
        val code = reader.substringBefore('-').substringBefore('_').lowercase()
        val script = LanguageDetection.dominantScript(text) ?: return false
        if (script == Character.UnicodeScript.HAN) return when (code) {
            // The two share characters; only Japanese has kana among them.
            "ja" -> !hasKana(text)
            "zh", "yue" -> hasKana(text)
            else -> true
        }
        val locale = Locale.forLanguageTag(code)
        val readerScript = LanguageDetection.dominantScript(locale.getDisplayLanguage(locale))
        if (script != Character.UnicodeScript.LATIN || (readerScript != null && readerScript != script)) return LanguageDetection.needsTranslation(text, reader)

        val words = latinWords(text)
        if (words.size < ENOUGH_WORDS) return LanguageDetection.needsTranslation(text, reader)
        val shares = FUNCTION_WORDS.mapValues { (_, known) -> words.count { it in known }.toFloat() / words.size }
        val best = shares.maxByOrNull { it.value } ?: return false
        val own = shares[code] ?: return best.value >= 0.25f
        return best.key != code && best.value > own * 1.2f || own < 0.08f
    }

    /** Whether [line] is certainly in [reader]'s language, rather than merely not recognised as another. */
    fun isClearly(line: String, reader: String): Boolean {
        val code = reader.substringBefore('-').substringBefore('_').lowercase()
        val script = LanguageDetection.dominantScript(line) ?: return true
        if (script == Character.UnicodeScript.HAN) return code == "ja" && hasKana(line)
        val known = FUNCTION_WORDS[code] ?: return false
        if (script != Character.UnicodeScript.LATIN) return false
        val words = latinWords(line)
        val own = words.count { it in known }
        return words.size >= ENOUGH_WORDS_FOR_A_LINE && own * 3 >= words.size && FUNCTION_WORDS.none { (_, other) -> words.count { it in other } > own }
    }

    private fun latinWords(text: String): List<String> = text.replace(MENTION_OR_LINK, " ").replace('’', '\'').lowercase()
        .split(NOT_IN_A_WORD).map { it.trim('\'') }.filter { word -> word.any { it.isLetter() } }

    private val NOT_IN_A_WORD = Regex("[^\\p{L}\\p{Nd}']+")

    private fun hasKana(text: String): Boolean = text.any {
        val script = Character.UnicodeScript.of(it.code)
        script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA
    }
}
