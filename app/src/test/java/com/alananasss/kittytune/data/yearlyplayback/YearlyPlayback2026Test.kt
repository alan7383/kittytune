package com.alananasss.kittytune.data.yearlyplayback

import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.yearlyplayback.buildSlidePickerUi
import com.google.gson.JsonParser
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class YearlyPlayback2026Test {
    @Test fun liveStoryAndArchivesChooseTheirOwnQueries() {
        val fan = assertNotNull(YearlyPlaybackRepository.storyRequest(2026, YearlyPlaybackTarget.FAN, false))
        val creatorProbe = assertNotNull(YearlyPlaybackRepository.storyRequest(2026, YearlyPlaybackTarget.CREATOR, true))
        val archive = assertNotNull(YearlyPlaybackRepository.storyRequest(2025, YearlyPlaybackTarget.FAN, false))
        assertTrue(fan.query.contains("yearlyFanPlayback2026"))
        assertTrue(fan.query.contains("backgroundTracks"))
        assertEquals(mapOf("includeUpsell" to false), fan.variables)
        assertTrue(creatorProbe.query.contains("yearlyCreatorPlayback2026"))
        assertFalse(creatorProbe.query.contains("timeline"))
        assertTrue(archive.query.contains("yearlyFanPlayback2025"))
        assertFalse(archive.query.contains("includeUpsell"))
        assertNull(YearlyPlaybackRepository.storyRequest(2024, YearlyPlaybackTarget.FAN, false))
    }

    @Test fun parsesTheLiveStoryWithItsOwnAnimationTextAndPlaylist() {
        val response = JsonParser.parseString(
            """
            {
              "data": {
                "yearlyFanPlayback2026": {
                  "assets": [
                    {"assetId": "animation", "url": "https://example.com/2026.riv?version=1"},
                    {"assetId": "topArtistImage01", "url": "https://example.com/artist.jpg"}
                  ],
                  "timeline": [
                    {"__typename": "ArtboardItem", "artboardId": "topArtists", "durationMs": 6000,
                     "backgroundTrackId": null, "shareUrn": "soundcloud:tracks:42",
                     "textRuns": [{"key":"artist1","value":"Example artist"}],
                     "actions": [{"__typename":"TogglePlaylistLikeAction",
                                  "trigger":"cta1",
                                  "stateBinding":"cta1IsActive",
                                  "playlistUrn":"soundcloud:system-playlists:your-playback:7:2026"},
                                 {"__typename":"DeeplinkAction",
                                  "trigger":"openLink",
                                  "deeplink":"soundcloud://playlists/99"}]}
                  ]
                },
                "yearlyCreatorPlayback2026": null
              }
            }
            """.trimIndent(),
        ).asJsonObject

        val story = assertNotNull(YearlyPlaybackRepository.parseSoundCloudResponse(response, YearlyPlaybackTarget.FAN, 2026))
        val slide = story.blocks.single() as Block.ArtBoard
        assertEquals("https://example.com/2026.riv?version=1", story.riveAssetUrl)
        assertEquals("topArtistImage01", story.imageAssets.single().assetId)
        assertEquals("Example artist", slide.textRuns.single().value)
        assertEquals("soundcloud:tracks:42", slide.shareUrn)
        assertEquals("soundcloud:system-playlists:your-playback:7:2026", slide.playlistUrn)
        assertEquals(2, slide.actions.size)
        assertEquals(
            ArtboardAction.TogglePlaylistLike("cta1", "soundcloud:system-playlists:your-playback:7:2026", "cta1IsActive"),
            slide.actions[0]
        )
        assertEquals(ArtboardAction.Deeplink("openLink", "soundcloud://playlists/99"), slide.actions[1])
        assertTrue(YearlyPlaybackRepository.parseSoundCloudResponse(response, YearlyPlaybackTarget.CREATOR, 2026)!!.blocks.isEmpty())
    }

    @Test fun slidePickerBuildsActionsAcrossSlidesAndSkipsFinalPlaylistSlide() {
        val topTracks = Block.ArtBoard(
            artboardId = "topSongsList",
            durationMs = 8000,
            index = 1,
            backgroundTrack = null,
            textRuns = listOf(
                ArtBoardTextRun("trackName1", "First Song"),
                ArtBoardTextRun("artistName1", "Artist One")
            )
        )
        val topTracksPicker = assertNotNull(buildSlidePickerUi(topTracks, mapOf("topTrack01" to "https://img/1.jpg")))
        assertEquals(R.string.yearly_playback_pick_track, topTracksPicker.buttonLabelRes)
        assertEquals("First Song", topTracksPicker.tracks.single().title)
        assertEquals("https://img/1.jpg", topTracksPicker.tracks.single().artworkUrl)

        val topGenres = Block.ArtBoard(
            artboardId = "topGenres",
            durationMs = 8000,
            index = 3,
            backgroundTrack = ApiYearlyTrackStub(urn = "soundcloud:tracks:7", title = "Slide BGM", user = ApiYearlyUserStub(name = "DJ")),
            textRuns = listOf(ArtBoardTextRun("genre1", "HIP HOP"), ArtBoardTextRun("genre2", "ELECTRONIC"))
        )
        val genrePicker = assertNotNull(buildSlidePickerUi(topGenres, emptyMap()))
        assertEquals(R.string.yearly_playback_pick_genre, genrePicker.buttonLabelRes)
        assertEquals(listOf("HIP HOP", "ELECTRONIC"), genrePicker.tags.map { it.name })
        assertEquals("Slide BGM", genrePicker.backgroundTrackItem?.title)

        val finalSlide = Block.ArtBoard(
            artboardId = "personalPlaylist",
            durationMs = 15000,
            index = 9,
            backgroundTrack = null,
            playlistUrn = "soundcloud:system-playlists:your-playback:7:2026",
            actions = listOf(
                ArtboardAction.TogglePlaylistLike("cta1", "soundcloud:system-playlists:your-playback:7:2026", "cta1IsActive")
            )
        )
        assertNull(buildSlidePickerUi(finalSlide, emptyMap()))
    }
}
