package com.alananasss.kittytune.data.theme

import com.alananasss.kittytune.data.local.AppThemeMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * A whole look: colours, wallpaper, font and layout.
 *
 * Only data, never code, which is what makes a theme from a stranger safe to open. The same file is meant for the
 * desktop and the Android app: a field one of them does not know is ignored, never an error.
 */
data class KittyTheme(
    val name: String,
    val mode: AppThemeMode = AppThemeMode.SYSTEM,
    val pureBlack: Boolean = false,
    val seed: Int = DEFAULT_SEED,
    val style: String = "TonalSpot",
    /** Which generation of Material's colour algorithm turns [seed] into a scheme; the two differ a lot. */
    val spec: String = DEFAULT_SPEC,
    val palette: String? = null,
    val darkSlots: SlotColors = emptyMap(),
    val lightSlots: SlotColors = emptyMap(),
    val wallpaper: WallpaperLook? = null,
    val font: String? = null,
    /** Values of [LAYOUT_KEYS], by preference key. */
    val layout: Map<String, String> = emptyMap(),
    /** Roundness of the app's panels and the gap between them, in dp. */
    val corners: Int = DEFAULT_CORNERS,
    val gap: Int = DEFAULT_GAP,
) {
    data class WallpaperLook(val blur: Int, val dim: Int, val panels: Int)

    fun slots(isDark: Boolean): SlotColors = if (isDark) darkSlots else lightSlots

    fun toJson(): JsonObject = buildJsonObject {
        put("format", JsonPrimitive(FORMAT))
        put("version", JsonPrimitive(VERSION))
        put("name", JsonPrimitive(name))
        put("mode", JsonPrimitive(mode.name.lowercase()))
        put("amoled", JsonPrimitive(pureBlack))
        put("seed", JsonPrimitive("#%06X".format(seed and 0xFFFFFF)))
        put("style", JsonPrimitive(style))
        put("spec", JsonPrimitive(spec))
        palette?.let { put("palette", JsonPrimitive(it)) }
        put("colors", buildJsonObject {
            put("dark", slotsJson(darkSlots))
            put("light", slotsJson(lightSlots))
        })
        wallpaper?.let {
            put("wallpaper", buildJsonObject {
                put("blur", JsonPrimitive(it.blur))
                put("dim", JsonPrimitive(it.dim))
                put("panels", JsonPrimitive(it.panels))
            })
        }
        font?.let { put("font", JsonPrimitive(it)) }
        put("shape", buildJsonObject {
            put("corners", JsonPrimitive(corners))
            put("gap", JsonPrimitive(gap))
        })
        put("layout", JsonObject(layout.mapValues { JsonPrimitive(it.value) }))
    }

    companion object {
        const val FORMAT = "kittytheme"
        const val VERSION = 1
        const val EXTENSION = "kittytheme"
        const val MAX_NAME = 40
        const val DEFAULT_CORNERS = 12
        const val DEFAULT_GAP = 8
        const val MAX_CORNERS = 32
        const val MIN_GAP = 4
        const val DEFAULT_SPEC = "SPEC_2025"
        const val MAX_GAP = 20
        private const val DEFAULT_SEED = 0xFF1565C0.toInt()

        /** The layout choices a theme may carry. A theme can set nothing else: not an account, not a path. */
        val LAYOUT_KEYS = setOf(
            "player_bar_style", "player_slider_style", "mini_player_style",
            "full_player_theme", "full_player_bg_style", "full_player_layout", "full_player_info_align",
            "windows_title_bar_style",
        )
        private val LAYOUT_VALUE = Regex("[A-Z0-9_]{1,40}")
        private val STYLE = Regex("[A-Za-z0-9 ]{1,30}")

        private fun slotsJson(slots: SlotColors) =
            JsonObject(slots.entries.associate { it.key.key to JsonPrimitive(ThemeColors.hex(it.value)) })

        fun cleanName(name: String): String = name.filterNot { it.isISOControl() }.trim().take(MAX_NAME)

        /** Null when this is not a theme at all; a wrong value inside one falls back to its default. */
        fun fromJson(root: JsonObject): KittyTheme? {
            if (root.text("format") != FORMAT) return null
            fun slots(side: String): SlotColors = (root["colors"] as? JsonObject)?.get(side).let { it as? JsonObject }
                .orEmpty().mapNotNull { (key, _) ->
                    val slot = ColorSlot.byKey(key) ?: return@mapNotNull null
                    ThemeColors.parseHex((root["colors"] as JsonObject)[side]!!.jsonObject.text(key))?.let { slot to it }
                }.toMap()
            return KittyTheme(
                name = cleanName(root.text("name").orEmpty()),
                mode = AppThemeMode.entries.firstOrNull { it.name.equals(root.text("mode"), ignoreCase = true) } ?: AppThemeMode.SYSTEM,
                pureBlack = (root["amoled"] as? JsonPrimitive)?.booleanOrNull ?: false,
                seed = ThemeColors.parseHex(root.text("seed"))?.let(::argb) ?: DEFAULT_SEED,
                style = root.text("style")?.takeIf(STYLE::matches) ?: "TonalSpot",
                spec = root.text("spec")?.takeIf { it == "SPEC_2021" } ?: DEFAULT_SPEC,
                palette = root.text("palette")?.takeIf { ThemePalettes.byId(it) != null },
                darkSlots = slots("dark"),
                lightSlots = slots("light"),
                wallpaper = (root["wallpaper"] as? JsonObject)?.let {
                    WallpaperLook(
                        blur = (it.number("blur") ?: 0).coerceIn(0, 100),
                        dim = (it.number("dim") ?: 25).coerceIn(0, 90),
                        panels = (it.number("panels") ?: 70).coerceIn(20, 100),
                    )
                },
                font = root.text("font")?.take(80),
                corners = ((root["shape"] as? JsonObject)?.number("corners") ?: DEFAULT_CORNERS).coerceIn(0, MAX_CORNERS),
                gap = ((root["shape"] as? JsonObject)?.number("gap") ?: DEFAULT_GAP).coerceIn(MIN_GAP, MAX_GAP),
                layout = (root["layout"] as? JsonObject).orEmpty().mapNotNull { (key, value) ->
                    val text = (value as? JsonPrimitive)?.contentOrNull
                    if (key in LAYOUT_KEYS && text != null && LAYOUT_VALUE.matches(text)) key to text else null
                }.toMap(),
            )
        }

        /** A palette file of the ii dotfiles (`surface_container_low`, `on_surface`…), turned into a theme. */
        fun fromDotfile(root: JsonObject, name: String): KittyTheme? {
            fun c(key: String) = ThemeColors.parseHex(root.text(key))
            val primary = c("primary") ?: return null
            val panel = c("surface_container_low") ?: c("surface") ?: return null
            val slots = mapOf(
                ColorSlot.ACCENT to primary,
                ColorSlot.SECONDARY to c("secondary"),
                ColorSlot.TERTIARY to c("tertiary"),
                ColorSlot.BACKGROUND to c("surface_container_lowest"),
                ColorSlot.PANEL to panel,
                ColorSlot.CARD to c("surface_container"),
                ColorSlot.TEXT to c("on_surface"),
                ColorSlot.TEXT_MUTED to c("on_surface_variant"),
            ).mapNotNull { (slot, color) -> color?.let { slot to it } }.toMap()
            val isDark = ThemeColors.contrast(panel, androidx.compose.ui.graphics.Color.White) > 4.5f
            return KittyTheme(
                name = cleanName(name),
                mode = if (isDark) AppThemeMode.DARK else AppThemeMode.LIGHT,
                seed = argb(primary),
                darkSlots = if (isDark) slots else emptyMap(),
                lightSlots = if (isDark) emptyMap() else slots,
            )
        }

        private fun argb(color: androidx.compose.ui.graphics.Color): Int = (color.value shr 32).toInt()
        private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.number(key: String) = (this[key] as? JsonPrimitive)?.intOrNull
    }
}

