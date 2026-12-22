package com.alananasss.kittytune.data.theme

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import com.alananasss.kittytune.data.local.FullPlayerBgStyle
import com.alananasss.kittytune.data.local.FullPlayerInfoAlign
import com.alananasss.kittytune.data.local.FullPlayerLayout
import com.alananasss.kittytune.data.local.MiniPlayerStyle
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.local.PlayerSliderStyle
import com.alananasss.kittytune.ui.theme.KittyTuneDefaultSeedColor
import com.alananasss.kittytune.ui.theme.normalizedMaterialKolorColorSpecName
import java.io.File
import java.util.UUID
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/** A theme in the user's list: one `.kittytheme` file in the app's folder. */
class SavedTheme(val file: File, val pack: ThemePackage) {
    val theme: KittyTheme get() = pack.theme
}

/** The user's saved themes, and the way from the current settings to a theme and back. */
object ThemeStore {
    private const val MAX_FILE = 30 * 1024 * 1024
    private fun dir(context: Context): File = File(context.filesDir, "themes").apply { mkdirs() }
    private fun settings(context: Context): SharedPreferences = context.getSharedPreferences("player_state", Context.MODE_PRIVATE)

    /**
     * The layout choices this app shares with the desktop one, with the values it knows. A theme made there may ask
     * for others, which are left alone rather than turned into a default nobody chose.
     */
    private val layout: Map<String, Set<String>> = mapOf(
        PlayerPreferences.KEY_PLAYER_SLIDER_STYLE to PlayerSliderStyle.entries.names(),
        PlayerPreferences.KEY_MINI_PLAYER_STYLE to MiniPlayerStyle.entries.names(),
        PlayerPreferences.KEY_FULL_PLAYER_BG_STYLE to FullPlayerBgStyle.entries.names(),
        "full_player_layout" to FullPlayerLayout.entries.names(),
        "full_player_info_align" to FullPlayerInfoAlign.entries.names(),
    )

    private fun List<Enum<*>>.names() = map { it.name }.toSet()

    /** Everything a theme can change here, which is also what going back has to restore. */
    private val touched: Set<String> = layout.keys + setOf(
        PlayerPreferences.KEY_THEME_MODE, PlayerPreferences.KEY_PURE_BLACK, PlayerPreferences.KEY_DYNAMIC_THEME, PlayerPreferences.KEY_TRACK_DYNAMIC_THEME,
        PlayerPreferences.KEY_KEY_COLOR, PlayerPreferences.KEY_COLOR_STYLE, PlayerPreferences.KEY_COLOR_SPEC, PlayerPreferences.KEY_THEME_PALETTE,
        PlayerPreferences.KEY_THEME_COLORS_DARK, PlayerPreferences.KEY_THEME_COLORS_LIGHT, PlayerPreferences.KEY_WALLPAPER_FILE,
        PlayerPreferences.KEY_WALLPAPER_BLUR, PlayerPreferences.KEY_WALLPAPER_DIM, PlayerPreferences.KEY_WALLPAPER_PANELS,
        "player_background_style",
    )

    private val state = MutableStateFlow<List<SavedTheme>>(emptyList())
    val themes: StateFlow<List<SavedTheme>> get() = state

    /** The settings from before the last theme was applied, for the undo button. */
    private val before = MutableStateFlow<Map<String, Any?>?>(null)
    val undo: StateFlow<Map<String, Any?>?> get() = before

