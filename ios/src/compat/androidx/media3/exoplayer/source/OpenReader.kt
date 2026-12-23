package androidx.media3.exoplayer.source

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import java.io.IOException

/** Finds out what an address holds and opens it; [locked] is told of a protected playlist, which cannot be read. */
internal fun openReader(data: DataSource.Factory, uri: Uri, startUs: Long, opened: (Feed) -> Unit = {}, resolved: (Uri) -> Unit = {}, locked: (String, HlsMediaPlaylist) -> Reader?): Reader? {
    val made = Feed(data, uri).also { opened(it); it.open(0) }
    try {
        val head = made.peek(7)
        val found = made.resolved ?: uri; resolved(found)
        if (head.decodeToString() == "#EXTM3U") {
            val text = java.io.ByteArrayOutputStream(); while (true) text.write(made.some() ?: break); made.close()
            var list = HlsPlaylistParser().parse(found, java.io.ByteArrayInputStream(text.toByteArray())); var address = found
            if (list is HlsMultivariantPlaylist) { address = list.variants.maxByOrNull { it.bitrate }?.url ?: throw IOException("Empty playlist"); list = HlsPlaylistParser().parse(address, java.io.ByteArrayInputStream(data.all(address))) }
            list as HlsMediaPlaylist
            return if (list.segments.any { it.drmInitData != null }) locked(address.toString(), list) else HlsReader(data, list, startUs)
        }
        // The system reads every kind of file but Ogg.
        if ((found.scheme == "file" || found.scheme == null) && !head.decodeToString().startsWith("OggS")) { made.close(); return FileReader(found.path ?: throw IOException("No file: $found"), startUs) }
        return reader(made, startUs)
    } catch (e: Throwable) { made.close(); throw e }
}
