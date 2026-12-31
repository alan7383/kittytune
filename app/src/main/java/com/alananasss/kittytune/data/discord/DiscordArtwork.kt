package com.alananasss.kittytune.data.discord

import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.isDefaultAvatar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Finds a cover Discord can load. Discord fetches it from the web itself, so a downloaded song's cover, a file
 * on this device, shows nothing there, and neither does the address of a cover the artist has replaced since.
 */
internal class DiscordArtwork(
    /** Whether the address answers with an image; null when that could not be checked. */
    private val loads: suspend (String) -> Boolean?,
    /** The track as SoundCloud has it now. */
    private val current: suspend (Long) -> Track?,
    /** The web address saved with a song of another service. */
    private val saved: suspend (Long) -> String?,
) {
    private val found = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > MAX_KNOWN
    }

    suspend fun resolve(track: Track): String? {
        if (!track.isPublic()) return null
        val key = "${track.source}:${track.id}:${track.artworkUrl}:${track.user?.avatarUrl}"
        synchronized(found) { found[key] }?.let { return it }

        var unchecked: String? = null
        var answered = true
        suspend fun firstThatLoads(urls: List<String>): String? {
            for (url in urls) when (loads(url)) {
                true -> return url
                null -> if (unchecked == null) unchecked = url
                false -> Unit
            }
            return null
        }

        val url = firstThatLoads(coversOf(track))
            ?: if (track.id > 0 && (track.source.isNullOrBlank() || track.source == "soundcloud")) {
                val now = quietly { current(track.id) }
                answered = now != null
                // A downloaded copy does not say whether the track is private; SoundCloud does.
                if (now?.isPublic() == false) return null
                now?.let { firstThatLoads(coversOf(it) + avatarOf(it)) }
            } else {
                firstThatLoads(coverForms(quietly { saved(track.id) }))
            }
            ?: firstThatLoads(avatarOf(track))
        // The artist's picture only stands in for good once SoundCloud said there is no cover.
        if (url != null && answered) synchronized(found) { found[key] = url }
        return url ?: unchecked
    }

    private suspend fun <T> quietly(block: suspend () -> T?): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val MAX_KNOWN = 200

        /** Discord refuses the whole activity when the address of its image is longer. */
        const val MAX_URL_LENGTH = 300

        /** The cover the track itself names, unchecked. */
        fun named(track: Track): String? = if (track.isPublic()) (coversOf(track) + avatarOf(track)).firstOrNull() else null

        private fun Track.isPublic() = !sharing.equals("private", ignoreCase = true) && secretToken.isNullOrBlank()

        private fun coversOf(track: Track) = coverForms(track.artworkUrl)

        private fun avatarOf(track: Track) = coverForms(track.user?.avatarUrl?.takeUnless { it.isDefaultAvatar() })

        /** [url] in the size wanted first, then in the ones that exist when that one does not. */
        private fun coverForms(url: String?): List<String> {
            if (url.isNullOrBlank() || "picsum.photos" in url) return emptyList()
            val sized = url.replace("{size}", "t500x500").replace("{format}", "t500x500")
            val forms = when {
                "sndcdn.com" in sized -> listOf(sized.replace("-large.", "-t500x500."), sized)
                "ytimg.com" in sized -> listOf(sized, sized.replace("maxresdefault.", "hqdefault.").replace("sddefault.", "hqdefault."))
                else -> listOf(sized)
            }
            return forms.mapNotNull(::webAddress).distinct()
        }

        private fun webAddress(text: String): String? = text.toHttpUrlOrNull()
            ?.takeIf { url ->
                url.username.isEmpty() && url.password.isEmpty() &&
                    url.queryParameterNames.none { it.equals("secret_token", ignoreCase = true) }
            }
            ?.toString()?.takeIf { it.length <= MAX_URL_LENGTH }

        /** Asks the image's server, reading no more than its answer's headers. */
        suspend fun loads(client: OkHttpClient, url: String): Boolean? = withContext(Dispatchers.IO) {
            val quick = client.newBuilder().callTimeout(5, TimeUnit.SECONDS).build()
            fun code(request: Request.Builder) = quick.newCall(request.build()).execute().use { it.code }
            try {
                val head = code(Request.Builder().url(url).head())
                // Some servers only answer a real request.
                when (if (head in 200..299) head else code(Request.Builder().url(url))) {
                    in 200..299 -> true
                    400, 401, 403, 404, 410, 451 -> false
                    else -> null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }
}
