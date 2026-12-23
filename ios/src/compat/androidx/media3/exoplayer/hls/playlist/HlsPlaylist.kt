package androidx.media3.exoplayer.hls.playlist

import android.net.Uri
import androidx.media3.common.DrmInitData
import java.io.IOException
import java.io.InputStream

abstract class HlsPlaylist(val baseUri: String, val text: String)
class HlsMultivariantPlaylist(baseUri: String, text: String, val variants: List<Variant>) : HlsPlaylist(baseUri, text) { class Variant(val url: Uri, val bitrate: Int) }
class HlsMediaPlaylist(baseUri: String, text: String, val segments: List<Segment>) : HlsPlaylist(baseUri, text) {
    class Segment(val url: String, val initializationUrl: String?, val durationUs: Long, val relativeStartTimeUs: Long, val drmInitData: DrmInitData?)
}

class HlsPlaylistParser {
    fun parse(uri: Uri, input: InputStream): HlsPlaylist {
        val text = input.readBytes().decodeToString().removePrefix("\uFEFF")
        if (!text.trimStart().startsWith("#EXTM3U")) throw IOException("Not a playlist: $uri")
        val base = uri.toString(); val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        fun attribute(line: String, name: String) = Regex("[:,]$name=(?:\"([^\"]*)\"|([^,]*))").find(line)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
        if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) return HlsMultivariantPlaylist(base, text, lines.mapIndexedNotNull { i, line ->
            if (!line.startsWith("#EXT-X-STREAM-INF")) null else lines.drop(i + 1).firstOrNull { !it.startsWith("#") }?.let { HlsMultivariantPlaylist.Variant(Uri.parse(resolve(base, it)), attribute(line, "BANDWIDTH")?.toIntOrNull() ?: 0) }
        })
        var key: DrmInitData? = null; var map: String? = null; var length = 0L; var start = 0L
        val segments = ArrayList<HlsMediaPlaylist.Segment>()
        for (line in lines) when {
            line.startsWith("#EXT-X-KEY") -> when {
                attribute(line, "METHOD") == "NONE" -> key = null
                attribute(line, "URI")?.startsWith("skd://") == true -> key = DrmInitData(attribute(line, "URI")!!)
            }
            line.startsWith("#EXT-X-MAP") -> map = attribute(line, "URI")?.let { resolve(base, it) }
            line.startsWith("#EXTINF:") -> length = ((line.substringAfter(':').substringBefore(',').toDoubleOrNull() ?: 0.0) * 1_000_000).toLong()
            !line.startsWith("#") -> { segments += HlsMediaPlaylist.Segment(resolve(base, line), map, length, start, key); start += length; length = 0 }
        }
        return HlsMediaPlaylist(base, text, segments)
    }
    companion object {
        fun resolve(base: String, reference: String): String = when {
            Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(reference) -> reference
            reference.startsWith("//") -> base.substringBefore(':') + ":" + reference
            reference.startsWith("/") -> Regex("^[^:]+://[^/?#]*").find(base)?.value.orEmpty() + reference
            else -> base.substringBefore('?').substringBefore('#').substringBeforeLast('/') + "/" + reference
        }
    }
}
