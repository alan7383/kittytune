package com.alananasss.kittytune.domain

import com.alananasss.kittytune.data.spotify.SpotifyRepository

/**
 * Resolves where tapping a playlist's creator name should navigate.
 *
 * A playlist's creator is not necessarily an identity the app can open. The Spotify
 * community-playlist header is built as
 * `User(id = 0L, username = <owner name>, avatarUrl = <cover>)`: no `urn`, no
 * `permalink`, no numeric id. Routing on that name produced `profile:<name>`, and
 * the profile screen resolved it by searching Spotify for an artist of that name,
 * which opened an unrelated verified profile with its own listener count.
 *
 * The rule is therefore that a link needs a real identifier. A bare name yields
 * null, and the caller renders plain text instead of a link that guesses.
 *
 * Mirrors the desktop, which gates the same header block on `id > 0` and leaves the
 * name as non-interactive text otherwise.
 */
fun playlistCreatorNavId(creator: User?): String? {
    if (creator == null) return null

    val rawUrn = creator.urn
    if (!rawUrn.isNullOrBlank()) {
        when {
            rawUrn.startsWith("spotify:artist:", ignoreCase = true) -> {
                val artistId = SpotifyRepository.extractId(rawUrn)
                return if (artistId.isBlank()) null else "spotify_artist:$artistId"
            }
            rawUrn.startsWith("spotify:user:", ignoreCase = true) -> return null
            rawUrn.startsWith("deezer:artist:", ignoreCase = true) ||
                rawUrn.startsWith("tidal:artist:", ignoreCase = true) ||
                rawUrn.startsWith("qobuz:artist:", ignoreCase = true) ||
                rawUrn.startsWith("youtube:artist:", ignoreCase = true) -> {
                val tail = rawUrn.substringAfterLast(':')
                return if (tail.isBlank() || tail == "0") null else rawUrn
            }
            rawUrn.startsWith("vk:artist:", ignoreCase = true) ||
                rawUrn.startsWith("vk:user:", ignoreCase = true) -> return "profile:$rawUrn"
        }
    }

    // Any provider that exposes a real numeric id is safe to open directly.
    if (creator.id > 0L) return "profile:${creator.id}"

    // Name-only: not resolvable, so not linkable.
    return null
}