/** A theme with the images that travel with it, as one `.kittytheme` file (a zip). */
class ThemePackage(val theme: KittyTheme, val wallpaper: ByteArray?) {

    fun encode(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun entry(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name).apply { time = 0 })
                zip.write(bytes)
                zip.closeEntry()
            }
            entry(THEME, json.encodeToString(JsonElement.serializer(), theme.toJson()).toByteArray())
            wallpaper?.let { entry(WALLPAPER, it) }
        }
        return out.toByteArray()
    }

    companion object {
        private const val THEME = "theme.json"
        private const val WALLPAPER = "wallpaper.jpg"
        private const val MAX_JSON = 64 * 1024
        private const val MAX_IMAGE = 20 * 1024 * 1024
        private const val MAX_ENTRIES = 32
        private val json = Json { prettyPrint = true }

        /** Reads only the two entries it knows, by exact name and up to a size: nothing is unpacked to disk. */
        fun decode(bytes: ByteArray): ThemePackage? = runCatching {
            var theme: KittyTheme? = null
            var wallpaper: ByteArray? = null
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                for (count in 0 until MAX_ENTRIES) {
                    val entry = zip.nextEntry ?: break
                    when (entry.name) {
                        THEME -> theme = zip.readUpTo(MAX_JSON)?.let { KittyTheme.fromJson(json.parseToJsonElement(it.decodeToString()).jsonObject) }
                        WALLPAPER -> wallpaper = zip.readUpTo(MAX_IMAGE)
                    }
                }
            }
            theme?.let { ThemePackage(if (wallpaper == null) it.copy(wallpaper = null) else it, wallpaper.takeIf { _ -> it.wallpaper != null }) }
        }.getOrNull()

        /** A `.kittytheme`, or a palette `.json` from the ii dotfiles. */
        fun decodeAny(bytes: ByteArray, fileName: String): ThemePackage? = decode(bytes) ?: runCatching {
            if (bytes.size > MAX_JSON) return null
            val root = json.parseToJsonElement(bytes.decodeToString()).jsonObject
            val fallback = fileName.substringBeforeLast('.').replace('_', ' ').replaceFirstChar { it.uppercase() }
            (KittyTheme.fromJson(root)?.copy(wallpaper = null) ?: KittyTheme.fromDotfile(root, fallback))?.let { ThemePackage(it, null) }
        }.getOrNull()

        /** Null past [limit]. By hand, since readNBytes only exists from Android 13. */
        private fun InputStream.readUpTo(limit: Int): ByteArray? {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = read(buffer)
                if (count < 0) return out.toByteArray()
                out.write(buffer, 0, count)
                if (out.size() > limit) return null
            }
        }
    }
}