    /** Emits at once, then each time a setting a theme can change does. */
    fun changes(context: Context): Flow<Unit> = callbackFlow {
        val prefs = settings(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == null || key in touched) trySend(Unit) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    fun reload(context: Context) {
        state.value = dir(context).listFiles { f -> f.extension == KittyTheme.EXTENSION && f.length() <= MAX_FILE }.orEmpty()
            .sortedByDescending { it.lastModified() }
            .mapNotNull { file -> runCatching { ThemePackage.decode(file.readBytes()) }.getOrNull()?.let { SavedTheme(file, it) } }
    }

    /** The current look, under [name]. */
    fun current(context: Context, name: String = ""): KittyTheme {
        val prefs = PlayerPreferences(context)
        val raw = settings(context)
        val followsSystem = prefs.getDynamicTheme() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        return KittyTheme(
            name = KittyTheme.cleanName(name),
            mode = prefs.getThemeMode(),
            pureBlack = prefs.getPureBlack(),
            seed = when {
                // A file has no system to follow: it keeps the colour the system had.
                followsSystem -> dynamicLightColorScheme(context).primary.toArgb()
                prefs.getKeyColor() != 0 -> prefs.getKeyColor()
                else -> KittyTuneDefaultSeedColor.toArgb()
            },
            style = if (followsSystem) "TonalSpot" else com.alananasss.kittytune.ui.theme.parseMaterialKolorPaletteStyle(prefs.getColorStyle()).name,
            spec = normalizedMaterialKolorColorSpecName(prefs.getColorSpec()),
            palette = prefs.getThemePalette().takeIf { !followsSystem },
            darkSlots = ThemeColors.decode(prefs.getThemeColors(isDark = true)),
            lightSlots = ThemeColors.decode(prefs.getThemeColors(isDark = false)),
            wallpaper = Wallpapers.file(context, prefs.getWallpaperFile())?.let {
                KittyTheme.WallpaperLook(prefs.getWallpaperBlur(), prefs.getWallpaperDim(), prefs.getWallpaperPanels())
            },
            layout = layout.keys.mapNotNull { key -> raw.getString(key, null)?.let { key to it } }.toMap(),
        )
    }

    private fun capture(context: Context, name: String) =
        ThemePackage(current(context, name), Wallpapers.file(context, PlayerPreferences(context).getWallpaperFile())?.readBytes())

    fun save(context: Context, name: String): Boolean = write(context, newFile(context), capture(context, name))

    /** Replaces [saved] with the current look, keeping its name. */
    fun update(context: Context, saved: SavedTheme): Boolean = write(context, saved.file, capture(context, saved.theme.name))

    fun delete(context: Context, saved: SavedTheme) {
        saved.file.delete()
        reload(context)
    }

    /** Adds the theme at [uri] to the list without applying it. False when it is not a theme. */
    suspend fun import(context: Context, uri: Uri): Boolean {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, count)
                    if (out.size() > MAX_FILE) return false
                }
                out.toByteArray()
            }
        }.getOrNull() ?: return false
        return import(context, bytes, displayName(context, uri))
    }

    suspend fun import(context: Context, bytes: ByteArray, fileName: String): Boolean {
        val pack = ThemePackage.decodeAny(bytes, fileName) ?: return false
        // Decoded and encoded again, so what is kept is an image and nothing else the file might have carried.
        val stored = pack.wallpaper?.let { Wallpapers.import(context, it) }
        val wallpaper = Wallpapers.file(context, stored)?.readBytes()
        prune(context)
        val theme = pack.theme.copy(
            name = pack.theme.name.ifBlank { KittyTheme.cleanName(fileName.substringBeforeLast('.')) },
            wallpaper = pack.theme.wallpaper.takeIf { wallpaper != null },
        )
        return write(context, newFile(context), ThemePackage(theme, wallpaper))
    }

    suspend fun apply(context: Context, pack: ThemePackage) {
        val theme = pack.theme
        val prefs = PlayerPreferences(context)
        val raw = settings(context)
        // Off the main thread and before anything changes, so that the whole look arrives at once.
        val image = if (theme.wallpaper != null) pack.wallpaper?.let { Wallpapers.import(context, it) } else null
        before.value = raw.all.filterKeys { it in touched }

        prefs.setDynamicTheme(false)
        prefs.setTrackDynamicTheme(false)
        prefs.setThemeMode(theme.mode)
        prefs.setPureBlack(theme.pureBlack)
        val palette = ThemePalettes.byId(theme.palette)
        if (palette != null) {
            prefs.setThemePalette(palette.id, theme.seed)
        } else {
            prefs.setKeyColor(theme.seed)
            prefs.setColorStyle(theme.style)
        }
        prefs.setColorSpec(theme.spec)
        prefs.setThemeColors(isDark = true, ThemeColors.encode(theme.darkSlots))
        prefs.setThemeColors(isDark = false, ThemeColors.encode(theme.lightSlots))
        theme.wallpaper?.let {
            prefs.setWallpaperBlur(it.blur)
            prefs.setWallpaperDim(it.dim)
            prefs.setWallpaperPanels(it.panels)
        }
        prefs.setWallpaperFile(image)
        val wanted = theme.layout.filter { (key, value) -> value in layout[key].orEmpty() }
        raw.edit { wanted.forEach { (key, value) -> putString(key, value) } }
        // Its own setter, since an older setting has to follow it.
        wanted[PlayerPreferences.KEY_FULL_PLAYER_BG_STYLE]?.let { prefs.setFullPlayerBgStyle(FullPlayerBgStyle.valueOf(it)) }
        prune(context)
    }

    fun undo(context: Context) {
        val previous = before.value ?: return
        before.value = null
        settings(context).edit {
            for (key in touched) when (val value = previous[key]) {
                is String -> putString(key, value)
                is Boolean -> putBoolean(key, value)
                is Int -> putInt(key, value)
                else -> remove(key)
            }
        }
        prune(context)
    }

    /** Keeps the wallpaper in use and the one the undo button would bring back. */
    fun prune(context: Context) =
        Wallpapers.prune(context, PlayerPreferences(context).getWallpaperFile(), before.value?.get(PlayerPreferences.KEY_WALLPAPER_FILE) as? String)

    private fun newFile(context: Context) = File(dir(context), "${UUID.randomUUID()}.${KittyTheme.EXTENSION}")

    private fun displayName(context: Context, uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "theme"

    private fun write(context: Context, target: File, pack: ThemePackage): Boolean = runCatching {
        val temporary = File(target.parentFile, "${target.name}.tmp")
        temporary.writeBytes(pack.encode())
        check(temporary.renameTo(target)) { "rename" }
        reload(context)
    }.onFailure { android.util.Log.e("ThemeStore", "Could not save the theme", it) }.isSuccess
}
