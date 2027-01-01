package com.alananasss.kittytune.wear

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.wear.compose.material3.AppScaffold
import com.alananasss.kittytune.wear.common.TargetDeviceInfo
import com.alananasss.kittytune.wear.common.WearConstants
import com.alananasss.kittytune.wear.common.WearPlaylist
import com.alananasss.kittytune.wear.common.WearTrack
import com.alananasss.kittytune.wear.library.LibraryError
import com.alananasss.kittytune.wear.library.LibraryUiState
import com.alananasss.kittytune.wear.library.PlaylistUiState
import com.alananasss.kittytune.wear.presentation.DevicesScreen
import com.alananasss.kittytune.wear.presentation.LibraryScreen
import com.alananasss.kittytune.wear.presentation.PlaylistScreen
import com.alananasss.kittytune.wear.presentation.SeekScreen
import com.alananasss.kittytune.wear.presentation.ConnectionStatus
import com.alananasss.kittytune.wear.presentation.OptionsScreen
import com.alananasss.kittytune.wear.presentation.PlaybackActions
import com.alananasss.kittytune.wear.presentation.PlaybackError
import com.alananasss.kittytune.wear.presentation.PlaybackScreen
import com.alananasss.kittytune.wear.presentation.VolumeScreen
import com.alananasss.kittytune.wear.presentation.WearPlaybackUiState
import com.alananasss.kittytune.wear.presentation.theme.KittyTuneSeed
import com.alananasss.kittytune.wear.presentation.theme.KittyTuneWearTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.hypot

/** Draws every screen on round faces of several sizes and checks that nothing falls off the glass. */
class WearRoundScreenDeviceTest {
    @get:Rule val compose = createComposeRule()

    private data class Scene(
        val name: String, val state: WearPlaybackUiState, val size: Int = 192, val fontScale: Float = 1f,
        val language: String = "en", val seed: Color = KittyTuneSeed, val cover: ImageBitmap? = null, val screen: String = "player",
    )

    private val phone = TargetDeviceInfo("phone", "Phone", WearConstants.TARGET_TYPE_PHONE, true, true)
    private val studio = TargetDeviceInfo("studio", "Studio Desktop", WearConstants.TARGET_TYPE_DESKTOP)
    private val watch = TargetDeviceInfo("watch", "Watch", WearConstants.TARGET_TYPE_WATCH)
    private val shelves = listOf(
        WearPlaylist(WearPlaylist.LIKES_ID, "Liked Tracks", trackCount = 482),
        WearPlaylist(WearPlaylist.DOWNLOADS_ID, "Downloads", trackCount = 1),
        WearPlaylist(5, "Late night coding", "bacon", trackCount = 64),
        WearPlaylist(6, "An album with a name that is far too long", "Test Artist", trackCount = 11, isAlbum = true),
    )
    private val songs = (10L..20L).map { WearTrack(it, "Song number $it", "Test Artist", durationMs = 180_000) }
    private val playing = WearPlaybackUiState(
        trackId = 1, title = "Night Drive", artist = "Test Artist", isPlaying = true,
        positionMs = 79_000, durationMs = 191_000, volume = 0.65f,
        selectedTarget = phone, availableTargets = listOf(watch, phone, studio),
    )
    private val scenes = listOf(192, 227).flatMap { size ->
        listOf(
            Scene("playing-$size", playing, size),
            Scene("cover-$size", playing.copy(title = "A very long title that has to scroll", isLiked = true), size, seed = Color(0xFFE0527A), cover = cover()),
            Scene("paused-large-text-$size", playing.copy(isPlaying = false), size, fontScale = 1.24f, seed = Color(0xFF2E9E5B)),
            Scene("offline-$size", playing.copy(isPlaying = false, connectionStatus = ConnectionStatus.DISCONNECTED), size, language = "fr"),
            Scene("error-$size", playing.copy(error = PlaybackError.UNREACHABLE), size, language = "de"),
            Scene("idle-$size", WearPlaybackUiState(), size),
            Scene("idle-offline-$size", WearPlaybackUiState(connectionStatus = ConnectionStatus.DISCONNECTED), size, fontScale = 1.24f, language = "fr"),
            Scene("volume-$size", playing, size, screen = "volume"),
            Scene("seek-$size", playing.copy(isLiked = true), size, seed = Color(0xFFE0527A), cover = cover(), screen = "seek"),
            Scene("seek-long-$size", playing.copy(positionMs = 5_025_000, durationMs = 7_500_000, isPlaying = false), size, fontScale = 1.24f, screen = "seek"),
            Scene("watch-$size", playing.copy(selectedTarget = watch), size),
            Scene("no-headphones-$size", playing.copy(isPlaying = false, selectedTarget = watch, error = PlaybackError.NO_HEADPHONES), size, language = "ru"),
            Scene("library-$size", playing, size, screen = "library"),
            Scene("library-loading-$size", playing, size, screen = "library-loading"),
            Scene("library-error-$size", playing, size, language = "fr", screen = "library-error"),
            Scene("playlist-$size", playing.copy(selectedTarget = watch), size, seed = Color(0xFF2E9E5B), screen = "playlist"),
            Scene("tracks-$size", playing.copy(trackId = 12), size, seed = Color(0xFFE0527A), screen = "tracks"),
            Scene("devices-$size", playing.copy(selectedTarget = watch), size, screen = "devices"),
            Scene("options-$size", playing.copy(shuffleEnabled = true, repeatMode = WearConstants.REPEAT_MODE_ALL), size, language = "fr", screen = "options"),
        )
    }

