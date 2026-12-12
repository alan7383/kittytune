package com.alananasss.kittytune.data

import android.content.Context
import com.alananasss.kittytune.KittyTuneApp
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the listener has hidden from their library: albums, playlists or folders they want out of the way without
 * deleting or unliking them (desktop's tester's list, 68).
 *
 * Each entry keeps what it needs to be shown in the manager on its own (title, subtitle, sleeve, kind), so a hidden
 * item can be found and brought back even before the library around it has loaded.
 */
object LibraryHidden {

    enum class Kind { UPLOAD, ALBUM, PLAYLIST, FOLDER }

    data class Entry(
        /** The library item's own key (LibraryItem.key). */
        val key: String,
        val title: String,
        val subtitle: String?,
        val artworkUrl: String?,
        val kind: Kind,
        val hiddenAt: Long = System.currentTimeMillis(),
    )

    private const val FILE = "library_hidden"
    private const val KEY = "entries_v1"
    private val gson = Gson()

    private val prefs by lazy { KittyTuneApp.instance.getSharedPreferences(FILE, Context.MODE_PRIVATE) }

    private val _entries = MutableStateFlow<List<Entry>?>(null)

    /** Newest first. */
    val entries: StateFlow<List<Entry>?> = _entries.asStateFlow()

    /** Reads the stored list the first time it is asked for. */
    fun ensureLoaded() {
        if (_entries.value == null) _entries.value = load()
    }

    fun hide(entry: Entry) {
        ensureLoaded()
        _entries.value = listOf(entry) + _entries.value.orEmpty().filterNot { it.key == entry.key }
        save()
    }

    fun show(key: String) {
        ensureLoaded()
        _entries.value = _entries.value.orEmpty().filterNot { it.key == key }
        save()
    }

    fun showAll() {
        _entries.value = emptyList()
        save()
    }

    private fun load(): List<Entry> = runCatching {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        gson.fromJson<List<Entry>>(raw, object : TypeToken<List<Entry>>() {}.type).orEmpty()
            // Gson builds objects without their constructors: a damaged record could leave a field null.
            .filter { runCatching { it.key.isNotBlank() && it.title != null && it.kind != null }.getOrDefault(false) }
    }.getOrDefault(emptyList())

    private fun save() {
        prefs.edit().putString(KEY, gson.toJson(_entries.value.orEmpty())).apply()
    }
}
