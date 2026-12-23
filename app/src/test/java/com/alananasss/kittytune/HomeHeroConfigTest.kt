package com.alananasss.kittytune

import android.content.ContextWrapper
import android.content.SharedPreferences
import com.alananasss.kittytune.data.local.HomeFeedDensity
import com.alananasss.kittytune.data.local.HomeHeroAccent
import com.alananasss.kittytune.data.local.HomeHeroConfig
import com.alananasss.kittytune.data.local.HomeHeroShape
import com.alananasss.kittytune.data.local.HomeHeroShortcutStyle
import com.alananasss.kittytune.data.local.HomeHeroStyle
import com.alananasss.kittytune.data.local.HomeLayoutConfig
import com.alananasss.kittytune.data.local.HomeLayoutResolver
import com.alananasss.kittytune.data.local.HomeNewSectionsPlacement
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.local.canonicalHomeSectionKey
import com.alananasss.kittytune.ui.home.resolveFirstDayOfWeek
import com.alananasss.kittytune.ui.home.resolveGreetingLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.lang.reflect.Proxy

class HomeHeroConfigTest {

    @get:Rule val temp = TemporaryFolder()

    private fun createPreferences(initialValues: Map<String, Any> = emptyMap()): PlayerPreferences {
        val values = initialValues.toMutableMap()
        val editor = Proxy.newProxyInstance(
            SharedPreferences.Editor::class.java.classLoader,
            arrayOf(SharedPreferences.Editor::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "putString" -> { values[args!![0] as String] = args[1]; proxy }
                "putBoolean" -> { values[args!![0] as String] = args[1]; proxy }
                "putInt" -> { values[args!![0] as String] = args[1]; proxy }
                "remove" -> { values.remove(args!![0] as String); proxy }
                "apply", "commit" -> true
                else -> proxy
            }
        } as SharedPreferences.Editor

        val store = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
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
    fun `defaults use shapes style and preserve Android card shortcuts`() {
        val prefs = createPreferences()
        assertEquals(HomeHeroConfig.DEFAULT, prefs.getHomeHeroConfig())
        assertEquals(HomeHeroStyle.SHAPES, prefs.getHomeHeroConfig().style)
        assertEquals(HomeHeroShortcutStyle.CARDS, prefs.getHomeHeroConfig().shortcutStyle)
    }

    @Test
    fun `resolveFirstDayOfWeek follows the phone region over the app language`() {
        assertEquals(java.time.DayOfWeek.MONDAY, resolveFirstDayOfWeek(java.util.Locale.forLanguageTag("en"), java.util.Locale.FRANCE))
        assertEquals(java.time.DayOfWeek.SUNDAY, resolveFirstDayOfWeek(java.util.Locale.forLanguageTag("en"), java.util.Locale.US))
        assertEquals(java.time.DayOfWeek.SUNDAY, resolveFirstDayOfWeek(java.util.Locale.forLanguageTag("fr"), java.util.Locale.US))
        assertEquals(java.time.DayOfWeek.MONDAY, resolveFirstDayOfWeek(java.util.Locale.US, java.util.Locale.FRANCE))
        assertEquals(java.time.DayOfWeek.MONDAY, resolveFirstDayOfWeek(java.util.Locale.forLanguageTag("en"), java.util.Locale.forLanguageTag("en")))
    }

    @Test
    fun `config round trips and trims custom greeting`() {
        val prefs = createPreferences()
        val updated = HomeHeroConfig(
            style = HomeHeroStyle.SHAPES,
            avatarShape = HomeHeroShape.SUNNY,
            accent = HomeHeroAccent.SECONDARY,
            shortcutStyle = HomeHeroShortcutStyle.GROUPED,
            showAvatar = false,
            showDate = true,
            showClock = true,
            showGreeting = true,
            showWeekStrip = false,
            showOrnament = true,
            customGreeting = "  Late\nnight!  ",
        )
        prefs.setHomeHeroConfig(updated)
        val loaded = prefs.getHomeHeroConfig()
        assertEquals(HomeHeroStyle.SHAPES, loaded.style)
        assertEquals(HomeHeroShape.SUNNY, loaded.avatarShape)
        assertEquals(HomeHeroAccent.SECONDARY, loaded.accent)
        assertEquals(HomeHeroShortcutStyle.GROUPED, loaded.shortcutStyle)
        assertFalse(loaded.showAvatar)
        assertTrue(loaded.showClock)
        assertFalse(loaded.showWeekStrip)
        assertEquals("Late night!", loaded.customGreeting)
    }

    @Test
    fun `unknown values fall back to safe defaults`() {
        val prefs = createPreferences(
            mapOf(
                PlayerPreferences.KEY_HOME_HERO_STYLE to "INVALID",
                PlayerPreferences.KEY_HOME_HERO_AVATAR_SHAPE to "INVALID",
                PlayerPreferences.KEY_HOME_HERO_ACCENT to "INVALID",
                PlayerPreferences.KEY_HOME_HERO_SHORTCUT_STYLE to "INVALID",
            ),
        )
        assertEquals(HomeHeroConfig.DEFAULT, prefs.getHomeHeroConfig())
    }

    @Test
    fun `resolveGreetingLine formats custom and automatic greetings`() {
        assertEquals("Good morning,", resolveGreetingLine("", 9, "Good morning", "Good afternoon", "Good evening", true))
        assertEquals("Good evening", resolveGreetingLine("", 21, "Good morning", "Good afternoon", "Good evening", false))
        assertEquals("Salut,", resolveGreetingLine("Salut", 21, "m", "a", "e", true))
        assertEquals("Salut !", resolveGreetingLine("Salut !", 21, "m", "a", "e", true))
    }

    @Test
    fun `home layout config resolves dynamic keys and resets cleanly`() {
        assertEquals("sc:home-reposts", canonicalHomeSectionKey("soundcloud:sections:home-reposts", null, "Reposts"))
        assertEquals("sc:home-reposts", canonicalHomeSectionKey(null, "reposts_from_friends", "Reposts"))
        assertEquals("sc:all-you-no-algorithm", canonicalHomeSectionKey("soundcloud:sections:home-all-you-no-algorithm:99", null, "All you"))
        assertEquals("urn:soundcloud:sections:future", canonicalHomeSectionKey("soundcloud:sections:future:123", null, "Future"))

        val defaults = listOf("builtin:continue", "sc:hot-for-you", "urn:new", "sc:buzzing")
        val cfg = HomeLayoutConfig(
            order = listOf("sc:buzzing", "sc:hot-for-you", "builtin:continue"),
            newSectionsPlacement = HomeNewSectionsPlacement.DEFAULT_SPOT,
        )
        assertEquals(
            listOf("sc:buzzing", "sc:hot-for-you", "urn:new", "builtin:continue"),
            HomeLayoutResolver.resolveOrder(defaults, { it }, { it.startsWith("sc:") || it.startsWith("urn:") }, cfg),
        )

        val prefs = createPreferences()
        prefs.setHomeHeroConfig(HomeHeroConfig(style = HomeHeroStyle.BENTO))
        prefs.setHomeLayoutConfig(
            HomeLayoutConfig(
                order = listOf("sc:buzzing", "builtin:continue"),
                hidden = setOf("sc:home-reposts"),
                knownLabels = mapOf("sc:home-reposts" to "Reposts"),
                density = HomeFeedDensity.COMPACT,
                showSubtitles = false,
                showSectionBadges = false,
                showSoundCloudShelves = false,
            ),
        )
        prefs.setShowHomeMyWave(true)
        prefs.setShowHomeCharts(true)

        val loaded = prefs.getHomeLayoutConfig()
        assertEquals(HomeFeedDensity.COMPACT, loaded.density)
        assertEquals(setOf("sc:home-reposts"), loaded.hidden)
        assertFalse(loaded.showSoundCloudShelves)

        prefs.resetHomeCustomization()
        assertEquals(HomeHeroConfig.DEFAULT, prefs.getHomeHeroConfig())
        assertEquals(HomeLayoutConfig.DEFAULT, prefs.getHomeLayoutConfig())
        assertFalse(prefs.getShowHomeMyWave())
        assertFalse(prefs.getShowHomeCharts())
    }

    @Test
    fun `charts resets legacy enabled state once and allows explicit opt in afterwards`() {
        val prefs = createPreferences(mapOf(PlayerPreferences.KEY_SHOW_HOME_CHARTS to true))
        assertFalse(prefs.getShowHomeCharts())

        prefs.setShowHomeCharts(true)
        assertTrue(prefs.getShowHomeCharts())
    }
}
