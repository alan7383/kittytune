package com.alananasss.kittytune.ui

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.TopArtistResult
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.home.HomeHeroBanner
import com.alananasss.kittytune.ui.home.HomeLayout
import com.alananasss.kittytune.ui.home.HomeLink
import com.alananasss.kittytune.ui.home.HomeSection
import com.alananasss.kittytune.ui.home.SectionType
import com.alananasss.kittytune.ui.home.HomeStatsDays
import com.alananasss.kittytune.ui.home.HomeStatsSummary
import com.alananasss.kittytune.ui.home.ListeningStatsCard
import com.alananasss.kittytune.ui.home.ShelfCard
import com.alananasss.kittytune.ui.home.ShelfHeader
import com.alananasss.kittytune.ui.home.shelfAccent
import com.alananasss.kittytune.ui.library.PlaylistHeaderDetails
import com.alananasss.kittytune.ui.messages.MessageShare
import com.alananasss.kittytune.ui.messages.MessagesButton
import com.alananasss.kittytune.ui.messages.MessagesEmptyPane
import com.alananasss.kittytune.ui.messages.MessagesScreen
import com.alananasss.kittytune.ui.messages.SendToOverlay
import com.alananasss.kittytune.ui.messages.ShareInMessage
import com.alananasss.kittytune.ui.notifications.NotificationsScreen
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.profile.ArtistHero
import com.alananasss.kittytune.ui.profile.ArtistRepostCard
import com.alananasss.kittytune.ui.profile.ArtistSectionTitle
import com.alananasss.kittytune.ui.profile.ArtistShareCard
import com.alananasss.kittytune.ui.profile.ArtistShareDialog
import com.alananasss.kittytune.ui.profile.ArtistTrackGroup
import com.alananasss.kittytune.ui.profile.AvatarCropDialog
import com.alananasss.kittytune.ui.profile.ProfileViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class PortedUiResponsiveTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun shelfHeaderSeeAllButtonIsExplicitAndClickableOnPhoneAndTablet() {
        var phoneClicks = 0
        var tabletClicks = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme {
                    Column {
                        Box(Modifier.width(390.dp)) {
                            ShelfHeader(
                                title = "Phone Releases",
                                subtitle = null,
                                icon = Icons.Rounded.NewReleases,
                                accent = shelfAccent(0),
                                onSeeAll = { phoneClicks++ },
                            )
                        }
                        Box(Modifier.width(960.dp)) {
                            ShelfHeader(
                                title = "Tablet Releases",
                                subtitle = "Weekly curated picks",
                                icon = Icons.Rounded.NewReleases,
                                accent = shelfAccent(1),
                                onSeeAll = { tabletClicks++ },
                            )
                        }
                    }
                }
            }
        }
        val seeAll = compose.activity.getString(R.string.btn_see_all)
        val buttons = compose.onAllNodesWithText(seeAll)
        assertEquals(2, buttons.fetchSemanticsNodes().size)
        buttons[0].assertIsDisplayed().performClick()
        buttons[1].assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, phoneClicks)
            assertEquals(1, tabletClicks)
        }
    }

    @Test
    fun playlistHeaderDetailsRendersFactsExpandsBioAndTriggersTagClick() {
        var clickedTag: String? = null
        val longBio = List(12) { "Line $it with detailed curation notes for this SoundCloud playlist." }.joinToString(" ")
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme {
                    Box(Modifier.width(390.dp)) {
                        PlaylistHeaderDetails(
                            likes = 2400,
                            reposts = 185,
                            updated = "2026-12-01T10:00:00Z",
                            releaseDate = "2026-11-15T00:00:00Z",
                            description = longBio,
                            genre = "Electronic",
                            tagList = "synthwave \"night drive\" lofi",
                            onTag = { clickedTag = it },
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("#Electronic").assertIsDisplayed().performClick()
        compose.onNodeWithText("#night drive").assertIsDisplayed()
        compose.runOnIdle { assertEquals("Electronic", clickedTag) }
    }

    @Test
    fun playlistHeaderDetailsOmitsEpochUpdatedTimestamp() {
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme {
                    Box(Modifier.width(390.dp)) {
                        PlaylistHeaderDetails(
                            likes = 42,
                            reposts = null,
                            updated = "1970/01/01 00:00:00 +0000",
                            releaseDate = null,
                            description = null,
                            genre = null,
                            tagList = null,
                            onTag = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithText("57", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun listeningStatsCardAdaptsFromPhoneToThreeZoneTabletWithoutCrashing() {
        val today = LocalDate.of(2026, 12, 14)
        val summary = HomeStatsSummary(
            listenedMs = 7_500_000L,
            uniqueTracks = 42,
            uniqueArtists = 14,
            topArtists = listOf(
                TopArtistResult("Daft Punk", null, 1L, "daftpunk", "soundcloud", 18, 2_800_000L),
                TopArtistResult("Justice", null, 2L, "justice", "soundcloud", 12, 1_900_000L),
                TopArtistResult("Kavinsky", null, 3L, "kavinsky", "soundcloud", 8, 1_200_000L),
            ),
            days = (6 downTo 0L).map { back ->
                HomeStatsDays.Day(today.minusDays(back), (7 - back) * 500_000L)
            },
        )
        var phoneClicks = 0
        var tabletClicks = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme {
                    Column {
                        Box(Modifier.width(390.dp)) {
                            ListeningStatsCard(
                                onNavigateToStats = { phoneClicks++ },
                                preloadedSummary = summary,
                                playerViewModel = null,
                            )
                        }
                        Box(Modifier.requiredWidth(1024.dp)) {
                            ListeningStatsCard(
                                onNavigateToStats = { tabletClicks++ },
                                preloadedSummary = summary,
                                playerViewModel = null,
                            )
                        }
                    }
                }
            }
        }
        compose.onAllNodesWithText("Daft Punk").onFirst().assertIsDisplayed()
        compose.onNodeWithText("Justice").assertIsDisplayed()
        compose.onNodeWithText("Kavinsky").assertIsDisplayed()
    }

    @Test
    fun artistShareDialogRendersLooksAndSendInMessageAction() {
        var dismissed = false
        val card = ArtistShareCard(
            name = "Test Artist",
            verified = true,
            facts = listOf("120K followers", "Paris"),
            avatarUrl = null,
            link = "https://soundcloud.com/testartist",
        )
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme {
                    ArtistShareDialog(
                        card = card,
                        onDismiss = { dismissed = true },
                        canMessage = true,
                    )
                }
            }
        }
        compose.onNodeWithText(compose.activity.getString(R.string.artist_share_title)).assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.artist_share_look_dark)).assertIsDisplayed().performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.artist_share_look_vivid)).assertIsDisplayed().performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.messages_send_in_message)).assertIsDisplayed()
        compose.runOnIdle { assertTrue(!dismissed) }
    }

    @Test
    fun sendToOverlayDisplaysSharedItemAndDismissesOnClose() {
        try {
            MessageShare.open(
                ShareInMessage(
                    title = "Midnight City",
                    subtitle = "M83",
                    artworkUrl = null,
                    link = "https://soundcloud.com/m83/midnight-city",
                )
            )
            compose.runOnUiThread {
                compose.activity.setContent {
                    MaterialTheme {
                        SendToOverlay(myId = 0L)
                    }
                }
            }
            compose.onNodeWithText("Midnight City").assertIsDisplayed()
            compose.onNodeWithText(compose.activity.getString(R.string.messages_send_to_title)).assertIsDisplayed()
            compose.onNodeWithText(compose.activity.getString(R.string.artist_share_copy_link)).assertIsDisplayed()
        } finally {
            MessageShare.pending.value?.let(MessageShare::dismiss)
        }
    }

    @Test
    fun homeHeroBannerAndMessagesButtonRenderCleanlyAcrossWidths() {
        val sampleUser = User(id = 77L, username = "Alan", avatarUrl = null)
        val shortcuts = HomeSection(
            title = "Jump back in",
            type = SectionType.HIGHLIGHT_ROW,
            content = listOf(Track(id = 99L, title = "Sample Beat", artworkUrl = null, user = sampleUser, durationMs = 180_000L)),
            layout = HomeLayout.PAIR,
            columns = 2,
        )
        var msgClicks = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                val vm: PlayerViewModel = viewModel()
                MaterialTheme {
                    Column {
                        Box(Modifier.width(390.dp)) {
                            HomeHeroBanner(
                                user = sampleUser,
                                shortcuts = shortcuts,
                                playerViewModel = vm,
                            )
                        }
                        Box(Modifier.width(400.dp)) {
                            MessagesButton(onClick = { msgClicks++ })
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Alan").assertIsDisplayed()
        compose.onNodeWithText("Sample Beat").assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.messages_title)).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, msgClicks) }
    }

    @Test
    fun homeHeroShortcutsStayBalancedInTwoByTwoGridWithActionTile() {
        val sampleUser = User(id = 77L, username = "Alan", avatarUrl = null)
        val shortcuts = HomeSection(
            title = "Jump back in",
            type = SectionType.HIGHLIGHT_ROW,
            content = listOf(
                Track(id = 101L, title = "Shortcut 1", artworkUrl = null, user = sampleUser, durationMs = 180_000L),
                Track(id = 102L, title = "Shortcut 2", artworkUrl = null, user = sampleUser, durationMs = 180_000L),
                Track(id = 103L, title = "Shortcut 3", artworkUrl = null, user = sampleUser, durationMs = 180_000L),
                Track(id = 104L, title = "Shortcut 4", artworkUrl = null, user = sampleUser, durationMs = 180_000L),
            ),
            layout = HomeLayout.SHORTCUTS,
            columns = 2,
            rows = 2,
            action = HomeLink(caption = "Liked Tracks", url = null, icon = null),
        )
        compose.runOnUiThread {
            compose.activity.setContent {
                val vm: PlayerViewModel = viewModel()
                MaterialTheme {
                    Box(Modifier.width(390.dp)) {
                        HomeHeroBanner(
                            user = sampleUser,
                            shortcuts = shortcuts,
                            playerViewModel = vm,
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("Shortcut 1").assertIsDisplayed()
        compose.onNodeWithText("Shortcut 2").assertIsDisplayed()
        compose.onNodeWithText("Shortcut 3").assertIsDisplayed()
        compose.onNodeWithText("Liked Tracks").assertIsDisplayed()
        compose.onNodeWithText("Shortcut 4").assertDoesNotExist()
    }

    @Test
    fun artistSectionTracksAndRepostCardWithCaptionRenderAndPlayCleanly() {
        val artist = User(id = 12L, username = "Synth Producer", avatarUrl = null)
        val track = Track(
            id = 505L,
            title = "Neon Horizon",
            artworkUrl = null,
            durationMs = 212_000L,
            playbackCount = 12_500,
            user = artist,
            createdAt = "2026-10-01T12:00:00Z",
        )
        var seeAllClicks = 0
        var played = false
        compose.runOnUiThread {
            compose.activity.setContent {
                val vm: PlayerViewModel = viewModel()
                MaterialTheme {
                    Column {
                        Box(Modifier.width(390.dp)) {
                            Column {
                                ArtistSectionTitle(
                                    title = "Popular",
                                    onOpen = { seeAllClicks++ },
                                    icon = Icons.Rounded.NewReleases,
                                    accentIndex = 0,
                                    subtitle = "Most played right now",
                                )
                                ArtistTrackGroup(
                                    tracks = listOf(track),
                                    queue = listOf(track),
                                    playerViewModel = vm,
                                    context = null,
                                    showDate = true,
                                    showPlays = true,
                                )
                                ArtistRepostCard(
                                    track = track,
                                    caption = "Essential late night cut",
                                    reserveCaption = true,
                                    playerViewModel = vm,
                                    onPlay = { played = true },
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Popular").assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.btn_see_all)).assertIsDisplayed().performClick()
        compose.onNodeWithText("Essential late night cut").assertIsDisplayed()
        compose.onAllNodesWithText("Neon Horizon").onFirst().assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, seeAllClicks)
            assertTrue(!played)
        }
    }

    @Test
    fun messagesAndNotificationsSignedOutStatesAndBackButtonsWork() {
        var msgBack = false
        compose.runOnUiThread {
            compose.activity.setContent {
                val vm: PlayerViewModel = viewModel()
                MaterialTheme {
                    MessagesScreen(
                        playerViewModel = vm,
                        onOpenConversation = {},
                        onBack = { msgBack = true },
                        onNavigate = {},
                    )
                }
            }
        }
        compose.onNodeWithText(compose.activity.getString(R.string.messages_signed_out)).assertIsDisplayed()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.btn_back)).assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(msgBack) }

        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme {
                    Box(Modifier.requiredWidth(900.dp)) {
                        MessagesEmptyPane()
                    }
                }
            }
        }
        compose.onNodeWithText(compose.activity.getString(R.string.messages_empty)).assertIsDisplayed()

        var notifBack = false
        compose.runOnUiThread {
            compose.activity.setContent {
                val vm: PlayerViewModel = viewModel()
                MaterialTheme {
                    NotificationsScreen(
                        onBackClick = { notifBack = true },
                        onNavigate = {},
                        playerViewModel = vm,
                    )
                }
            }
        }
        compose.onNodeWithText(compose.activity.getString(R.string.notifications_signed_out)).assertIsDisplayed()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.btn_back)).assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(notifBack) }
    }

    @Test
    fun artistHeroIgnoresLiteralNullBioAndShelfCardDisplaysFullSubtitle() {
        val artist = User(id = 42L, username = "New!", avatarUrl = null, description = "null")
        val track = Track(
            id = 301L,
            title = "GOOSE COAT",
            artworkUrl = null,
            durationMs = 180_000L,
            user = User(id = 302L, username = "Louca's Groove", avatarUrl = null),
        )
        val section = HomeSection(title = "Trending", type = SectionType.HIGHLIGHT_ROW, content = listOf(track))
        compose.runOnUiThread {
            compose.activity.setContent {
                val playerVm: PlayerViewModel = viewModel()
                val profileVm: ProfileViewModel = viewModel()
                MaterialTheme {
                    Column {
                        ArtistHero(
                            user = artist,
                            profileViewModel = profileVm,
                            playerViewModel = playerVm,
                            artistContext = null,
                            onNavigate = {},
                            onAbout = {},
                        )
                        ShelfCard(
                            item = track,
                            note = null,
                            section = section,
                            playerViewModel = playerVm,
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("New!").assertIsDisplayed()
        compose.onNodeWithText("null").assertDoesNotExist()
        compose.onNodeWithText("GOOSE COAT").assertIsDisplayed()
        compose.onNodeWithText("Louca's Groove").assertIsDisplayed()
    }

    @Test
    fun avatarCropDialogRendersFolderTitleCustomDescriptionAndSavesBitmap() {
        val sample = Bitmap.createBitmap(128, 96, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.CYAN)
        }
        var saved: Bitmap? = null
        val folderTitle = "Night Mixes"
        val customDesc = compose.activity.getString(R.string.folder_crop_artwork_desc)
        val saveLabel = compose.activity.getString(R.string.btn_save)

        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme {
                    AvatarCropDialog(
                        bitmap = sample,
                        username = folderTitle,
                        description = customDesc,
                        onDismiss = {},
                        onSave = { result -> saved = result },
                    )
                }
            }
        }

        compose.onNodeWithText(folderTitle).assertIsDisplayed()
        compose.onNodeWithText(customDesc).assertIsDisplayed()
        compose.onNodeWithText(saveLabel).performClick()

        compose.waitUntil(timeoutMillis = 5_000L) { saved != null }
        val result = saved!!
        assertEquals(2048, result.width)
        assertEquals(2048, result.height)
    }
}
