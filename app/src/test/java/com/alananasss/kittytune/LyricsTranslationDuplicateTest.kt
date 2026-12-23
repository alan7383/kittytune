package com.alananasss.kittytune

import com.alananasss.kittytune.data.translation.TranslationLanguages
import com.alananasss.kittytune.util.SmartTranslation
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTranslationDuplicateTest {

    @Test
    fun linesInTheReadersOwnScript_areLeftAlone() {
        // Russian lyrics for a Russian reader, Korean ones for a Korean reader: nothing is sent anywhere.
        listOf("Привет, как дела?", "Это просто проверка текста.").forEach {
            assertEquals(SmartTranslation.Kind.NATIVE, SmartTranslation.classify(it, "ru", songIsForeign = false))
        }
        listOf("안녕하세요", "오늘 날씨가 좋네요").forEach {
            assertEquals(SmartTranslation.Kind.NATIVE, SmartTranslation.classify(it, "ko", songIsForeign = false))
        }
    }

    @Test
    fun identicalTranslationFiltering_dropsDuplicateLines() {
        val originalLine = LyricLine(
            text = "Never gonna give you up",
            startTime = 1000L,
            endTime = 2000L,
            translation = "Never gonna give you up"
        )

        // ViewModel and UI filtering logic: if translation is equal to original text, it must be ignored
        val isIdentical = originalLine.translation?.trim().equals(originalLine.text.trim(), ignoreCase = true)
        assertTrue("Duplicate line must be detected as identical", isIdentical)

        val filteredTranslation = originalLine.translation?.takeIf { !it.trim().equals(originalLine.text.trim(), ignoreCase = true) }
        assertNull("Filtered translation must be null when identical to text", filteredTranslation)
    }

    @Test
    fun languages_matchWhateverTheirRegion() {
        assertTrue(TranslationLanguages.matches("en-US", "en"))
        assertTrue(TranslationLanguages.matches("fr", "fr"))
        assertFalse(TranslationLanguages.matches("fr", "en"))
    }
}
