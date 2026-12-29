package com.alananasss.kittytune.data.release

import com.alananasss.kittytune.core.BoundedCache
import com.alananasss.kittytune.data.network.MobileApiPlaylist
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.ui.player.child
import com.alananasss.kittytune.ui.player.rows
import com.alananasss.kittytune.ui.player.text
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** When it comes out, in milliseconds, or null once it is out: SoundCloud gives the date in seconds. */
internal fun Playlist.dropsAt(now: Long): Long? = releaseCountdown?.takeIf { it > 0 }?.times(1000)?.takeIf { it > now }

/**
 * The release SoundCloud puts at the top of an artist's profile: one that is announced, or the latest one. It comes in the
 * page's "embedded" layout, as a `single_new_release` section naming a playlist of the answer's `entities`.
 */
internal fun JsonObject.featuredReleases(): List<Playlist> {
    val entities = child("entities") ?: return emptyList()
    return rows("sections").filter { it.text("type") == "single_new_release" }.mapNotNull { section ->
        val entity = section.child("data")?.text("result")?.let(entities::child) ?: return@mapNotNull null
        runCatching { Gson().fromJson(entity.child("data"), MobileApiPlaylist::class.java)?.toDomainPlaylist() }.getOrNull()
    }.distinctBy { it.id }
}

internal fun embeddedProfileUrl(userId: Long, now: Date = Date()): String {
    fun encoded(value: String) = URLEncoder.encode(value, "UTF-8")
    return "https://api-mobile.soundcloud.com/search/query?q=" + encoded("soundcloud:users:$userId") +
        "&layout=" + encoded("soundcloud:layouts:user_profile_embedded") + "&version=v10" +
        "&device_time=" + encoded(SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(now))
}

internal object ArtistReleases {
    private const val FRESH_MS = 5 * 60_000L
    private val known = BoundedCache<Long, Pair<Long, List<Playlist>>>(32)

    /** What was read before, so that a profile opened again does not move once drawn. */
    fun peek(userId: Long): List<Playlist> = known[userId]?.second.orEmpty()

    suspend fun of(userId: Long, api: SoundCloudApi, now: Long = System.currentTimeMillis()): List<Playlist> {
        known[userId]?.let { (at, releases) -> if (now - at < FRESH_MS) return releases }
        return api.getJson(embeddedProfileUrl(userId)).featuredReleases().also { known[userId] = now to it }
    }
}
