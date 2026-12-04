package com.alananasss.kittytune.ui

import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.yearlyplayback.YearlyPlaybackTarget
import com.alananasss.kittytune.ui.game.LyricRunScreen
import com.alananasss.kittytune.ui.game.RunFeed
import com.alananasss.kittytune.ui.player.lyrics.LyricLine
import com.alananasss.kittytune.ui.profile.FeaturedWrappedHeroCard
import com.alananasss.kittytune.ui.profile.WrappedAnnouncementBannerCard
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WrappedAndLyricRunDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun wrappedAnnouncementOpensAndDismisses() {
        var opened = false
        var dismissed = false
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme {
                    WrappedAnnouncementBannerCard(2026, { opened = true }, { dismissed = true })
                }
            }
        }
        compose.onNodeWithText(compose.activity.getString(R.string.yearly_playback_home_cta)).performClick()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.yearly_playback_home_dismiss)).performClick()
        compose.runOnIdle {
            assertTrue(opened)
            assertTrue(dismissed)
        }
    }

    @Test fun featuredWrappedOpensTheStoryOnPhone() {
        var opened = false
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme {
                    FeaturedWrappedHeroCard(
                        year = 2026,
                        target = YearlyPlaybackTarget.FAN,
                        isChecking = false,
                        isStoryAvailable = true,
                        isPlaylistAvailable = false,
                        playlistUrn = "",
                        previewPeek = null,
                        onLaunchStory = { opened = true },
                        onOpenPlaylist = {},
                    )
                }
            }
        }
        compose.onNodeWithText(compose.activity.getString(R.string.yearly_playback_launch_story)).performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test fun lyricRunStartsOnATimedSong() {
        val feed = RunFeed(
            trackId = 42L,
            title = "Fixture",
            lines = listOf(
                LyricLine("Run to the music", 1_000L, 3_000L),
                LyricLine("Over every beat", 4_000L, 6_000L),
            ),
            durationMs = 10_000L,
            playing = true,
            loading = false,
            position = { 1_000L },
            onPlay = {},
            onSkip = {},
        )
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnUiThread {
                compose.activity.setContent { MaterialTheme { LyricRunScreen(feed) } }
            }
            compose.mainClock.advanceTimeBy(800L)
            val start = compose.onNodeWithText(compose.activity.getString(R.string.runner_start))
            start.assertIsDisplayed().performClick()
            compose.mainClock.advanceTimeBy(350L)
            start.assertDoesNotExist()
        } finally {
            compose.runOnUiThread { compose.activity.setContent {} }
            compose.mainClock.autoAdvance = true
        }
    }
}
