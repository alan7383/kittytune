package com.alananasss.kittytune.data

import com.google.gson.JsonObject

internal object BackupPreferenceValues {
    private val playerFloats = setOf("ai_score_threshold", "font_grad", "font_opsz", "font_rond", "font_slnt", "font_wdth", "full_player_cover_feather_amount", "full_player_cover_scale", "haptics_contrast", "haptics_strength", "lyrics_active_scale", "lyrics_bounce_factor", "lyrics_fill_transition_width", "lyrics_font_size", "lyrics_fullscreen_active_scale", "lyrics_fullscreen_bounce_factor", "lyrics_fullscreen_fill_transition_width", "lyrics_fullscreen_font_size", "lyrics_fullscreen_glow_factor", "lyrics_fullscreen_horizontal_margin", "lyrics_fullscreen_line_spacing", "lyrics_fullscreen_vertical_offset", "lyrics_glow_factor", "lyrics_horizontal_margin", "lyrics_line_spacing", "lyrics_sidebar_active_scale", "lyrics_sidebar_bounce_factor", "lyrics_sidebar_fill_transition_width", "lyrics_sidebar_font_size", "lyrics_sidebar_glow_factor", "lyrics_sidebar_horizontal_margin", "lyrics_sidebar_line_spacing", "lyrics_sidebar_vertical_offset", "lyrics_vertical_offset", "lyrics_wheel_lines", "seek_wheel_seconds")
    private val playerLongs = setOf("app_first_launch_time", "cached_user_id", "last_position", "last_used_playlist_id", "support_banner_remind_later_until")

    fun types(values: Map<String, *>): Map<String, String> = values.mapValues { (_, v) ->
        when (v) { is Long -> "long"; is Float -> "float"; is Int -> "int"; else -> "other" }
    }

    fun decode(name: String, values: JsonObject, types: Map<String, String> = emptyMap()): Map<String, Any?> =
        values.entrySet().associate { (key, value) ->
            key to when {
                value.isJsonNull -> null
                value.isJsonArray -> value.asJsonArray.map { it.asString }
                value.asJsonPrimitive.isBoolean -> value.asBoolean
                value.asJsonPrimitive.isString -> value.asString
                else -> {
                    val kind = types[key] ?: when {
                        name == "achievements_prefs" && key.startsWith("time_") -> "long"
                        name == "player_state" && key in playerLongs -> "long"
                        name == "player_state" && key in playerFloats -> "float"
                        else -> "int"
                    }
                    when (kind) { "long" -> value.asLong; "float" -> value.asFloat; else -> value.asInt }
                }
            }
        }
}
