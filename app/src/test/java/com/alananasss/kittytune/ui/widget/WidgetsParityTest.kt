package com.alananasss.kittytune.ui.widget

import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.home.HomeItemNote
import com.alananasss.kittytune.ui.home.HomeSection
import com.alananasss.kittytune.ui.home.SectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for SoundCloud parity Android widgets: LikesWidget grid sizing,
 * CommunityWidget weighted source extraction/deduplication/domain mapping, and
 * artwork URL template normalization.
 */
class WidgetsParityTest {

    private fun track(id: Long, title: String = "Track $id", artist: String = "Artist $id") = Track(
        id = id,
        title = title,
        artworkUrl = "https://i1.sndcdn.com/artworks-000$id-large.jpg",
        durationMs = 195_000L,
        user = User(id = 10_000L + id, username = artist, avatarUrl = "https://i1.sndcdn.com/avatars-000$id-large.jpg"),
        permalinkUrl = "https://soundcloud.com/artist-$id/track-$id",
    )

    @Test
    fun likesWidget_gridLayout_adaptsAcrossWidgetSizes() {
        // Small compact width (<= 190dp -> compact header, 1 row)
        val (narrowCols, narrowRows, _) = LikesWidget.computeGridLayout(160.dp, 140.dp, trackCount = 10)
        assertEquals(1, narrowRows)
        assertTrue(narrowCols >= 2)

        // Medium wide 1-row bar
        val (wideCols, wideRows, wideTile) = LikesWidget.computeGridLayout(320.dp, 130.dp, trackCount = 10)
        assertEquals(1, wideRows)
        assertTrue(wideCols >= 4)
        assertTrue(wideTile >= 36.dp)

        // Tall 2-row 5x2 showcase when height >= 205dp and trackCount >= 6
        val (tallCols, tallRows, tallTile) = LikesWidget.computeGridLayout(340.dp, 230.dp, trackCount = 10)
        assertEquals(2, tallRows)
        assertTrue(tallCols in 3..5)
        assertTrue(tallTile >= 48.dp)

        // Fewer than 6 likes stays single-row even if tall
        val (_, sparseRows, _) = LikesWidget.computeGridLayout(340.dp, 230.dp, trackCount = 4)
        assertEquals(1, sparseRows)
    }

    @Test
    fun communityRepo_sourceUrnLookup_mapsAllThreeSections() {
        assertEquals(
            CommunityWidgetRepo.Source.HOT_FOR_YOU,
            CommunityWidgetRepo.Source.fromSectionUrn("soundcloud:sections:home-hot-for-you"),
        )
        assertEquals(
            CommunityWidgetRepo.Source.LIKED_BY_CREW,
            CommunityWidgetRepo.Source.fromSectionUrn("soundcloud:sections:home-liked-by-your-crew"),
        )
        assertEquals(
            CommunityWidgetRepo.Source.TRENDING_BY_GENRE,
            CommunityWidgetRepo.Source.fromSectionUrn("soundcloud:sections:home-trending-by-genre"),
        )
        assertNull(CommunityWidgetRepo.Source.fromSectionUrn("soundcloud:sections:unrelated"))
        assertNull(CommunityWidgetRepo.Source.fromSectionUrn(null))
    }

    @Test
    fun communityRepo_extractTracks_enforcesWeightsDedupAndFriendLabels() {
        val sections = listOf(
            HomeSection(
                title = "Hot For You",
                urn = "soundcloud:sections:home-hot-for-you",
                content = listOf(track(101), track(102)),
                type = SectionType.TRACKS_ROW,
                notes = listOf(HomeItemNote(text = "Based on tracks you played"), null),
            ),
            HomeSection(
                title = "Liked by friends",
                urn = "soundcloud:sections:home-liked-by-your-crew",
                // Include duplicate 101 to verify dedup keeps first section's entry and skips 101 here.
                content = listOf(track(101), track(201), track(202), track(203), track(204), track(205), track(206)),
                type = SectionType.TRACKS_ROW,
                notes = listOf(null, null, HomeItemNote(text = "Crew pick"), null, null, null, null),
            ),
            HomeSection(
                title = "Trending",
                urn = "soundcloud:sections:home-trending-by-genre",
                content = listOf(track(205), track(301), track(302), track(303), track(304)),
                type = SectionType.TRACKS_ROW,
            ),
        )

        val extracted = CommunityWidgetRepo.extractTracks(
            sections = sections,
            pillText = { it.name },
            defaultContextText = { "default:${it.name}" },
            friendLikedLabel = { "Liked by $it" },
            friendLookup = { id -> if (id == 201L) "Alice" else null },
        )

        // 1 (Hot For You) + 5 (Liked By Crew) + 3 (Trending) = 9 unique tracks
        assertEquals(9, extracted.size)
        assertEquals(listOf(101L, 201L, 202L, 203L, 204L, 205L, 301L, 302L, 303L), extracted.map { it.trackId })

        // Verify context text precedence: friendLookup > noteText > defaultContextText
        assertEquals("Based on tracks you played", extracted[0].contextText)
        assertEquals("Liked by Alice", extracted[1].contextText)
        assertEquals("Crew pick", extracted[2].contextText)
        assertEquals("default:LIKED_BY_CREW", extracted[3].contextText)
        assertEquals("default:TRENDING_BY_GENRE", extracted[6].contextText)
    }

    @Test
    fun communityTrack_toDomainTrack_preservesFields() {
        val widgetTrack = CommunityWidgetRepo.CommunityWidgetTrack(
            trackId = 777L,
            title = "Midnight",
            artistName = "DJ Test",
            artworkUrl = "https://i1.sndcdn.com/art-large.jpg",
            contextText = "Liked by Bob",
            source = CommunityWidgetRepo.Source.LIKED_BY_CREW,
            sectionSubtitle = "Liked by friends",
            durationMs = 240_000L,
            permalinkUrl = "https://soundcloud.com/dj/midnight",
            artistId = 42L,
            artistAvatarUrl = "https://i1.sndcdn.com/av-large.jpg",
        )
        val domain = widgetTrack.toDomainTrack()
        assertEquals(777L, domain.id)
        assertEquals("Midnight", domain.title)
        assertEquals("DJ Test", domain.user?.username)
        assertEquals(42L, domain.user?.id)
        assertEquals(240_000L, domain.durationMs)
    }

    @Test
    fun artworkLoader_normalizeArtworkUrl_resolvesTemplatesAndLargeTokens() {
        assertEquals(
            "https://i1.sndcdn.com/art-t500x500.jpg",
            WidgetArtworkLoader.normalizeArtworkUrl("https://i1.sndcdn.com/art-{size}.jpg", "t500x500"),
        )
        assertEquals(
            "https://i1.sndcdn.com/art-t300x300.jpg",
            WidgetArtworkLoader.normalizeArtworkUrl("https://i1.sndcdn.com/art-large.jpg", "t300x300"),
        )
        assertEquals(
            "https://example.com/custom.png",
            WidgetArtworkLoader.normalizeArtworkUrl("https://example.com/custom.png", "t500x500"),
        )
    }

    @Test
    fun musicWidget_parseSpeedOptions_parsesAndIgnoresMalformed() {
        val parsed = MusicWidget.parseSpeedOptions("Nightcore:1.25|Slowed:0.8|bad|Empty:|NaN:abc")
        assertEquals(2, parsed.size)
        assertEquals(WidgetSpeedOption("Nightcore", 1.25f), parsed[0])
        assertEquals(WidgetSpeedOption("Slowed", 0.8f), parsed[1])
        assertTrue(MusicWidget.parseSpeedOptions("").isEmpty())
    }
}
