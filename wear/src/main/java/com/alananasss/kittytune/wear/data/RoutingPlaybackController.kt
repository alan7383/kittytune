package com.alananasss.kittytune.wear.data

import com.alananasss.kittytune.wear.common.TargetDeviceInfo
import com.alananasss.kittytune.wear.common.TargetSelectionPayload
import com.alananasss.kittytune.wear.common.WearConstants
import com.alananasss.kittytune.wear.common.WearPlaybackState
import com.alananasss.kittytune.wear.common.WearPlayRequest
import com.alananasss.kittytune.wear.common.WearQueue
import com.alananasss.kittytune.wear.playback.WatchTarget
import com.alananasss.kittytune.wear.presentation.ConnectionStatus
import com.alananasss.kittytune.wear.presentation.PlaybackError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

/** Remembers over restarts whether the watch itself was the one playing. */
interface TargetMemory {
    var isWatch: Boolean
}

/**
 * Composite controller that routes user playback commands to [phoneController], [desktopController] or, when there
 * is one, the [watch]'s own player, depending on the currently selected target.
 */
class RoutingPlaybackController(
    private val phoneController: WearPlaybackController,
    private val desktopController: WearPlaybackController,
    private val scope: CoroutineScope,
    private val watch: WatchTarget? = null,
    /** What the phone, or the computer it drives, is playing. */
    private val currentQueue: suspend () -> WearQueue = { WearQueue() },
    private val memory: TargetMemory? = null,
) : WearPlaybackController {

    private val _currentTargetType = MutableStateFlow(
        if (watch != null && memory?.isWatch == true) WearConstants.TARGET_TYPE_WATCH else WearConstants.TARGET_TYPE_PHONE
    )

    private fun withWatch(targets: List<TargetDeviceInfo>, type: String): List<TargetDeviceInfo> {
        if (watch == null || targets.isEmpty()) return targets
        val onWatch = type == WearConstants.TARGET_TYPE_WATCH
        val own = TargetDeviceInfo(
            id = WearConstants.TARGET_WATCH_ID, name = WearConstants.TARGET_WATCH_LABEL,
            type = WearConstants.TARGET_TYPE_WATCH, isConnected = true, isSelected = onWatch,
        )
        return listOf(own) + targets.map { if (onWatch) it.copy(isSelected = false) else it }
    }

    /** The watch does not know the other devices, and they do not know it. */
    private fun WearPlaybackController.states(type: String) = if (watch == null) playbackState
    else combine(playbackState, availableTargets) { state, own ->
        val others = if (type == WearConstants.TARGET_TYPE_WATCH) phoneController.availableTargets.value
        else state.availableTargets.ifEmpty { own }
        state.copy(availableTargets = withWatch(others, type))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override val playbackState: StateFlow<WearPlaybackState> = _currentTargetType.flatMapLatest { type ->
        controllerFor(type).states(type)
    }.stateIn(scope, SharingStarted.Eagerly, WearPlaybackState.EMPTY)

    @OptIn(ExperimentalCoroutinesApi::class)
    override val connectionStatus: StateFlow<ConnectionStatus> = _currentTargetType.flatMapLatest { type ->
        controllerFor(type).connectionStatus
    }.stateIn(scope, SharingStarted.Eagerly, ConnectionStatus.CONNECTED)

    override val availableTargets: StateFlow<List<TargetDeviceInfo>> = combine(
        phoneController.availableTargets,
        desktopController.availableTargets,
        _currentTargetType,
    ) { phoneTargets, desktopTargets, type ->
        withWatch((phoneTargets + desktopTargets).distinctBy { it.id }, type)
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    override val problem: StateFlow<PlaybackError?> = _currentTargetType.flatMapLatest { controllerFor(it).problem }
        .stateIn(scope, SharingStarted.Eagerly, null)

    private fun controllerFor(type: String): WearPlaybackController = when {
        type == WearConstants.TARGET_TYPE_PHONE -> phoneController
        type == WearConstants.TARGET_TYPE_WATCH && watch != null -> watch
        else -> desktopController
    }

    private fun activeController(): WearPlaybackController = controllerFor(_currentTargetType.value)

    override suspend fun play(): Result<Unit> = activeController().play()
    override suspend fun pause(): Result<Unit> = activeController().pause()
    override suspend fun playPause(): Result<Unit> = activeController().playPause()
    override suspend fun next(): Result<Unit> = activeController().next()
    override suspend fun previous(): Result<Unit> = activeController().previous()
    override suspend fun seekTo(positionMs: Long): Result<Unit> = activeController().seekTo(positionMs)
    override suspend fun playPlaylist(request: WearPlayRequest): Result<Unit> = activeController().playPlaylist(request)
    override suspend fun toggleLike(): Result<Unit> = activeController().toggleLike()
    override suspend fun toggleShuffle(): Result<Unit> = activeController().toggleShuffle()
    override suspend fun cycleRepeat(): Result<Unit> = activeController().cycleRepeat()
    override suspend fun setVolume(volume: Float): Result<Unit> = activeController().setVolume(volume)
    override suspend fun adjustVolume(delta: Float): Result<Unit> = activeController().adjustVolume(delta)

    override suspend fun selectTarget(target: TargetSelectionPayload): Result<Unit> {
        val previousTargetType = _currentTargetType.value
        if (watch != null) {
            if (target.targetType == previousTargetType && target.targetType == WearConstants.TARGET_TYPE_WATCH) {
                return Result.success(Unit)
            }
            if (target.targetType == WearConstants.TARGET_TYPE_WATCH) return moveToWatch(watch)
        }
        _currentTargetType.value = target.targetType
        val result = if (target.targetType == WearConstants.TARGET_TYPE_PHONE) {
            phoneController.selectTarget(target)
        } else {
            desktopController.selectTarget(target)
        }
        if (result.isFailure) {
            _currentTargetType.value = previousTargetType
        } else {
            memory?.isWatch = false
            if (previousTargetType == WearConstants.TARGET_TYPE_WATCH) watch?.pause()
        }
        return result
    }

    /** The song goes on from where it was. Without a phone, the watch keeps the queue it had. */
    private suspend fun moveToWatch(watch: WatchTarget): Result<Unit> {
        val source = phoneController
        val wasPlaying = source.playbackState.value.isPlaying
        val queue = try {
            currentQueue()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            WearQueue()
        }
        val moved = if (queue.tracks.isEmpty()) watch.requestSync() else {
            if (wasPlaying) source.pause()
            watch.playQueue(queue, play = wasPlaying)
        }
        if (moved.isSuccess) {
            _currentTargetType.value = WearConstants.TARGET_TYPE_WATCH
            memory?.isWatch = true
        } else if (wasPlaying && queue.tracks.isNotEmpty()) {
            source.play()
        }
        return moved
    }

    override suspend fun requestSync(): Result<Unit> = activeController().requestSync()
}
