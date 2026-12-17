package com.alananasss.kittytune

import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.discord.DiscordAnonymousClock
import com.alananasss.kittytune.data.discord.DiscordBrowsing
import com.alananasss.kittytune.data.discord.DiscordPresenceOption
import com.alananasss.kittytune.data.discord.buildDiscordBrowsingPresence
import com.alananasss.kittytune.data.discord.buildDiscordTrackPresence
import com.alananasss.kittytune.data.discord.discordBrowsingPage
import com.alananasss.kittytune.data.discord.summarizeDiscordEffects
import com.alananasss.kittytune.data.local.DiscordStatusDisplay
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.player.AudioEffectsState
import com.alananasss.kittytune.ui.player.EqualizerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscordPresencePortTest {
    private val track = Track(
        id = 10, title = "Example", artworkUrl = "https://example.invalid/cover.jpg",
        durationMs = 60_000L, user = User(1, "Artist", null), permalinkUrl = "https://example.invalid/song",
    )
    private val opts = DiscordPresenceOption.entries.toSet() - DiscordPresenceOption.ANONYMOUS
    private val invite = "Join" to "https://example.invalid/live"

    private fun build(source: Track, playing: Boolean = true, enabled: Set<DiscordPresenceOption> = opts) =
        buildDiscordTrackPresence(
            source, "Favorites", playing, 10_000L, 60_000L, 2f, DiscordStatusDisplay.ACTIVITY, enabled,
            invite, "Earrape", "Paused", "Listen", nowMs = 80_000L,
        )

    @Test fun timestampsFollowPlaybackSpeedAndDisappearanceOnPause() {
        val playing = build(track)
        assertEquals(75_000L, playing.startMs)
        assertEquals(105_000L, playing.endMs)
        assertEquals("by Artist · Paused", build(track, playing = false).state)
        assertNull(build(track, playing = false).startMs)
        assertNull(build(track, enabled = opts - DiscordPresenceOption.TIMESTAMPS).endMs)
    }

    @Test fun privateTracksAndDevicePathsStayOutOfDiscord() {
        val privateTrack = build(track.copy(sharing = "private", secretToken = "private-demo"))
        assertNull(privateTrack.artworkUrl)
        assertEquals(listOf(invite), privateTrack.buttons)

        val local = build(track.copy(artworkUrl = "/data/cover.jpg", permalinkUrl = "https://user:pass@example.invalid/song"))
        assertNull(local.artworkUrl)
        assertEquals(listOf(invite), local.buttons)
    }

    @Test fun switchingIndividualFieldsOffKeepsListenAlongIndependent() {
        val limited = build(track, enabled = opts - DiscordPresenceOption.COVER - DiscordPresenceOption.TRACK_LINK - DiscordPresenceOption.EFFECTS)
        assertNull(limited.artworkUrl)
        assertEquals(listOf(invite), limited.buttons)
        assertEquals("Favorites", limited.artworkDescription)
        assertEquals("Earrape", summarizeDiscordEffects(AudioEffectsState(isEarrapeEnabled = true), EqualizerState()))
        assertEquals("Pitch 0.85x", summarizeDiscordEffects(AudioEffectsState(fixedPitch = 0.85f), EqualizerState()))
        assertEquals(
            "1.1x (Pitch 0.85x)",
            summarizeDiscordEffects(AudioEffectsState(speed = 1.1f, fixedPitch = 0.85f), EqualizerState()),
        )
        assertEquals(
            "1.2x (Pitch Lock)",
            summarizeDiscordEffects(AudioEffectsState(speed = 1.2f, fixedPitch = 1f), EqualizerState()),
        )
    }

    @Test fun browsingUsesTheActualAndroidPageAndOnlyPlainOptedInSearchText() {
        val page = discordBrowsingPage("home", searching = true, lyricsOpen = false, equalizerOpen = false)!!
        assertEquals(R.string.nav_search, page)
        assertNull(discordBrowsingPage("discord_login", false, false, false))
        val browsing = DiscordBrowsing(page, "a song title", 5_000L)
        val displayed = buildDiscordBrowsingPresence("Search", browsing, opts, DiscordStatusDisplay.ACTIVITY, "Browsing")
        assertEquals("a song title", displayed.state)
        val hidden = buildDiscordBrowsingPresence("Search", browsing, opts - DiscordPresenceOption.SEARCH_QUERY, DiscordStatusDisplay.ACTIVITY, "Browsing")
        assertEquals("Browsing", hidden.state)
        val privateSearch = buildDiscordBrowsingPresence("Search", browsing.copy(searchQuery = "https://example.invalid/private"), opts, DiscordStatusDisplay.ACTIVITY, "Browsing")
        assertEquals("Browsing", privateSearch.state)
    }

    @Test fun statusDisplayModesSetProperStatusDisplayTypeAndDetails() {
        val artistMode = buildDiscordTrackPresence(
            track, null, true, 0L, 60_000L, 1f, DiscordStatusDisplay.ARTIST, opts,
            null, null, "Paused", "Listen",
        )
        assertEquals(1, artistMode.statusDisplayType)
        assertEquals("KittyTune", artistMode.name)
        assertEquals("Example", artistMode.details)
        assertEquals("Artist", artistMode.state)

        val songMode = buildDiscordTrackPresence(
            track, null, true, 0L, 60_000L, 1f, DiscordStatusDisplay.SONG, opts,
            null, null, "Paused", "Listen",
        )
        assertEquals(2, songMode.statusDisplayType)
        assertEquals("Example", songMode.details)
        assertEquals("by Artist", songMode.state)

        val scMode = buildDiscordTrackPresence(
            track, null, true, 0L, 60_000L, 1f, DiscordStatusDisplay.SOUNDCLOUD, opts,
            null, null, "Paused", "Listen",
        )
        assertEquals(1, scMode.statusDisplayType)
        assertEquals("SoundCloud", scMode.name)
        assertEquals("Example — Artist", scMode.details)
        assertEquals("SoundCloud", scMode.state)
    }

    @Test fun anonymousModeHidesMetadataAndTracksElapsedListeningTime() {
        val clock = DiscordAnonymousClock()
        assertEquals(90_000L, clock.startTimestampMs(90_000L))
        clock.onPaused(100_000L)
        assertEquals(140_000L, clock.startTimestampMs(150_000L))
        assertEquals(140_000L, clock.startTimestampMs(165_000L))

        val anonOpts = opts + DiscordPresenceOption.ANONYMOUS
        val active = buildDiscordTrackPresence(
            track, "Secret Album", true, 30_000L, 60_000L, 1f, DiscordStatusDisplay.SONG, anonOpts,
            invite, "Bass Boost", "Paused", "Listen", anonymousStartMs = 140_000L, nowMs = 165_000L,
        )
        assertEquals("KittyTune", active.name)
        assertEquals(0, active.statusDisplayType)
        assertEquals("Listening to music", active.details)
        assertEquals("Anonymous mode", active.state)
        assertEquals("KittyTune", active.artworkDescription)
        assertNull(active.artworkUrl)
        assertTrue(active.buttons.isEmpty())
        assertEquals(140_000L, active.startMs)
        assertNull(active.endMs)

        val browsing = DiscordBrowsing(R.string.nav_search, "secret query", 5_000L)
        val anonBrowse = buildDiscordBrowsingPresence("Search", browsing, anonOpts, DiscordStatusDisplay.ARTIST, "Browsing")
        assertFalse(anonBrowse.details.contains("Search"))
        assertFalse(anonBrowse.state.contains("secret"))
        assertEquals("Listening to music", anonBrowse.details)
        assertEquals(5_000L, anonBrowse.startMs)
    }
}
