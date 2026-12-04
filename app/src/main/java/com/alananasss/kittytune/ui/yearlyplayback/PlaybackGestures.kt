package com.alananasss.kittytune.ui.yearlyplayback

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

private fun dispatchSyntheticTouchToView(
    targetView: View,
    overlayCoords: LayoutCoordinates?,
    overlayOffset: Offset,
    downTime: Long,
    action: Int
) {
    if (overlayCoords == null || !overlayCoords.isAttached || !targetView.isAttachedToWindow) return
    val windowOffset = overlayCoords.localToWindow(overlayOffset)
    val loc = IntArray(2)
    targetView.getLocationInWindow(loc)
    val localX = windowOffset.x - loc[0]
    val localY = windowOffset.y - loc[1]
    if (localX !in 0f..targetView.width.toFloat() || localY !in 0f..targetView.height.toFloat()) return

    val eventTime = SystemClock.uptimeMillis()
    val ev = MotionEvent.obtain(downTime, eventTime, action, localX, localY, 0)
    try {
        targetView.dispatchTouchEvent(ev)
    } finally {
        ev.recycle()
    }
}

/**
 * Touch and gesture controls for the Story Player.
 *
 * Implements 100% parity with SoundCloud's decompiled:
 * com.soundcloud.android.yearlyplayback.ui.PlaybackControlsKt
 *
 * Gesture behavior:
 * - Hold (> 400ms): pauses story progression, Rive animation, and snippet audio.
 * - Release after hold: resumes story progression, Rive animation, and audio.
 * - Tap Left (< 50% width): goes back to previous block (unless an interactive Rive control handled the tap).
 * - Tap Right (>= 50% width): advances to next block (unless an interactive Rive control handled the tap).
 */
@Composable
fun StoryGestureOverlay(
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    riveTouchTarget: View? = null,
    hasInteractiveRiveActions: Boolean = false,
    riveActionCounter: () -> Int = { 0 },
    modifier: Modifier = Modifier
) {
    val currentOnPrevious by rememberUpdatedState(onPrevious)
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnPause by rememberUpdatedState(onPause)
    val currentOnResume by rememberUpdatedState(onResume)
    val currentTarget by rememberUpdatedState(riveTouchTarget)
    val currentHasActions by rememberUpdatedState(hasInteractiveRiveActions)
    val currentActionCounter by rememberUpdatedState(riveActionCounter)
    var overlayCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { overlayCoords = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { offset ->
                        var isPaused = false
                        val target = currentTarget
                        val forwardToRive = target != null && currentHasActions
                        val beforeCount = currentActionCounter()
                        val downTime = SystemClock.uptimeMillis()
                        if (forwardToRive && target != null) {
                            dispatchSyntheticTouchToView(target, overlayCoords, offset, downTime, MotionEvent.ACTION_DOWN)
                        }
                        try {
                            val releasedEarly = withTimeoutOrNull(400L) {
                                tryAwaitRelease()
                            } != null

                            if (!releasedEarly) {
                                if (forwardToRive && target != null) {
                                    dispatchSyntheticTouchToView(target, overlayCoords, offset, downTime, MotionEvent.ACTION_CANCEL)
                                }
                                // User pressed and held for more than 400ms -> Freeze story
                                isPaused = true
                                currentOnPause()
                                tryAwaitRelease()
                            } else {
                                if (forwardToRive && target != null) {
                                    dispatchSyntheticTouchToView(target, overlayCoords, offset, downTime, MotionEvent.ACTION_UP)
                                    // Give Rive a couple frames to evaluate the state machine hit and emit triggers/events.
                                    var handledByRive = currentActionCounter() != beforeCount
                                    if (!handledByRive) {
                                        for (frameWait in 0 until 6) {
                                            delay(16L)
                                            if (currentActionCounter() != beforeCount) {
                                                handledByRive = true
                                                break
                                            }
                                        }
                                    }
                                    if (handledByRive) return@detectTapGestures
                                }
                                // Short tap (< 400ms) -> Check left vs right half
                                if (offset.x < size.width * 0.5f) {
                                    currentOnPrevious()
                                } else {
                                    currentOnNext()
                                }
                            }
                        } finally {
                            if (isPaused) {
                                currentOnResume()
                            }
                        }
                    }
                )
            }
    )
}
