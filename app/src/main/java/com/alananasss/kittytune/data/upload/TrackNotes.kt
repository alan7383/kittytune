package com.alananasss.kittytune.data.upload

import com.alananasss.kittytune.KittyTuneApp
import com.google.gson.Gson
import java.io.File

/** What a deleted track said of itself, kept in case it is wanted again. The sound is not kept. */
data class SavedTrack(val id: Long = 0, val savedAtMs: Long = 0, val track: UploadMetadata = UploadMetadata())

/** What stays on this device for the next uploads: the template, and the details of deleted tracks. */
class TrackNotes(private val folder: File) {
    private val gson = Gson()
    private val templateFile = File(folder, "template.json")
    private val deletedFolder = File(folder, "deleted")

    fun template(): UploadMetadata? = read(templateFile, UploadMetadata::class.java)

    fun saveTemplate(track: UploadMetadata) = write(templateFile, gson.toJson(track.asTemplate()).toByteArray())

    /** The last deleted first. */
    fun deleted(): List<SavedTrack> = deletedFolder.listFiles { file -> file.extension == "json" }.orEmpty()
        .mapNotNull { read(it, SavedTrack::class.java) }.sortedByDescending { it.savedAtMs }

    fun keep(saved: SavedTrack, artwork: ByteArray?) {
        artwork?.let { write(File(deletedFolder, "${saved.id}.jpg"), it) }
        write(File(deletedFolder, "${saved.id}.json"), gson.toJson(saved).toByteArray())
    }

    fun artworkOf(id: Long): File? = File(deletedFolder, "$id.jpg").takeIf { it.isFile }

    fun forget(id: Long) {
        File(deletedFolder, "$id.json").delete()
        File(deletedFolder, "$id.jpg").delete()
    }

    private fun <T : Any> read(file: File, type: Class<T>): T? = if (!file.isFile) null else runCatching { gson.fromJson(file.readText(), type) }.getOrNull()

    /** Through another file, so that being cut in the middle never leaves half of one. */
    private fun write(file: File, bytes: ByteArray) {
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        part.writeBytes(bytes)
        if (!part.renameTo(file)) {
            file.delete()
            check(part.renameTo(file)) { "could not write ${file.name}" }
        }
    }

    companion object {
        val here: TrackNotes by lazy { TrackNotes(File(KittyTuneApp.instance.filesDir, "studio")) }
    }
}

/** What an artist writes again on each upload, without what belongs to one track alone. */
fun UploadMetadata.asTemplate(): UploadMetadata = forNextFile().copy(
    releaseDate = "", isScheduled = false, scheduledDateEpochMs = null, scheduledTimezone = null,
)

/** What the files of a series share: all but what names one of them. */
fun UploadMetadata.forNextFile(): UploadMetadata = copy(
    title = "", permalink = "", caption = "", isrc = "", iswc = "", upcOrEan = "", releaseTitle = "",
    snippetStartSeconds = null, snippetEndSeconds = null, amplify = false,
)

/** [current] with [add] and without [remove], whatever their case, within what SoundCloud takes. */
fun editedTags(current: List<String>, add: List<String>, remove: List<String>): List<String> {
    fun List<String>.has(tag: String) = any { it.equals(tag, ignoreCase = true) }
    val kept = current.filterNot { remove.has(it) }
    return add.filterNot { remove.has(it) }.fold(kept) { all, tag -> if (all.has(tag) || all.size >= MAX_TAGS) all else all + tag }
}

/** "a, #b,, c" as three tags. */
fun typedTags(typed: String): List<String> = typed.split(",").map { it.trim().removePrefix("#").trim() }.filter { it.isNotBlank() }.distinct()
