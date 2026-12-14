package com.alananasss.kittytune.data

import java.net.URI
import java.net.URLDecoder

internal data class YouTubeLink(val videoId: String?, val playlistId: String?) {
    companion object {
        fun parse(value: String): YouTubeLink? = runCatching {
            val uri = URI(value)
            val host = uri.host?.lowercase() ?: return null
            if (host != "youtu.be" && host != "youtube.com" && !host.endsWith(".youtube.com")) return null
            val query = uri.rawQuery.orEmpty().split('&').mapNotNull {
                val parts = it.split('=', limit = 2)
                if (parts.size == 2) parts[0] to URLDecoder.decode(parts[1], "UTF-8") else null
            }.toMap()
            val trimmedPath = uri.path.orEmpty().trimEnd('/')
            val video = if (host == "youtu.be") uri.path.trim('/').substringBefore('/') else query["v"]
                ?: trimmedPath.takeIf { it.startsWith("/shorts/") || it.startsWith("/embed/") }?.substringAfterLast('/')
            val validVideo = video?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
            val playlist = query["list"]?.takeIf { it.matches(Regex("[A-Za-z0-9_-]+")) }
            if (validVideo == null && playlist == null) null else YouTubeLink(validVideo, playlist)
        }.getOrNull()
    }
}
