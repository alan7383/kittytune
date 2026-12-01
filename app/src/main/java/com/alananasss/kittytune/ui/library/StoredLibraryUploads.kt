package com.alananasss.kittytune.ui.library

import com.alananasss.kittytune.domain.Track
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal data class LibraryUploadsSnapshot(
    @SerializedName("session") val session: String,
    @SerializedName("tracks") val tracks: List<Track>,
)

/** Called only by the serial IO cache worker. The new file is authoritative, even when empty. */
internal class StoredLibraryUploads(
    private val file: File,
    private val gson: Gson,
    private val readLegacy: () -> String?,
    private val removeLegacy: () -> Unit,
    private val onMigrationFailure: (Exception) -> Unit,
    private val currentSession: () -> String,
) {
    private val temporary = File(file.path + ".tmp")

    fun read(): LibraryUploadsSnapshot {
        val session = currentSession()
        if (file.exists()) {
            val stored = file.reader(Charsets.UTF_8).use {
                gson.fromJson(it, LibraryUploadsSnapshot::class.java)
            }
            if (stored?.session == session) {
                val complete = stored.copy(tracks = stored.tracks.filterNotNull())
                // A previous process may have stopped before removing the legacy preference.
                removeLegacy()
                return complete
            }
        }
        val legacy = readLegacy() ?: return LibraryUploadsSnapshot(session, emptyList())
        val tracks = gson.fromJson<Array<Track>>(legacy, Array<Track>::class.java)?.filterNotNull().orEmpty()
        val snapshot = LibraryUploadsSnapshot(session, tracks)
        try { write(snapshot) } catch (e: Exception) { onMigrationFailure(e) }
        return snapshot
    }

    fun write(snapshot: LibraryUploadsSnapshot) {
        try {
            FileOutputStream(temporary).use { output ->
                val writer = OutputStreamWriter(output, Charsets.UTF_8)
                gson.toJson(snapshot, writer)
                writer.flush()
                output.fd.sync()
            }
            // Same-directory replacement on Android's internal filesystem (API 26+).
            // If atomic replacement is unavailable, fail rather than delete the previous cache.
            Files.move(temporary.toPath(), file.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            temporary.delete()
            throw e
        }
        // Never delete the only valid copy before the atomic file has been committed.
        if (snapshot.session == currentSession()) removeLegacy()
    }
}
