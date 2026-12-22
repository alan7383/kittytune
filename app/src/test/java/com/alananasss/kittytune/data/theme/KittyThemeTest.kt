package com.alananasss.kittytune.data.theme

import androidx.compose.ui.graphics.Color
import com.alananasss.kittytune.data.local.AppThemeMode
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.theme.ColorSlot
import com.alananasss.kittytune.data.theme.KittyTheme
import com.alananasss.kittytune.data.theme.ThemeColors
import com.alananasss.kittytune.data.theme.ThemePackage
import com.alananasss.kittytune.data.theme.ThemePalettes
import com.alananasss.kittytune.data.theme.ThemeStore
import com.alananasss.kittytune.data.theme.Wallpapers
import com.alananasss.kittytune.ui.theme.legiblePanelAlpha
import com.alananasss.kittytune.ui.theme.previewScheme
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertNull
import org.junit.Test

class KittyThemeTest {
    private fun <T : Any> assertNotNull(value: T?): T = value ?: throw AssertionError("was null")
    private fun assertTrue(ok: Boolean, message: String = "") = org.junit.Assert.assertTrue(message, ok)
    private fun assertEquals(expected: Any?, actual: Any?) = org.junit.Assert.assertEquals(expected, actual)

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    @Test fun `a theme survives being written and read back`() {
        val theme = KittyTheme(
            name = "Neko", mode = AppThemeMode.DARK, pureBlack = true, seed = 0xFF88C0D0.toInt(), palette = "nord", spec = "SPEC_2021",
            darkSlots = mapOf(ColorSlot.ACCENT to Color(0xFFFF00AA)), lightSlots = mapOf(ColorSlot.TEXT to Color(0xFF101010)),
            wallpaper = KittyTheme.WallpaperLook(10, 20, 60), font = "flex", layout = mapOf("player_bar_style" to "FLOATING"),
            corners = 20, gap = 12,
        )
        val back = assertNotNull(ThemePackage.decode(ThemePackage(theme, byteArrayOf(1, 2, 3)).encode()))
        assertEquals(theme, back.theme)
        assertNotNull(back.wallpaper)
    }

    @Test fun `a hostile theme file can only set what a theme may set`() {
        val json = """{"format":"kittytheme","name":"x\u0000y","seed":"javascript","corners":1,
            "shape":{"corners":9999,"gap":-4},"wallpaper":{"blur":-5,"dim":500,"panels":0},"colors":{"dark":{"accent":"red","text":"#12345"}},
            "layout":{"discord_token":"A","player_bar_style":"../../x","full_player_theme":"SONORA"}}"""
        val pack = assertNotNull(ThemePackage.decode(zip("../../evil.txt" to "x".toByteArray(), "theme.json" to json.toByteArray())))
        assertEquals("xy", pack.theme.name)
        assertEquals(mapOf("full_player_theme" to "SONORA"), pack.theme.layout)
        assertTrue(pack.theme.darkSlots.isEmpty())
        assertEquals(KittyTheme.MAX_CORNERS, pack.theme.corners)
        assertEquals(KittyTheme.MIN_GAP, pack.theme.gap)
        assertNull("no image in the file, so no wallpaper", pack.theme.wallpaper)
        assertNull(ThemePackage.decode("not a zip".toByteArray()))
        assertNull(ThemePackage.decode(zip("theme.json" to ByteArray(70_000) { ' '.code.toByte() })))
    }

    @Test fun `a dotfile palette can be imported`() {
        val json = """{"primary":"#88c0d0","surface_container_low":"#2e3440","surface_container":"#3b4252","on_surface":"#eceff4"}"""
        val theme = assertNotNull(ThemePackage.decodeAny(json.toByteArray(), "my_nord.json")).theme
        assertEquals("My nord", theme.name)
        assertEquals(AppThemeMode.DARK, theme.mode)
        assertEquals(Color(0xFF88C0D0), theme.darkSlots[ColorSlot.ACCENT])
        assertEquals(0xFF88C0D0.toInt(), theme.seed)
    }

    @Test fun `text is readable in every palette and with any colour chosen`() {
        for (palette in ThemePalettes.all) for (dark in listOf(true, false)) {
            val s = previewScheme(dark, false, 0, "TonalSpot", palette.id, emptyMap())
            for (ground in listOf(s.surfaceContainerLowest, s.surfaceContainerLow, s.surfaceContainer, s.surfaceContainerHighest)) {
                assertTrue(ThemeColors.contrast(s.onSurface, ground) >= 4.4f, "${palette.id} dark=$dark")
            }
            assertTrue(ThemeColors.contrast(s.onPrimary, s.primary) >= 4.4f, "${palette.id} primary dark=$dark")
        }
        val clash = previewScheme(
            true, false, 0, "TonalSpot", null,
            mapOf(ColorSlot.PANEL to Color.White, ColorSlot.BACKGROUND to Color.White, ColorSlot.CARD to Color.White, ColorSlot.TEXT to Color.White),
        )
        assertTrue(ThemeColors.contrast(clash.onSurface, clash.surfaceContainerLow) >= 4.4f)
    }

    @Test fun `pages get more opaque when the image would swallow the text`() {
        val scheme = previewScheme(true, false, 0xFF1565C0.toInt(), "TonalSpot", null, emptyMap())
        assertTrue(legiblePanelAlpha(scheme, listOf(Color.White), 0f, 0.2f) > 0.4f)
        assertEquals(0.2f, legiblePanelAlpha(scheme, listOf(Color.Black), 0f, 0.2f))
    }

    @Test fun `blurring spreads a colour without changing a plain image`() {
        val plain = IntArray(20 * 10) { 0xFF336699.toInt() }
        assertTrue(plain.contentEquals(Wallpapers.boxBlur(plain, 20, 10, 3)))
        val half = IntArray(20 * 10) { if (it % 20 < 10) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val row = Wallpapers.boxBlur(half, 20, 10, 2).take(20).map { it and 0xFF }
        assertEquals(0, row.first())
        assertEquals(255, row.last())
        assertEquals(row.sorted(), row)
        assertTrue(row[9] in 60..127 && row[10] in 128..200, row.toString())
    }

    /** What the desktop app writes, with things only it has: they must not stop the rest from being read. */
    @Test fun `a theme from the desktop app opens here`() {
        val json = """{"format":"kittytheme","version":1,"name":"Bureau","mode":"dark","amoled":false,"seed":"#88C0D0","style":"TonalSpot","spec":"SPEC_2025",
            "palette":"nord","colors":{"dark":{"accent":"#FF00AA"},"light":{}},"font":"flex","shape":{"corners":20,"gap":12},
            "layout":{"windows_title_bar_style":"CUSTOM_MATERIAL","mini_player_style":"ELONGATED"},"something_new":[1,2]}"""
        val theme = assertNotNull(ThemePackage.decode(zip("theme.json" to json.toByteArray()))).theme
        assertEquals("nord", theme.palette)
        assertEquals(Color(0xFFFF00AA), theme.darkSlots[ColorSlot.ACCENT])
        assertEquals(20, theme.corners)
    }
}
