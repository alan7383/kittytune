package com.alananasss.kittytune.data.coloros

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the user wants KittyTune to hand over to the ColorOS lock screen. */
data class ColorOSSettings(
    val lockscreenLyrics: Boolean = true,
    val motionArtwork: Boolean = true,
)

/**
 * Whether any of the ColorOS integration applies to this device, and the user's choices about it.
 *
 * KittyTune writes `lyricInfo` into its own media session, which the ColorOS lock screen reads by
 * itself: no provider APK is involved. ColorOS Live Lyrics Bridge, a separate root module, only adds
 * styling, translations and motion artwork on top.
 *
 * Everywhere else nothing reads these fields, so nothing is published: a whole lyric sheet would
 * otherwise travel with every metadata update, on every phone.
 */
object ColorOSIntegration {
    private const val PREFS = "coloros_integration"
    private const val KEY_LYRICS = "lockscreen_lyrics"
    private const val KEY_ARTWORK = "motion_artwork"

    /** Version properties of the OPlus ROM family: OPPO, OnePlus (OxygenOS included) and realme. */
    internal val ROM_PROPERTIES = listOf(
        "ro.build.version.oplusrom",
        "ro.build.version.opporom",
        "ro.build.version.realmeui",
    )

    @Volatile
    private var state: MutableStateFlow<ColorOSSettings>? = null

    /**
     * Read from the ROM, not from the brand: a OnePlus running a custom ROM has no ColorOS lock
     * screen to write to.
     */
    private val runsColorOS: Boolean by lazy { isColorOSRom(::systemProperty) }

    internal fun isColorOSRom(property: (String) -> String?): Boolean =
        ROM_PROPERTIES.any { !property(it).isNullOrBlank() }

    /** True on a ColorOS ROM, or wherever the Bridge is installed. Settings are hidden otherwise. */
    fun isAvailable(context: Context): Boolean =
        runsColorOS || ColorOSLyricsContract.isBridgeInstalled(context)

    fun settings(context: Context): StateFlow<ColorOSSettings> = mutable(context).asStateFlow()

    fun publishesLyrics(context: Context): Boolean =
        mutable(context).value.lockscreenLyrics && isAvailable(context)

    fun servesArtwork(context: Context): Boolean = mutable(context).value.motionArtwork

    fun update(context: Context, transform: (ColorOSSettings) -> ColorOSSettings) {
        val flow = mutable(context)
        val next = transform(flow.value)
        prefs(context).edit {
            putBoolean(KEY_LYRICS, next.lockscreenLyrics)
            putBoolean(KEY_ARTWORK, next.motionArtwork)
        }
        flow.value = next
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun mutable(context: Context): MutableStateFlow<ColorOSSettings> =
        state ?: synchronized(this) {
            state ?: prefs(context).let {
                MutableStateFlow(
                    ColorOSSettings(
                        lockscreenLyrics = it.getBoolean(KEY_LYRICS, true),
                        motionArtwork = it.getBoolean(KEY_ARTWORK, true),
                    )
                )
            }.also { state = it }
        }

    @SuppressLint("PrivateApi")
    private fun systemProperty(name: String): String? = try {
        Class.forName("android.os.SystemProperties")
            .getMethod("get", String::class.java)
            .invoke(null, name) as? String
    } catch (_: Throwable) {
        null
    }
}
