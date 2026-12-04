package com.alananasss.kittytune

import android.content.ContextWrapper
import android.content.SharedPreferences
import com.alananasss.kittytune.data.local.InstrumentalIndicatorStyle
import com.alananasss.kittytune.data.local.LyricsAlignment
import com.alananasss.kittytune.data.local.LyricsFont
import com.alananasss.kittytune.data.local.LyricsSurfaceMode
import com.alananasss.kittytune.data.local.LyricsUiStyle
import com.alananasss.kittytune.data.local.PlayerPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.lang.reflect.Proxy

class LyricsPerModePreferencesTest {

    @get:Rule val temp = TemporaryFolder()

    private fun createPreferences(initialValues: Map<String, Any> = emptyMap()): PlayerPreferences {
        val values = initialValues.toMutableMap()
        val editor = Proxy.newProxyInstance(
            SharedPreferences.Editor::class.java.classLoader,
            arrayOf(SharedPreferences.Editor::class.java)
        ) { proxy, method, args ->
            when (method.name) {
                "putString" -> { values[args!![0] as String] = args[1]; proxy }
                "putBoolean" -> { values[args!![0] as String] = args[1]; proxy }
                "putInt" -> { values[args!![0] as String] = args[1]; proxy }
                "putFloat" -> { values[args!![0] as String] = args[1]; proxy }
                "putLong" -> { values[args!![0] as String] = args[1]; proxy }
                "remove" -> { values.remove(args!![0] as String); proxy }
                "apply", "commit" -> true
                else -> proxy
            }
        } as SharedPreferences.Editor

        val store = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java)
        ) { _, method, args ->
            when {
                method.name == "edit" -> editor
                method.name == "contains" -> values.containsKey(args!![0])
                method.name == "getAll" -> values.toMap()
                method.name.startsWith("get") -> values[args!![0]] ?: args[1]
                else -> null
            }
        } as SharedPreferences

        return PlayerPreferences(object : ContextWrapper(null) {
            override fun getSharedPreferences(name: String?, mode: Int) = store
            override fun getFilesDir() = temp.root
        })
    }

    @Test
    fun `ui style always resolves to enhanced`() {
        val prefs = createPreferences(
            mapOf(
                "lyrics_ui_style" to LyricsUiStyle.CLASSIC.name,
            )
        )
        assertEquals(LyricsUiStyle.ENHANCED, prefs.getLyricsUiStyle())

        prefs.setLyricsUiStyle(LyricsUiStyle.CLASSIC)
        assertEquals(LyricsUiStyle.ENHANCED, prefs.getLyricsUiStyle())
    }

    @Test
    fun `typography and layout preferences are isolated across central fullscreen and sidebar`() {
        val prefs = createPreferences()

        prefs.setLyricsFont(LyricsSurfaceMode.FULLSCREEN, LyricsFont.APP_DEFAULT)
        assertEquals(LyricsFont.APPLE, prefs.getLyricsFont(LyricsSurfaceMode.CENTRAL))
        assertEquals(LyricsFont.APP_DEFAULT, prefs.getLyricsFont(LyricsSurfaceMode.FULLSCREEN))
        assertEquals(LyricsFont.APPLE, prefs.getLyricsFont(LyricsSurfaceMode.SIDEBAR))

        prefs.setLyricsFont(LyricsSurfaceMode.SIDEBAR, LyricsFont.APP_DEFAULT)
        prefs.setLyricsFont(LyricsSurfaceMode.FULLSCREEN, LyricsFont.APPLE)
        assertEquals(LyricsFont.APPLE, prefs.getLyricsFont(LyricsSurfaceMode.CENTRAL))
        assertEquals(LyricsFont.APPLE, prefs.getLyricsFont(LyricsSurfaceMode.FULLSCREEN))
        assertEquals(LyricsFont.APP_DEFAULT, prefs.getLyricsFont(LyricsSurfaceMode.SIDEBAR))

        prefs.setLyricsAlignment(LyricsSurfaceMode.CENTRAL, LyricsAlignment.LEFT)
        prefs.setLyricsAlignment(LyricsSurfaceMode.FULLSCREEN, LyricsAlignment.RIGHT)
        assertEquals(LyricsAlignment.LEFT, prefs.getLyricsAlignment(LyricsSurfaceMode.CENTRAL))
        assertEquals(LyricsAlignment.RIGHT, prefs.getLyricsAlignment(LyricsSurfaceMode.FULLSCREEN))
        assertEquals(LyricsAlignment.CENTER, prefs.getLyricsAlignment(LyricsSurfaceMode.SIDEBAR))

        prefs.setLyricsFontSize(LyricsSurfaceMode.CENTRAL, 28f)
        prefs.setLyricsFontSize(LyricsSurfaceMode.FULLSCREEN, 48f)
        prefs.setLyricsFontSize(LyricsSurfaceMode.SIDEBAR, 20f)
        assertEquals(28f, prefs.getLyricsFontSize(LyricsSurfaceMode.CENTRAL), 0.001f)
        assertEquals(48f, prefs.getLyricsFontSize(LyricsSurfaceMode.FULLSCREEN), 0.001f)
        assertEquals(20f, prefs.getLyricsFontSize(LyricsSurfaceMode.SIDEBAR), 0.001f)

        prefs.setLyricsLineBlurEnabled(LyricsSurfaceMode.FULLSCREEN, false)
        assertTrue(prefs.getLyricsLineBlurEnabled(LyricsSurfaceMode.CENTRAL))
        assertFalse(prefs.getLyricsLineBlurEnabled(LyricsSurfaceMode.FULLSCREEN))
        assertTrue(prefs.getLyricsLineBlurEnabled(LyricsSurfaceMode.SIDEBAR))

        prefs.setLyricsLineSpacing(LyricsSurfaceMode.CENTRAL, 12f)
        prefs.setLyricsLineSpacing(LyricsSurfaceMode.FULLSCREEN, 24f)
        prefs.setLyricsLineSpacing(LyricsSurfaceMode.SIDEBAR, 8f)
        assertEquals(12f, prefs.getLyricsLineSpacing(LyricsSurfaceMode.CENTRAL), 0.001f)
        assertEquals(24f, prefs.getLyricsLineSpacing(LyricsSurfaceMode.FULLSCREEN), 0.001f)
        assertEquals(8f, prefs.getLyricsLineSpacing(LyricsSurfaceMode.SIDEBAR), 0.001f)

        prefs.setLyricsActiveScale(LyricsSurfaceMode.CENTRAL, 1.05f)
        prefs.setLyricsActiveScale(LyricsSurfaceMode.FULLSCREEN, 1.20f)
        prefs.setLyricsActiveScale(LyricsSurfaceMode.SIDEBAR, 1.10f)
        assertEquals(1.05f, prefs.getLyricsActiveScale(LyricsSurfaceMode.CENTRAL), 0.001f)
        assertEquals(1.20f, prefs.getLyricsActiveScale(LyricsSurfaceMode.FULLSCREEN), 0.001f)
        assertEquals(1.10f, prefs.getLyricsActiveScale(LyricsSurfaceMode.SIDEBAR), 0.001f)

        prefs.setLyricsHorizontalMargin(LyricsSurfaceMode.CENTRAL, 16f)
        prefs.setLyricsHorizontalMargin(LyricsSurfaceMode.FULLSCREEN, 48f)
        prefs.setLyricsHorizontalMargin(LyricsSurfaceMode.SIDEBAR, 8f)
        assertEquals(16f, prefs.getLyricsHorizontalMargin(LyricsSurfaceMode.CENTRAL), 0.001f)
        assertEquals(48f, prefs.getLyricsHorizontalMargin(LyricsSurfaceMode.FULLSCREEN), 0.001f)
        assertEquals(8f, prefs.getLyricsHorizontalMargin(LyricsSurfaceMode.SIDEBAR), 0.001f)

        prefs.setLyricsVerticalOffset(LyricsSurfaceMode.CENTRAL, 0.30f)
        prefs.setLyricsVerticalOffset(LyricsSurfaceMode.FULLSCREEN, 0.44f)
        assertEquals(0.30f, prefs.getLyricsVerticalOffset(LyricsSurfaceMode.CENTRAL), 0.001f)
        assertEquals(0.44f, prefs.getLyricsVerticalOffset(LyricsSurfaceMode.FULLSCREEN), 0.001f)
        assertEquals(0.36f, prefs.getLyricsVerticalOffset(LyricsSurfaceMode.SIDEBAR), 0.001f)
    }

    @Test
    fun `content and effect preferences are isolated across central fullscreen and sidebar`() {
        val prefs = createPreferences()

        prefs.setLyricsWordSyncEnabled(LyricsSurfaceMode.FULLSCREEN, false)
        assertTrue(prefs.getLyricsWordSyncEnabled(LyricsSurfaceMode.CENTRAL))
        assertFalse(prefs.getLyricsWordSyncEnabled(LyricsSurfaceMode.FULLSCREEN))
        assertTrue(prefs.getLyricsWordSyncEnabled(LyricsSurfaceMode.SIDEBAR))

        prefs.setLyricsAppleEffectEnabled(LyricsSurfaceMode.SIDEBAR, false)
        assertTrue(prefs.getLyricsAppleEffectEnabled(LyricsSurfaceMode.CENTRAL))
        assertTrue(prefs.getLyricsAppleEffectEnabled(LyricsSurfaceMode.FULLSCREEN))
        assertFalse(prefs.getLyricsAppleEffectEnabled(LyricsSurfaceMode.SIDEBAR))

        prefs.setLyricsDuetViewEnabled(LyricsSurfaceMode.FULLSCREEN, false)
        assertTrue(prefs.getLyricsDuetViewEnabled(LyricsSurfaceMode.CENTRAL))
        assertFalse(prefs.getLyricsDuetViewEnabled(LyricsSurfaceMode.FULLSCREEN))
        assertTrue(prefs.getLyricsDuetViewEnabled(LyricsSurfaceMode.SIDEBAR))

        prefs.setLyricsSplitBackingVocalsEnabled(LyricsSurfaceMode.CENTRAL, false)
        assertFalse(prefs.getLyricsSplitBackingVocalsEnabled(LyricsSurfaceMode.CENTRAL))
        assertTrue(prefs.getLyricsSplitBackingVocalsEnabled(LyricsSurfaceMode.FULLSCREEN))
        assertTrue(prefs.getLyricsSplitBackingVocalsEnabled(LyricsSurfaceMode.SIDEBAR))

        prefs.setLyricsRevealWordsEnabled(LyricsSurfaceMode.CENTRAL, true)
        prefs.setLyricsRevealWordsEnabled(LyricsSurfaceMode.FULLSCREEN, false)
        prefs.setLyricsRevealWordsEnabled(LyricsSurfaceMode.SIDEBAR, true)
        assertTrue(prefs.getLyricsRevealWordsEnabled(LyricsSurfaceMode.CENTRAL))
        assertFalse(prefs.getLyricsRevealWordsEnabled(LyricsSurfaceMode.FULLSCREEN))
        assertTrue(prefs.getLyricsRevealWordsEnabled(LyricsSurfaceMode.SIDEBAR))

        prefs.setLyricsSweepEnabled(LyricsSurfaceMode.FULLSCREEN, true)
        assertFalse(prefs.getLyricsSweepEnabled(LyricsSurfaceMode.CENTRAL))
        assertTrue(prefs.getLyricsSweepEnabled(LyricsSurfaceMode.FULLSCREEN))
        assertFalse(prefs.getLyricsSweepEnabled(LyricsSurfaceMode.SIDEBAR))

        prefs.setInstrumentalIndicatorStyle(LyricsSurfaceMode.CENTRAL, InstrumentalIndicatorStyle.CIRCLE)
        prefs.setInstrumentalIndicatorStyle(LyricsSurfaceMode.FULLSCREEN, InstrumentalIndicatorStyle.NOTE_WAVE)
        prefs.setInstrumentalIndicatorStyle(LyricsSurfaceMode.SIDEBAR, InstrumentalIndicatorStyle.OFF)
        assertEquals(InstrumentalIndicatorStyle.CIRCLE, prefs.getInstrumentalIndicatorStyle(LyricsSurfaceMode.CENTRAL))
        assertEquals(InstrumentalIndicatorStyle.NOTE_WAVE, prefs.getInstrumentalIndicatorStyle(LyricsSurfaceMode.FULLSCREEN))
        assertEquals(InstrumentalIndicatorStyle.OFF, prefs.getInstrumentalIndicatorStyle(LyricsSurfaceMode.SIDEBAR))

        prefs.setLyricsLrcBounceEnabled(LyricsSurfaceMode.CENTRAL, false)
        assertFalse(prefs.getLyricsLrcBounceEnabled(LyricsSurfaceMode.CENTRAL))
        assertTrue(prefs.getLyricsLrcBounceEnabled(LyricsSurfaceMode.FULLSCREEN))
        assertTrue(prefs.getLyricsLrcBounceEnabled(LyricsSurfaceMode.SIDEBAR))

        prefs.setLyricsBounceFactor(LyricsSurfaceMode.FULLSCREEN, 1.7f)
        assertEquals(1.0f, prefs.getLyricsBounceFactor(LyricsSurfaceMode.CENTRAL), 0.001f)
        assertEquals(1.7f, prefs.getLyricsBounceFactor(LyricsSurfaceMode.FULLSCREEN), 0.001f)
        assertEquals(1.0f, prefs.getLyricsBounceFactor(LyricsSurfaceMode.SIDEBAR), 0.001f)

        prefs.setLyricsGlowFactor(LyricsSurfaceMode.SIDEBAR, 0.4f)
        assertEquals(1.0f, prefs.getLyricsGlowFactor(LyricsSurfaceMode.CENTRAL), 0.001f)
        assertEquals(1.0f, prefs.getLyricsGlowFactor(LyricsSurfaceMode.FULLSCREEN), 0.001f)
        assertEquals(0.4f, prefs.getLyricsGlowFactor(LyricsSurfaceMode.SIDEBAR), 0.001f)

        prefs.setLyricsFillTransitionWidth(LyricsSurfaceMode.CENTRAL, 14f)
        assertEquals(14f, prefs.getLyricsFillTransitionWidth(LyricsSurfaceMode.CENTRAL), 0.001f)
        assertEquals(8.0f, prefs.getLyricsFillTransitionWidth(LyricsSurfaceMode.FULLSCREEN), 0.001f)
        assertEquals(8.0f, prefs.getLyricsFillTransitionWidth(LyricsSurfaceMode.SIDEBAR), 0.001f)

        prefs.setLyricsTranslationEnabled(LyricsSurfaceMode.FULLSCREEN, true)
        assertFalse(prefs.getLyricsTranslationEnabled(LyricsSurfaceMode.CENTRAL))
        assertTrue(prefs.getLyricsTranslationEnabled(LyricsSurfaceMode.FULLSCREEN))
        assertFalse(prefs.getLyricsTranslationEnabled(LyricsSurfaceMode.SIDEBAR))

        prefs.setLyricsRomanizationEnabled(LyricsSurfaceMode.SIDEBAR, true)
        assertFalse(prefs.getLyricsRomanizationEnabled(LyricsSurfaceMode.CENTRAL))
        assertFalse(prefs.getLyricsRomanizationEnabled(LyricsSurfaceMode.FULLSCREEN))
        assertTrue(prefs.getLyricsRomanizationEnabled(LyricsSurfaceMode.SIDEBAR))
    }
}