    @Test fun everyScreenFitsTheRoundFace() {
        var scene by mutableStateOf(scenes.first())
        compose.mainClock.autoAdvance = false // the turning cookie never lets the clock go idle
        compose.setContent {
            key(scene) {
                RoundWatch(scene.size, scene.fontScale, scene.language) {
                    KittyTuneWearTheme(scene.seed) {
                        AppScaffold {
                            when (scene.screen) {
                                "volume" -> VolumeScreen(scene.state.volume) {}
                                "seek" -> SeekScreen(scene.state, PlaybackActions(), scene.cover)
                                "library" -> LibraryScreen(LibraryUiState(shelves, false), {}, {})
                                "library-loading" -> LibraryScreen(LibraryUiState(), {}, {})
                                "library-error" -> LibraryScreen(LibraryUiState(null, false, LibraryError.UNREACHABLE), {}, {})
                                "devices" -> DevicesScreen(scene.state) {}
                                "playlist", "tracks" -> PlaylistScreen(
                                    PlaylistUiState(shelves[2], songs, songs.size, false), scene.state, { _, _, _ -> }, {}, {}
                                )
                                "options" -> OptionsScreen(scene.state, PlaybackActions())
                                else -> PlaybackScreen(scene.state, PlaybackActions(), cover = scene.cover)
                            }
                        }
                    }
                }
            }
        }
        val problems = mutableListOf<String>()
        for (next in scenes) {
            scene = next
            compose.mainClock.advanceTimeBy(1_500)
            if (next.screen == "tracks") {
                compose.onNodeWithTag(WATCH_TAG).performTouchInput { swipeUp(durationMillis = 400) }
                compose.mainClock.advanceTimeBy(1_500)
            }
            compose.saveWatch(next.name)
            if (next.screen == "player" || next.screen == "seek") problems += misplaced(next)
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    /** Texts must lie wholly on the glass, buttons must keep 48dp and leave each other alone. */
    private fun misplaced(scene: Scene): List<String> {
        val face = compose.onNodeWithTag(WATCH_TAG).fetchSemanticsNode().boundsInRoot
        val problems = mutableListOf<String>()
        val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        for (node in texts.fetchSemanticsNodes()) {
            val b = node.boundsInRoot
            val reach = listOf(b.topLeft, b.topRight, b.bottomLeft, b.bottomRight).maxOf { hypot(it.x - face.center.x, it.y - face.center.y) }
            if (reach > face.width / 2) problems += "${scene.name}: text ${node.config.getOrNull(SemanticsProperties.Text)} off the glass by ${reach - face.width / 2}px"
        }
        val buttons = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        for (node in buttons) {
            val b = node.touchBoundsInRoot
            if (b.width < 95.5f || b.height < 95.5f) problems += "${scene.name}: ${node.label()} is only ${b.width}x${b.height}px"
        }
        for (i in buttons.indices) for (j in i + 1 until buttons.size) {
            val shared = buttons[i].touchBoundsInRoot.intersect(buttons[j].touchBoundsInRoot)
            if (shared.width > 1.5f && shared.height > 1.5f && !roundButtonClears(buttons[i].touchBoundsInRoot, buttons[j].touchBoundsInRoot)) problems += "${scene.name}: ${buttons[i].label()} and ${buttons[j].label()} overlap by $shared"
        }
        return problems
    }

    /** The play button is square to measure but only answers inside its circle, which its neighbours tuck around. */
    private fun roundButtonClears(a: Rect, b: Rect): Boolean {
        val (round, other) = if (a.width >= b.width) a to b else b to a
        val x = round.center.x.coerceIn(other.left, other.right) - round.center.x
        val y = round.center.y.coerceIn(other.top, other.bottom) - round.center.y
        return round.width == round.height && hypot(x, y) >= round.width / 2
    }

    private fun androidx.compose.ui.semantics.SemanticsNode.label() =
        config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "button $id"

    @Test fun everyButtonDoesItsJob() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val done = mutableListOf<String>()
        var state by mutableStateOf(playing.copy(isPlaying = false))
        val actions = PlaybackActions(
            onPlayPause = { done += "play" }, onNext = { done += "next" }, onPrevious = { done += "previous" },
            onVolumeChange = { state = state.copy(volume = it, volumeRevision = state.volumeRevision + 1) },
            onSeekBy = { state = state.copy(positionMs = state.positionMs + it) }, onOpenLibrary = { done += "library" },
            onToggleLike = { state = state.copy(isLiked = !state.isLiked) },
            onToggleShuffle = { state = state.copy(shuffleEnabled = !state.shuffleEnabled) },
            onCycleRepeat = { done += "repeat" },
            onShowOptions = { state = state.copy(isTargetPickerVisible = it) },
            onSelectTarget = { done += it.id },
        )
        compose.setContent { KittyTuneWearTheme { AppScaffold { PlaybackScreen(state, actions) } } }
        fun tap(id: Int) = compose.onNodeWithContentDescription(context.getString(id)).performClick()

        tap(R.string.action_play); tap(R.string.action_next); tap(R.string.action_previous)
        assertEquals(listOf("play", "next", "previous"), done)
        tap(R.string.action_like)
        tap(R.string.action_unlike)
        tap(R.string.library_title)
        assertEquals("library", done.removeAt(3))
        compose.onNodeWithText("Night Drive").performClick()
        tap(R.string.action_forward_10)
        compose.runOnIdle { assertEquals(89_000L, state.positionMs) }
        tap(R.string.action_back_10)
        compose.runOnIdle { assertEquals(79_000L, state.positionMs) }
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        tap(R.string.options_title)
        compose.onNodeWithText(context.getString(R.string.volume_title)).performClick()
        tap(R.string.action_volume_up)
        compose.runOnIdle { assertEquals(0.70f, state.volume, 0.001f) }
        tap(R.string.action_volume_down)
        compose.runOnIdle { assertEquals(0.65f, state.volume, 0.001f) }
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.onNodeWithText(context.getString(R.string.options_shuffle)).performClick()
        compose.runOnIdle { assertTrue(state.shuffleEnabled) }
        // The list only holds what is near the screen.
        fun reveal(text: String) {
            repeat(8) {
                if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) return
                compose.onAllNodes(isRoot()).onLast().performTouchInput { swipeUp(startY = centerY, endY = centerY - height * 0.3f) }
            }
        }
        reveal(context.getString(R.string.options_repeat))
        compose.onNodeWithText(context.getString(R.string.options_repeat)).performClick()
        reveal("Studio Desktop")
        // At the very edge, a row is too small to be touched in its middle.
        compose.onAllNodes(isRoot()).onLast().performTouchInput { swipeUp(startY = centerY, endY = centerY - height * 0.3f) }
        compose.onNodeWithText("Studio Desktop").performClick()
        assertEquals(listOf("repeat", "studio"), done.drop(3))
    }

    private fun cover(): ImageBitmap = ImageBitmap(300, 300).also { image ->
        Canvas(image).drawRect(Rect(0f, 0f, 300f, 300f), Paint().apply {
            Brush.linearGradient(listOf(Color(0xFFFFD9A0), Color(0xFFE0527A), Color(0xFF3A1C71)), Offset.Zero, Offset(300f, 300f))
                .applyTo(androidx.compose.ui.geometry.Size(300f, 300f), this, 1f)
        })
    }
}
