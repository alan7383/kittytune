package com.alananasss.kittytune.data.lyrics

import com.alananasss.kittytune.KittyTuneApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Lyrics the listener made or imported for a track (tester's list, 28 and 29), kept as they were given, in any
 * format the app reads. They win over every provider the next time the track plays; deleting them gives the
 * providers back.
 */
object CustomLyricsStore {

    private val dir: File get() = File(KittyTuneApp.instance.filesDir, "custom_lyrics").apply { mkdirs() }

    private fun fileFor(trackId: Long) = File(dir, "$trackId.lyrics")

    suspend fun get(trackId: Long): String? = withContext(Dispatchers.IO) {
        runCatching { fileFor(trackId).takeIf { it.isFile }?.readText() }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    suspend fun put(trackId: Long, content: String) = withContext(Dispatchers.IO) {
        runCatching {
            val target = fileFor(trackId)
            val tmp = File(target.parentFile, target.name + ".tmp")
            tmp.writeText(content)
            if (!tmp.renameTo(target)) {
                target.delete()
                tmp.renameTo(target)
            }
        }
    }

    suspend fun remove(trackId: Long) = withContext(Dispatchers.IO) { runCatching { fileFor(trackId).delete() } }

    fun has(trackId: Long): Boolean = runCatching { fileFor(trackId).isFile }.getOrDefault(false)
}
