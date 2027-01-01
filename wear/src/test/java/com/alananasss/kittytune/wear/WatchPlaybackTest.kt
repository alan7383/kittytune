package com.alananasss.kittytune.wear

import com.alananasss.kittytune.wear.common.TargetDeviceInfo
import com.alananasss.kittytune.wear.common.TargetSelectionPayload
import com.alananasss.kittytune.wear.common.WearConstants
import com.alananasss.kittytune.wear.common.WearPlaybackState
import com.alananasss.kittytune.wear.common.WearPlayRequest
import com.alananasss.kittytune.wear.common.WearQueue
import com.alananasss.kittytune.wear.common.WearTrack
import com.alananasss.kittytune.wear.data.RoutingPlaybackController
import com.alananasss.kittytune.wear.data.TargetMemory
import com.alananasss.kittytune.wear.data.WearPlaybackController
import com.alananasss.kittytune.wear.playback.WatchPlaybackService
import com.alananasss.kittytune.wear.playback.WatchTarget
import com.alananasss.kittytune.wear.presentation.PlaybackError
import com.alananasss.kittytune.wear.presentation.PlaybackViewModel
import com.alananasss.kittytune.wear.presentation.components.ScrubRingDefaults
import com.alananasss.kittytune.wear.presentation.crownStepMs
import com.alananasss.kittytune.wear.presentation.volume.detents
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

private class FakeWatch(val base: FakeWearPlaybackController = FakeWearPlaybackController()) : WatchTarget, WearPlaybackController by base {
    override val problem get() = base.problem
    val queues = mutableListOf<Pair<WearQueue, Boolean>>()
    var fails = false
    override suspend fun playQueue(queue: WearQueue, play: Boolean): Result<Unit> {
        queues += queue to play
        return if (fails) Result.failure(IllegalStateException()) else Result.success(Unit)
    }
    override fun release() = Unit
}

/** Moving between the phone's player and the watch's own, and moving inside a song. */
@OptIn(ExperimentalCoroutinesApi::class)
class WatchPlaybackTest {
    private val dispatcher = StandardTestDispatcher()
    private val phone = FakeWearPlaybackController()
    private val watch = FakeWatch()
    private val memory = object : TargetMemory { override var isWatch = false }
    private val phoneTarget = TargetDeviceInfo("phone", "Phone", WearConstants.TARGET_TYPE_PHONE, true, true)
    private val queue = WearQueue(listOf(WearTrack(1, "One", ref = "{}"), WearTrack(2, "Two", ref = "{}")), 1, 42_000)

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        phone._playbackState.value = WearPlaybackState(
            trackId = 2, title = "Two", isPlaying = true, positionMs = 42_000, durationMs = 180_000, volume = 0.5f,
            availableTargets = listOf(phoneTarget),
        )
        phone._availableTargets.value = listOf(phoneTarget)
        watch.base._playbackState.value = WearPlaybackState(targetType = WearConstants.TARGET_TYPE_WATCH, targetDeviceId = "watch")
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.routing(source: suspend () -> WearQueue = { queue }) =
        RoutingPlaybackController(phone, phone, backgroundScope, watch, source, memory).also { advanceTimeBy(1) }

    @Test fun `the watch is offered next to the phone`() = runTest(dispatcher) {
        val routing = routing()
        assertEquals(listOf("watch", "phone"), routing.availableTargets.value.map { it.id })
        assertEquals(listOf("watch", "phone"), routing.playbackState.value.availableTargets.map { it.id })
    }

    @Test fun `choosing the watch carries the song over and quiets the phone`() = runTest(dispatcher) {
        val routing = routing()
        assertTrue(routing.selectTarget(TargetSelectionPayload.watch()).isSuccess)
        advanceTimeBy(1)
        assertEquals(listOf(queue to true), watch.queues)
        assertEquals(listOf("pause"), phone.dispatchedCommands)
        assertTrue(memory.isWatch)
        assertEquals("watch", routing.playbackState.value.targetDeviceId)
        assertEquals("watch", routing.availableTargets.value.single { it.isSelected }.id)
        routing.seekTo(5)
        assertEquals("seekTo:5", watch.base.dispatchedCommands.last())
    }

    @Test fun `without a phone the watch keeps its own queue`() = runTest(dispatcher) {
        val routing = routing { error("away") }
        assertTrue(routing.selectTarget(TargetSelectionPayload.watch()).isSuccess)
        assertTrue(watch.queues.isEmpty())
        assertTrue(phone.dispatchedCommands.isEmpty())
    }

    @Test fun `a watch that cannot play gives the song back`() = runTest(dispatcher) {
        watch.fails = true
        val routing = routing()
        assertTrue(routing.selectTarget(TargetSelectionPayload.watch()).isFailure)
        advanceTimeBy(1)
        assertEquals(listOf("pause", "play"), phone.dispatchedCommands)
        assertEquals("Two", routing.playbackState.value.title)
        assertFalse(memory.isWatch)
    }

