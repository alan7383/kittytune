package com.alananasss.kittytune.data.mix

import android.content.Context
import com.alananasss.kittytune.KittyTuneApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Mix mode on the listener's own playlists (tempo and Camelot key on each row, transitions between rows, harmonic
 * sort). One setting, shared by the playlist's own toggle and the Automix sheet, instead of a state that reset on
 * every visit (desktop tester's list, 70).
 */
object MixModePref {
    private const val KEY = "mix_mode_playlists"
    private val prefs by lazy { KittyTuneApp.instance.getSharedPreferences("player_state", Context.MODE_PRIVATE) }

    private val _enabled by lazy { MutableStateFlow(prefs.getBoolean(KEY, false)) }
    val enabled: StateFlow<Boolean> get() = _enabled.asStateFlow()

    fun set(on: Boolean) {
        _enabled.value = on
        prefs.edit().putBoolean(KEY, on).apply()
    }
}
