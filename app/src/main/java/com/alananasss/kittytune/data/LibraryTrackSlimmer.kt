package com.alananasss.kittytune.data

import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User

/**
 * Shrinks liked tracks before they are kept in memory for the whole session.
 *
 * Drops heavy per-track payload (`media` transcodings which expire within minutes anyway,
 * descriptions, tags, captions, waveform URLs) and interns repeated [User] / genre instances.
 */
class LibraryTrackSlimmer {
    private val users = HashMap<Long, User>()
    private val genres = HashMap<String, String>()

    fun slim(track: Track): Track = track.copy(
        user = intern(track.user),
        genre = track.genre?.let { genres.getOrPut(it) { it } },
        description = null,
        tagList = null,
        caption = null,
        waveformUrl = null,
        media = null,
        artists = null,
    )

    fun slimAll(tracks: List<Track>): List<Track> = tracks.map { slim(it) }

    private fun intern(user: User?): User? {
        val id = user?.id ?: return user
        return users.getOrPut(id) { user }
    }

    val internedArtistCount: Int get() = users.size
}
