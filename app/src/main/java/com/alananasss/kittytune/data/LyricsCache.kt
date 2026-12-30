package com.alananasss.kittytune.data

import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import com.alananasss.kittytune.ui.player.lyrics.LyricsUtils
import com.alananasss.kittytune.ui.player.lyrics.withoutWordTimings
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object LyricsCache {

    data class Entry(
        val found: Boolean,
        val lines: List<LyricLine> = emptyList(),
        val plain: String? = null,
        val provider: String? = null,
        val providerPreference: String? = null,
        val translationLang: String? = null,
        val romanized: Boolean = false,
        val savedAtMs: Long = System.currentTimeMillis(),
        val resultId: String? = null,
        val noLyrics: Boolean = false,
        val selectionVersion: Int = 1,
    ) {
        internal fun withProviderTimings(): Entry {
            if (!provider.equals("LRCLIB", ignoreCase = true)) return this
            val lineSynced = lines.withoutWordTimings()
            return if (lineSynced === lines) this else copy(lines = lineSynced)
        }
    }

    private const val MAX_MEMORY_ENTRIES = 64
    private val FOUND_TTL_MS = 90L * 24 * 60 * 60 * 1000
    private val MISS_TTL_MS = 12L * 60 * 60 * 1000

    private val gson = Gson()
    private val entryType = object : TypeToken<Entry>() {}.type

    private val dir: File by lazy { File(KittyTuneApp.instance.cacheDir, "lyrics").apply { mkdirs() } }

    private val memory = ConcurrentHashMap<Long, Entry>()
    private val memoryOrder = ArrayDeque<Long>()

    fun get(trackId: Long, providerPreference: String?): Entry? {
        val entry = memory[trackId] ?: readFromDisk(trackId)?.also { remember(trackId, it) } ?: return null
        if (entry.selectionVersion != 1) return null
        if (entry.providerPreference != providerPreference) return null
        if (entry.translationLang != null || entry.romanized) return null
        if (entry.lines.isEmpty() && entry.plain?.let(LyricsUtils::looksLikeTtml) == true) return null
        val ttl = if (entry.found) FOUND_TTL_MS else MISS_TTL_MS
        if (System.currentTimeMillis() - entry.savedAtMs > ttl) return null
        return entry
    }

    fun getAnySyncedLines(trackId: Long): List<LyricLine>? {
        val entry = memory[trackId] ?: readFromDisk(trackId) ?: return null
        if (!entry.found || entry.lines.isEmpty()) return null
        if (System.currentTimeMillis() - entry.savedAtMs > FOUND_TTL_MS) return null
        return entry.lines
    }

    fun put(trackId: Long, entry: Entry) {
        val normalized = entry.withProviderTimings()
        remember(trackId, normalized)
        try { File(dir, "$trackId.json").writeText(gson.toJson(normalized)) } catch (_: Throwable) {}
    }

    fun getAnyCachedLines(trackId: Long): List<LyricLine> {
        val entry = memory[trackId] ?: readFromDisk(trackId)?.also { remember(trackId, it) } ?: return emptyList()
        if (!entry.found || entry.lines.isEmpty()) return emptyList()
        return entry.lines
    }

    fun invalidate(trackId: Long) {
        memory.remove(trackId)
        synchronized(memoryOrder) { memoryOrder.remove(trackId) }
        try { File(dir, "$trackId.json").delete() } catch (_: Throwable) {}
    }

    fun clear() {
        memory.clear()
        synchronized(memoryOrder) { memoryOrder.clear() }
        try { dir.listFiles()?.forEach { it.delete() } } catch (_: Throwable) {}
    }

    private fun readFromDisk(trackId: Long): Entry? = runCatching {
        val file = File(dir, "$trackId.json")
        if (!file.exists()) return null
        gson.fromJson<Entry>(file.readText(), entryType)?.takeIf { it.isWellFormed() }?.withProviderTimings()
    }.getOrNull()

    @Suppress("SENSELESS_COMPARISON")
    private fun Entry.isWellFormed(): Boolean = runCatching {
        lines.all { it.text != null && it.words != null }
    }.getOrDefault(false)

    private fun remember(trackId: Long, entry: Entry) {
        memory[trackId] = entry
        synchronized(memoryOrder) {
            memoryOrder.remove(trackId)
            memoryOrder.addLast(trackId)
            while (memoryOrder.size > MAX_MEMORY_ENTRIES) {
                memory.remove(memoryOrder.removeFirst())
            }
        }
    }
}
