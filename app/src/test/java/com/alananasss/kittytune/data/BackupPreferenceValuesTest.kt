package com.alananasss.kittytune.data
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
class BackupPreferenceValuesTest {
    @Test fun legacyValuesKeepTheirReadersTypes() {
        val raw = JsonParser.parseString("""{"cached_user_id":9007199254740993,"last_used_playlist_id":-42,"haptics_contrast":0.75,"lyrics_sidebar_active_scale":1.25,"repeat_mode":2}""").asJsonObject
        val values = BackupPreferenceValues.decode("player_state", raw)
        assertEquals(9007199254740993L, values["cached_user_id"])
        assertEquals(-42L, values["last_used_playlist_id"])
        assertEquals(0.75f, values["haptics_contrast"])
        assertEquals(1.25f, values["lyrics_sidebar_active_scale"])
        assertEquals(2, values["repeat_mode"])
    }
    @Test fun newNumericKeysRoundTripWithTypeHints() {
        val types = BackupPreferenceValues.types(mapOf("future" to Long.MAX_VALUE, "decimal" to 0.125f))
        val raw = JsonParser.parseString("""{"future":9223372036854775807,"decimal":0.125}""").asJsonObject
        assertEquals(mapOf("future" to Long.MAX_VALUE,"decimal" to 0.125f), BackupPreferenceValues.decode("player_state",raw,types))
    }
}
