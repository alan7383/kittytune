package com.alananasss.kittytune

import com.alananasss.kittytune.audio.ai.AiDetectionManager
import com.alananasss.kittytune.ui.profile.SettingsCategory
import com.alananasss.kittytune.ui.profile.SettingsSubPage
import com.alananasss.kittytune.ui.profile.rootGroups
import com.alananasss.kittytune.ui.profile.route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomixAndDevOptionsTest {

    @Test
    fun testDeveloperOptionsRegisteredUnderMisc() {
        // Developer options must exist in miscPages
        assertTrue(
            "MISC_DEVELOPER must be present in miscPages",
            SettingsSubPage.miscPages.contains(SettingsSubPage.MISC_DEVELOPER)
        )

        // Route must point to developer_options
        assertEquals(
            "developer_options",
            SettingsSubPage.MISC_DEVELOPER.route
        )

        // rootGroups must include MISC with developer_options entry
        val miscGroup = rootGroups().find { it.titleRes == SettingsCategory.MISC.titleRes }
        assertNotNull("Misc root group must exist", miscGroup)
        assertTrue(
            "Misc group must have entry for developer_options",
            miscGroup!!.rows.any { it.route == "developer_options" }
        )
    }

    @Test
    fun testAiDetectionClearCache() {
        // Pre-populate dummy cache entry
        val dummyResult = AiDetectionManager.Result(
            score = 0.88f,
            isAi = true,
            status = AiDetectionManager.Status.DONE
        )
        AiDetectionManager.trackVerdictCache[12345L] = dummyResult
        AiDetectionManager.trackScoreSamplesCache[12345L] = mutableListOf(0.85f, 0.90f)

        assertEquals(1, AiDetectionManager.trackVerdictCache.size)
        assertEquals(1, AiDetectionManager.trackScoreSamplesCache.size)

        // Execute clearCache
        AiDetectionManager.clearCache()

        assertEquals(0, AiDetectionManager.trackVerdictCache.size)
        assertEquals(0, AiDetectionManager.trackScoreSamplesCache.size)
        assertEquals(null, AiDetectionManager.result.value)
    }

    @Test
    fun testAllTranslationsAreCompleteAndClean() {
        val resDir = java.io.File("src/main/res").takeIf { it.exists() }
            ?: java.io.File("app/src/main/res")
        val baseFile = java.io.File(resDir, "values/strings.xml")
        assertTrue("Base strings.xml must exist", baseFile.exists())

        fun parseKeys(file: java.io.File): Pair<Set<String>, List<String>> {
            val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(file)
            val nodes = doc.getElementsByTagName("string")
            val keys = mutableSetOf<String>()
            val dups = mutableListOf<String>()
            for (i in 0 until nodes.length) {
                val elem = nodes.item(i) as org.w3c.dom.Element
                val name = elem.getAttribute("name")
                if (!keys.add(name)) {
                    dups.add(name)
                }
            }
            return keys to dups
        }

        val (baseKeys, baseDups) = parseKeys(baseFile)
        assertTrue("Base strings.xml must have 0 duplicate keys, found: $baseDups", baseDups.isEmpty())

        val locales = listOf("fr", "de", "hu", "ru", "vi", "tr", "pt-rBR")
        for (lang in locales) {
            val locFile = java.io.File(resDir, "values-$lang/strings.xml")
            assertTrue("values-$lang/strings.xml must exist", locFile.exists())
            val (locKeys, locDups) = parseKeys(locFile)
            assertTrue("values-$lang/strings.xml must have 0 duplicate keys, found: $locDups", locDups.isEmpty())

            val missing = baseKeys - locKeys
            val extra = locKeys - baseKeys
            assertTrue("values-$lang/strings.xml is missing keys: $missing", missing.isEmpty())
            assertTrue("values-$lang/strings.xml has orphan keys: $extra", extra.isEmpty())
        }
    }

    @Test
    fun testAllPluralsHaveFullParityFormsAndArguments() {
        val resDir = java.io.File("src/main/res").takeIf { it.exists() }
            ?: java.io.File("app/src/main/res")

        fun parsePlurals(file: java.io.File): Map<String, Map<String, String>> {
            val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(file)
            val nodes = doc.getElementsByTagName("plurals")
            val result = mutableMapOf<String, Map<String, String>>()
            for (i in 0 until nodes.length) {
                val elem = nodes.item(i) as org.w3c.dom.Element
                val name = elem.getAttribute("name")
                assertTrue("Duplicate <plurals> key $name in ${file.path}", !result.containsKey(name))
                val items = elem.getElementsByTagName("item")
                val forms = mutableMapOf<String, String>()
                for (j in 0 until items.length) {
                    val item = items.item(j) as org.w3c.dom.Element
                    val qty = item.getAttribute("quantity")
                    val text = item.textContent
                    assertTrue("Blank quantity in ${file.path}/$name", qty.isNotBlank())
                    assertTrue("Duplicate quantity '$qty' in ${file.path}/$name", !forms.containsKey(qty))
                    assertTrue("Blank text in ${file.path}/$name[$qty]", text.isNotBlank())
                    forms[qty] = text
                }
                result[name] = forms
            }
            return result
        }

        val argPattern = Regex("""(?<![0-9])%(?:(\d+)\$)?([-#+0,(<]*)(\d+)?(?:\.\d+)?([tT][a-zA-Z]|[a-zA-Z%])""")
        fun arguments(value: String): List<String> {
            var implicit = 0
            var previous = 0
            return argPattern.findAll(value).mapNotNull { match ->
                val kind = match.groupValues[4].lowercase()
                if (kind == "%" || kind == "n") return@mapNotNull null
                val slot = match.groupValues[1].toIntOrNull()
                    ?: if ("<" in match.groupValues[2]) previous else ++implicit
                previous = slot
                "$slot:$kind"
            }.sorted().toList()
        }

        val requiredForms = mapOf(
            "values" to setOf("one", "other"),
            "values-fr" to setOf("one", "other"),
            "values-de" to setOf("one", "other"),
            "values-pt-rBR" to setOf("one", "other"),
            "values-ru" to setOf("one", "few", "many", "other"),
            "values-hu" to setOf("other"),
            "values-tr" to setOf("other"),
            "values-vi" to setOf("other"),
        )

        val baseFile = java.io.File(resDir, "values/strings.xml")
        val basePlurals = parsePlurals(baseFile)
        assertTrue("Base strings.xml must define <plurals>", basePlurals.isNotEmpty())

        for ((folder, needed) in requiredForms) {
            val file = java.io.File(resDir, "$folder/strings.xml")
            assertTrue("$folder/strings.xml must exist", file.exists())
            val plurals = parsePlurals(file)
            assertEquals("Plurals keys mismatch in $folder", basePlurals.keys, plurals.keys)
            for ((key, baseForms) in basePlurals) {
                val baseArgs = arguments(baseForms.getValue("other"))
                val forms = plurals.getValue(key)
                val missingForms = needed - forms.keys
                assertTrue("$folder/$key is missing quantities: $missingForms", missingForms.isEmpty())
                for ((qty, text) in forms) {
                    assertEquals("Plural args mismatch in $folder/$key[$qty]", baseArgs, arguments(text))
                }
            }
        }

        val ruPlurals = parsePlurals(java.io.File(resDir, "values-ru/strings.xml"))
        assertEquals("%1\$d трек", ruPlurals.getValue("playlist_num_tracks").getValue("one"))
        assertEquals("%1\$d трека", ruPlurals.getValue("playlist_num_tracks").getValue("few"))
        assertEquals("%1\$d треков", ruPlurals.getValue("playlist_num_tracks").getValue("many"))
        assertEquals("%1\$d треков", ruPlurals.getValue("playlist_num_tracks").getValue("other"))
        assertTrue(ruPlurals.getValue("vk_import_done").getValue("one").contains("трека"))
        assertTrue(ruPlurals.getValue("vk_import_done").getValue("few").contains("треков"))
        assertTrue(ruPlurals.getValue("playlist_full_tracks_not_added").getValue("one").contains("%1\$d трек не добавлен"))
        assertTrue(ruPlurals.getValue("playlist_full_tracks_not_added").getValue("few").contains("%1\$d трека"))
        assertTrue(ruPlurals.getValue("playlist_full_tracks_not_added").getValue("many").contains("%1\$d треков"))

        val forbiddenTogether = listOf("playlist", "плейлист", "lista", "danh sách", "station", "станц")
        val forbiddenLiked = listOf("tracks", "titres", "трек", "titel", "faixas", "zenék", "parça", "bài hát")
        for (folder in requiredForms.keys) {
            val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(java.io.File(resDir, "$folder/strings.xml"))
            val nodes = doc.getElementsByTagName("string")
            val map = buildMap {
                for (i in 0 until nodes.length) {
                    val elem = nodes.item(i) as org.w3c.dom.Element
                    put(elem.getAttribute("name"), elem.textContent)
                }
            }
            val together = map.getValue("together_title")
            val liked = map.getValue("lib_liked_tracks")
            assertTrue("$folder together_title should not match stations", together != map["lib_stations"])
            for (bad in forbiddenTogether) {
                assertTrue("$folder together_title '$together' must not contain '$bad'", !together.contains(bad, ignoreCase = true))
            }
            for (bad in forbiddenLiked) {
                assertTrue("$folder lib_liked_tracks '$liked' must not contain '$bad'", !liked.contains(bad, ignoreCase = true))
            }
        }
    }
}