    @Test fun `going back to the phone quiets the watch`() = runTest(dispatcher) {
        memory.isWatch = true
        val routing = routing()
        routing.playPlaylist(WearPlayRequest(7, shuffle = true))
        assertEquals("playPlaylist:7:0:true", watch.base.dispatchedCommands.last())
        assertTrue(routing.selectTarget(TargetSelectionPayload.phone()).isSuccess)
        assertEquals("pause", watch.base.dispatchedCommands.last())
        assertFalse(memory.isWatch)
    }

    @Test fun `only where the crown stops is sent, and the song does not jump back meanwhile`() = runTest(dispatcher) {
        val viewModel = PlaybackViewModel(phone)
        advanceUntilIdle()
        for (position in listOf(50_000L, 52_000L, 54_000L)) {
            viewModel.onSeek(position)
            advanceTimeBy(100)
        }
        phone._playbackState.value = phone._playbackState.value.copy(positionMs = 43_000, timestamp = 9)
        advanceTimeBy(10)
        assertEquals(54_000, viewModel.uiState.value.positionMs)
        advanceUntilIdle()
        assertEquals(listOf("seekTo:54000"), phone.dispatchedCommands)
    }

    @Test fun `a refused seek puts the song back and says so`() = runTest(dispatcher) {
        val viewModel = PlaybackViewModel(phone)
        advanceUntilIdle()
        phone.shouldFailNextCommand = true
        viewModel.onSeek(999_999_999)
        assertEquals(180_000, viewModel.uiState.value.positionMs)
        advanceUntilIdle()
        assertEquals(42_000, viewModel.uiState.value.positionMs)
        assertEquals(PlaybackError.SEEK_FAILED, viewModel.uiState.value.error)
    }

    @Test fun `missing headphones stay on screen until they are there`() = runTest(dispatcher) {
        val viewModel = PlaybackViewModel(phone)
        advanceUntilIdle()
        phone.problem.value = PlaybackError.NO_HEADPHONES
        advanceUntilIdle()
        phone._playbackState.value = phone._playbackState.value.copy(volume = 0.7f)
        advanceUntilIdle()
        assertEquals(PlaybackError.NO_HEADPHONES, viewModel.uiState.value.error)
        phone.problem.value = null
        advanceUntilIdle()
        assertEquals(null, viewModel.uiState.value.error)
    }

    @Test fun `a chosen song shows before it plays, and goes away if it cannot`() = runTest(dispatcher) {
        val viewModel = PlaybackViewModel(phone)
        advanceUntilIdle()
        phone.shouldFailNextCommand = true
        viewModel.onPlayPlaylist(3, 0, WearTrack(9, "Nine"), false)
        assertEquals("Nine", viewModel.uiState.value.title)
        assertTrue(viewModel.uiState.value.isLoading)
        advanceUntilIdle()
        assertEquals("Two", viewModel.uiState.value.title)
        assertEquals(PlaybackError.COMMAND_FAILED, viewModel.uiState.value.error)
    }

    @Test fun `a finger on the dial is read along it, and the gap gives its closest end`() {
        fun at(degrees: Float) = Math.toRadians(degrees.toDouble()).let {
            ScrubRingDefaults.fractionAt((100 * cos(it)).toFloat(), (100 * sin(it)).toFloat())
        }
        assertEquals(0.5f, at(270f), 0.001f)
        assertEquals(0f, at(ScrubRingDefaults.START), 0.001f)
        assertEquals(0f, at(100f), 0.001f)
        assertEquals(1f, at(80f), 0.001f)
        assertEquals(1f, ScrubRingDefaults.follow(0.97f, 0f))
        assertEquals(0f, ScrubRingDefaults.follow(0.02f, 1f))
        assertEquals(0.4f, ScrubRingDefaults.follow(0.3f, 0.4f))
    }

    @Test fun `the crown counts whole steps`() {
        assertEquals(0 to 30f, detents(0f, 30f, false))
        assertEquals(1 to 12f, detents(30f, 30f, false))
        assertEquals(-2 to -4f, detents(0f, -100f, false))
        assertEquals("turning back answers at once", 0 to -10f, detents(40f, -10f, false))
        assertEquals(1 to 0f, detents(0f, 136f, true), "one notch is one step, however far it scrolls")
        assertEquals(0 to 7f, detents(7f, Float.NaN, false))
        assertEquals(2_000, crownStepMs(30_000))
        assertEquals(30_000, crownStepMs(7_200_000))
    }

    @Test fun `shuffling starts from the song that plays`() {
        val order = WatchPlaybackService.currentFirst(50, 17)
        assertEquals(17, order.first())
        assertEquals((0 until 50).toList(), order.sorted())
    }

    private fun assertEquals(message: String, expected: Any?, actual: Any?) = assertEquals(expected, actual, message)
}
