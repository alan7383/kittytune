package com.alananasss.kittytune.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val LOCAL_MEDIA_DIRECTORY_MIME = "vnd.android.document/directory"

internal data class LocalMediaTreeEntry(val id: String, val name: String?, val mime: String, val revision: String? = null)

private val localAudioExtensions = setOf("mp3", "flac", "wav", "m4a", "aac", "ogg", "wma", "opus", "amr", "mp4")

internal fun isLocalAudioDocument(name: String?, mime: String?): Boolean =
    mime?.startsWith("audio/") == true || name?.substringAfterLast('.', "")?.lowercase() in localAudioExtensions

/**
 * Iterative depth-first enumeration using a single projected listing per directory.
 * A null listing means the caller must fall back, not silently use a partial tree.
 */
internal suspend fun collectLocalMediaTree(
    root: String,
    children: (String) -> List<LocalMediaTreeEntry>?,
): List<LocalMediaTreeEntry>? {
    val context = currentCoroutineContext()
    context.ensureActive()
    val seenFolders = hashSetOf(root)
    val stack = ArrayDeque<Iterator<LocalMediaTreeEntry>>()
    stack.addLast((children(root) ?: return null).iterator())
    val audio = ArrayList<LocalMediaTreeEntry>()
    while (stack.isNotEmpty()) {
        context.ensureActive()
        val frame = stack.last()
        if (!frame.hasNext()) {
            stack.removeLast()
            continue
        }
        val entry = frame.next()
        if (entry.mime == LOCAL_MEDIA_DIRECTORY_MIME) {
            if (seenFolders.add(entry.id)) {
                stack.addLast((children(entry.id) ?: return null).iterator())
            }
        } else if (isLocalAudioDocument(entry.name, entry.mime)) {
            audio.add(entry)
        }
    }
    return audio
}


internal fun importRevision(size: Long, modified: Long): String? =
    if (size > 0 && modified > 0) "$size:$modified" else null
