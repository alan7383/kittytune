package com.alananasss.kittytune.wear.playback

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.alananasss.kittytune.wear.common.WearQueue
import com.alananasss.kittytune.wear.common.WearTrack
import com.alananasss.kittytune.wear.data.PhoneRequests
import java.io.File
import kotlinx.serialization.encodeToString

private const val EXTRA_REF = "ref"
private const val EXTRA_LIKED = "liked"
private const val EXTRA_ARTWORK = "artwork"

/** A song of the watch's queue. It has no address: its audio is asked for when its turn comes. */
internal fun WearTrack.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setDurationMs(durationMs.takeIf { it > 0 })
            // The system's own media controls can only read the web.
            .setArtworkUri(artworkUrl?.takeIf { it.startsWith("http") }?.toUri())
            .setExtras(Bundle().apply {
                putString(EXTRA_REF, ref)
                putBoolean(EXTRA_LIKED, isLiked)
                putString(EXTRA_ARTWORK, artworkUrl)
            })
            .build()
    )
    .build()

internal fun MediaItem.toWearTrack(): WearTrack {
    val extras = mediaMetadata.extras ?: Bundle.EMPTY
    return WearTrack(
        id = mediaId.toLongOrNull() ?: 0L,
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString().orEmpty(),
        artworkUrl = extras.getString(EXTRA_ARTWORK),
        durationMs = mediaMetadata.durationMs ?: 0L,
        isLiked = extras.getBoolean(EXTRA_LIKED),
        ref = extras.getString(EXTRA_REF).orEmpty(),
    )
}

/** What was playing on the watch, for the next time it is asked to play. */
internal class WatchQueueStore(directory: File) {
    private val file = File(directory, "watch_queue.json")

    fun read(): WearQueue? = runCatching { PhoneRequests.json.decodeFromString<WearQueue>(file.readText()) }
        .getOrNull()?.takeIf { it.index in it.tracks.indices }

    fun write(queue: WearQueue) {
        runCatching {
            // Written aside first: a watch that runs out of battery must not leave half a queue.
            val next = File(file.path + ".new")
            next.writeText(PhoneRequests.json.encodeToString(queue))
            next.renameTo(file)
        }
    }
}
