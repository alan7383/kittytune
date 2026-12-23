package com.alananasss.kittytune.data.coloros.artwork

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

/**
 * Bounded, pin-aware disk cache for verified square MP4 dynamic artwork assets.
 *
 * Files are written atomically via temp-file rename and protected by reference-counted pins
 * while an active request lease holds them. Unpinned files are evicted LRU beyond [MAX_CACHE_BYTES].
 */
internal class ColorOSArtworkCache(context: Context) {

    private val dir = File(context.applicationContext.cacheDir, "coloros_artwork").apply { mkdirs() }
    private val pins = HashMap<String, Int>()

    fun cacheKeyFor(query: ColorOSArtworkContract.ArtworkQuery): String {
        val maxDim = minOf(query.maxWidth, query.maxHeight, ColorOSArtworkContract.MAX_RESOLUTION)
        val bucket = when {
            maxDim >= 1280 -> 1280
            maxDim >= 1080 -> 1080
            maxDim >= 720 -> 720
            else -> maxDim
        }
        val durBucket = (query.durationMs / 5_000L)
        val raw = listOf(
            query.title.trim().lowercase(Locale.ROOT),
            query.artist.trim().lowercase(Locale.ROOT),
            query.album.trim().lowercase(Locale.ROOT),
            durBucket.toString(),
            query.appleMusicUrl.trim().lowercase(Locale.ROOT),
            bucket.toString(),
        ).joinToString("\u001F")
        return sha256Hex(raw).take(32)
    }

    fun fileFor(fileId: String): File = File(dir, "$fileId.mp4")

    fun createTempFile(): File {
        dir.mkdirs()
        return File(dir, "tmp_${UUID.randomUUID()}.part")
    }

    @Synchronized
    fun pinIfExists(fileId: String): Boolean {
        val file = fileFor(fileId)
        if (!file.isFile || file.length() <= 0L) return false
        file.setLastModified(System.currentTimeMillis())
        pins[fileId] = (pins[fileId] ?: 0) + 1
        return true
    }

    /**
     * Atomically commits [tempFile] into cache under [fileId] and pins it for the caller.
     * Caller MUST eventually call [unpin] with the returned [fileId].
     */
    @Synchronized
    fun commitAndPin(fileId: String, tempFile: File): File {
        dir.mkdirs()
        val target = fileFor(fileId)
        if (target.exists() && (pins[fileId] ?: 0) == 0) {
            target.delete()
        }
        if (!tempFile.renameTo(target)) {
            tempFile.copyTo(target, overwrite = true)
            tempFile.delete()
        }
        target.setLastModified(System.currentTimeMillis())
        pins[fileId] = (pins[fileId] ?: 0) + 1
        return target
    }

    @Synchronized
    fun unpin(fileId: String) {
        if (fileId.isEmpty()) return
        val count = (pins[fileId] ?: 0) - 1
        if (count <= 0) {
            pins.remove(fileId)
        } else {
            pins[fileId] = count
        }
    }

    @Synchronized
    fun cleanup() {
        val files = dir.listFiles() ?: return
        val now = System.currentTimeMillis()
        val cached = mutableListOf<File>()

        for (file in files) {
            if (file.name.endsWith(".part")) {
                if (now - file.lastModified() > STALE_TEMP_AGE_MS) {
                    file.delete()
                }
                continue
            }
            if (!file.name.endsWith(".mp4")) continue
            cached.add(file)
        }

        // Evict oldest unpinned files when exceeding file count or byte budget.
        cached.sortBy { it.lastModified() }
        var totalBytes = cached.sumOf { it.length() }
        var remainingFiles = cached.size

        for (file in cached) {
            if (totalBytes <= MAX_CACHE_BYTES && remainingFiles <= MAX_CACHE_FILES) break
            val id = file.name.removeSuffix(".mp4")
            if ((pins[id] ?: 0) > 0) continue
            val len = file.length()
            if (file.delete()) {
                totalBytes -= len
                remainingFiles--
            }
        }
    }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format(Locale.ROOT, "%02x", b))
        }
        return sb.toString()
    }

    companion object {
        private const val MAX_CACHE_BYTES = 120L * 1024 * 1024
        private const val MAX_CACHE_FILES = 48
        private const val STALE_TEMP_AGE_MS = 5 * 60 * 1000L
    }
}
