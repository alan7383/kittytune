package com.alananasss.kittytune.data

/** One stretch of bytes an HLS playlist needs; a [length] of -1 is the whole address. */
internal data class HlsPart(val url: String, val offset: Long = 0L, val length: Long = -1L)

internal object HlsParts {
    /**
     * Everything the media playlist [text] needs to play, or null when that cannot be told or a key is needed:
     * a list of qualities, a stream still going, or protected audio.
     */
    fun of(text: String, resolve: (String) -> String): List<HlsPart>? {
        if (!text.trimStart().startsWith("#EXTM3U")) return null
        val parts = mutableListOf<HlsPart>()
        var range: String? = null
        var ended = false
        var rangeEnd = 0L
        fun part(uri: String, bytes: String?): HlsPart {
            val url = resolve(uri)
            if (bytes == null) return HlsPart(url)
            val length = bytes.substringBefore('@').toLong()
            val offset = bytes.substringAfter('@', "").toLongOrNull() ?: rangeEnd
            rangeEnd = offset + length
            return HlsPart(url, offset, length)
        }
        for (line in text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }) {
            when {
                line.startsWith("#EXT-X-STREAM-INF") -> return null
                line.startsWith("#EXT-X-KEY") && "METHOD=NONE" !in line -> return null
                line.startsWith("#EXT-X-MAP") -> parts += part(quoted(line, "URI") ?: return null, quoted(line, "BYTERANGE"))
                line.startsWith("#EXT-X-BYTERANGE:") -> range = line.substringAfter(':')
                line.startsWith("#EXT-X-ENDLIST") -> ended = true
                !line.startsWith("#") -> {
                    parts += part(line, range)
                    range = null
                }
            }
        }
        return parts.takeIf { ended && it.isNotEmpty() }
    }

    private fun quoted(line: String, name: String): String? =
        Regex("[:,]$name=\"([^\"]*)\"").find(line)?.groupValues?.get(1)
}
