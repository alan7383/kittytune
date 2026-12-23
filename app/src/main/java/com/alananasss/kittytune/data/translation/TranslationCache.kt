package com.alananasss.kittytune.data.translation

import com.google.gson.JsonObject
import java.io.File

/**
 * Finished translations, one small file per text and configuration.
 *
 * Only what a service really answered is written, line by line. A refusal leaves nothing behind, and a request that got
 * halfway leaves its half, so the next try asks for the rest. The lyrics cache used to keep the outcome of a refused
 * request as "this song is translated" for ninety days (issue #215).
 */
class TranslationCache(private val dir: () -> File) {

    private val memory = object : LinkedHashMap<String, Map<String, String>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>?) = size > MAX_MEMORY
    }

    @Synchronized
    fun get(key: String): Map<String, String> {
        memory[key]?.let { return it }
        val file = fileOf(key)
        val stored = runCatching {
            if (!file.exists()) return@runCatching emptyMap()
            file.setLastModified(System.currentTimeMillis())
            parseObject(file.readText())?.entrySet().orEmpty()
                .filter { it.value.isJsonPrimitive }
                .associate { it.key to it.value.asString }
        }.getOrDefault(emptyMap())
        if (stored.isNotEmpty()) memory[key] = stored
        return stored
    }

    @Synchronized
    fun add(key: String, lines: Map<String, String>) {
        if (lines.isEmpty()) return
        val all = get(key) + lines
        memory[key] = all
        runCatching {
            val file = fileOf(key)
            file.parentFile?.mkdirs()
            file.writeText(JsonObject().apply { all.forEach { (line, text) -> addProperty(line, text) } }.toString())
            prune()
        }
    }

    @Synchronized
    fun clear() {
        memory.clear()
        runCatching { dir().listFiles()?.forEach { it.delete() } }
    }

    private fun prune() {
        val files = dir().listFiles() ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_FILES * 3 / 4).forEach { it.delete() }
    }

    private fun fileOf(key: String) = File(dir(), sha256(key) + ".json")

    private companion object {
        const val MAX_MEMORY = 48
        const val MAX_FILES = 1_000
    }
}
