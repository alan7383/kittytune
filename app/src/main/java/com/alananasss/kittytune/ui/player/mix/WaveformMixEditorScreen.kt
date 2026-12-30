package com.alananasss.kittytune.ui.player.mix

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.audio.automix.CurveOwner
import com.alananasss.kittytune.audio.automix.CurvePoint
import com.alananasss.kittytune.audio.automix.EffectTransitionMode
import com.alananasss.kittytune.audio.automix.EqTransitionMode
import com.alananasss.kittytune.audio.automix.FullTrackWaveformDecoder
import com.alananasss.kittytune.audio.automix.TransitionConfig
import com.alananasss.kittytune.audio.automix.TempoMatchMode
import com.alananasss.kittytune.audio.automix.bassLevelAt
import com.alananasss.kittytune.audio.automix.bassLevelInAt
import com.alananasss.kittytune.audio.automix.curveLevelAt
import com.alananasss.kittytune.audio.automix.effectWetAt
import com.alananasss.kittytune.audio.automix.filterInFractionAt
import com.alananasss.kittytune.audio.automix.filterOutFractionAt
import com.alananasss.kittytune.audio.automix.volumeInAt
import com.alananasss.kittytune.audio.automix.volumeOutAt
import com.alananasss.kittytune.data.local.BeatInfoEntity
import com.alananasss.kittytune.data.local.trustedAnchorMs
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.utils.makeTimeString
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlinx.coroutines.withTimeoutOrNull


private const val WINDOW_LEFT_FRACTION = 0.16f

private const val WINDOW_WIDTH_FRACTION = 0.66f

private val WaveBlueTip = Color(0xFF2B4BC9)
private val WaveBrownMid = Color(0xFFB5713A)
private val WaveCreamCore = Color(0xFFF5EFE0)
private val WaveIncomingCore = Color(0xFFCB8F5C)

private val WaveDimEdge = Color(0xFF646E7A)
private val WaveDimCore = Color(0xFFA2ACB8)

private val WaveFrameBlue = Color(0xFF4EA8DE)
private val WaveGreenTick = Color(0xFF1DB954)
private val WaveBeatTick = Color(0xFF9A9A9A)
private val WaveSubTick = Color(0xFF555555)
private val WavePanelBg = Color(0xFF1A1A1A)

private const val MAX_CURVE_POINTS = 8

private const val CURVE_POINT_MARGIN = 0.02f

@Composable
fun SpotifyFullWaveCanvas(
    trackA: Track,
    trackB: Track,
    config: TransitionConfig,
    bpmA: Float,
    bpmB: Float,
    waveA: FullTrackWaveformDecoder.DecodedWaveform?,
    waveB: FullTrackWaveformDecoder.DecodedWaveform?,
    waveProgressA: Float,
    waveProgressB: Float,
    waveFailedA: Boolean,
    waveFailedB: Boolean,
    beatInfoA: BeatInfoEntity?,
    beatInfoB: BeatInfoEntity?,
    isPreviewing: Boolean,
    previewProgress: Float,
    onAnchorChange: (Long) -> Unit,
    onBOffsetChange: (Long) -> Unit,
    onTogglePreview: () -> Unit,
    onRetryWaveA: () -> Unit = {},
    onRetryWaveB: () -> Unit = {},
    editSection: EditSection = EditSection.NONE,
    onCurvePoints: (CurveOwner, List<CurvePoint>) -> Unit = { _, _ -> },
    onDoneEditing: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current

    val durationA = waveA?.durationMs
        ?: trackA.actualDurationMs.takeIf { it > 0L }
        ?: trackA.durationMs?.takeIf { (it ?: 0L) > 0L } ?: 0L
    val durationB = waveB?.durationMs
        ?: trackB.actualDurationMs.takeIf { it > 0L }
        ?: trackB.durationMs?.takeIf { (it ?: 0L) > 0L } ?: 0L

    val beatMsA = when {
        bpmA > 0f -> 60_000f / bpmA
        bpmB > 0f -> 60_000f / bpmB
        else -> 500f
    }
    val beatMsB = if (bpmB > 0f) 60_000f / bpmB else 500f
    val windowMs = if (config.preset == com.alananasss.kittytune.audio.automix.MixPreset.NO_TRANSITION) {
        2_000L
    } else {
        (config.duration.beats * beatMsA).toLong()
    }

    val tempoScale = run {
        if (bpmA <= 0f || bpmB <= 0f) return@run 1f
        val playbackRatio = when (config.tempoMatch) {
            TempoMatchMode.ORIGINAL -> 1f
            TempoMatchMode.MATCH ->
                TransitionPreviewPlayer.calculateForcedBpmMatch(bpmA, bpmB).second
            TempoMatchMode.AUTO ->
                TransitionPreviewPlayer.calculateSpotifyBpmMatch(bpmA, bpmB).second
        }
        if (playbackRatio > 0f) 1f / playbackRatio else 1f
    }

    var rawAnchorMs by remember(trackA.id, trackB.id) {
        mutableLongStateOf(
            config.zoneStartMs.takeIf { it >= 0L }
                ?: (durationA - windowMs).coerceAtLeast(0L)
        )
    }
    var anchorCustom by remember(trackA.id, trackB.id) { mutableStateOf(config.zoneStartMs >= 0L) }
    var rawBOffsetMs by remember(trackA.id, trackB.id) {
        mutableLongStateOf(config.userNudgeOffsetMs)
    }
    var isDraggingWave by remember(trackA.id, trackB.id) { mutableStateOf(false) }

    LaunchedEffect(trackA.id, trackB.id, config.zoneStartMs) {
        if (!isDraggingWave) {
            if (config.zoneStartMs >= 0L) {
                rawAnchorMs = config.zoneStartMs
                anchorCustom = true
            } else {
                anchorCustom = false
                rawAnchorMs = (durationA - windowMs).coerceAtLeast(0L)
            }
        }
    }
    LaunchedEffect(trackA.id, trackB.id, config.userNudgeOffsetMs) {
        if (!isDraggingWave) {
            rawBOffsetMs = config.userNudgeOffsetMs
        }
    }

    val defaultAnchorMs = run {
        val rawDefault = (durationA - windowMs).coerceAtLeast(0L)
        val infoA = beatInfoA
        if (infoA != null && infoA.bpm > 0f && beatMsA > 50f && rawDefault > 0L) {
            val gridOrigin = infoA.trustedAnchorMs.toDouble()
            val step = beatMsA.toDouble()
            val k = kotlin.math.floor((rawDefault - gridOrigin) / step).toLong()
            (gridOrigin + k * step).toLong().coerceIn(0L, rawDefault)
        } else {
            rawDefault
        }
    }
    val maxAnchorA = (durationA - 1_500L).coerceAtLeast(0L)
    val anchorMs = if (anchorCustom) {
        rawAnchorMs.coerceIn(0L, maxAnchorA)
    } else {
        defaultAnchorMs
    }

    LaunchedEffect(trackA.id, trackB.id, durationA) {
        if (!anchorCustom) return@LaunchedEffect
        if (durationA <= 0L) return@LaunchedEffect
        val maxStart = (durationA - 1_500L).coerceAtLeast(0L)
        if (rawAnchorMs > maxStart) {
            rawAnchorMs = maxStart
            onAnchorChange(maxStart)
        }
    }
    val minBOffset = -(windowMs - 1_500L).coerceAtLeast(0L)
    val maxBOffset = (durationB - 1_500L).coerceAtLeast(0L)
    val bStartMs = if (rawBOffsetMs != -1L) {
        rawBOffsetMs.coerceIn(minBOffset, maxBOffset)
    } else {
        beatInfoB?.mixInPointMs?.takeIf { it >= 0L }?.coerceIn(0L, maxBOffset) ?: 0L
    }

    var ppsOverride by remember(trackA.id, trackB.id) { mutableFloatStateOf(-1f) }

    BoxWithConstraints(modifier = modifier) {
        val panelW = maxWidth
        val panelWpx = with(density) { panelW.toPx() }
        val panelHpx = with(density) { maxHeight.toPx() }

        val windowLeftX = panelWpx * WINDOW_LEFT_FRACTION
        val defaultPps = if (windowMs > 0L) {
            (panelWpx * WINDOW_WIDTH_FRACTION) / (windowMs / 1000f)
        } else {
            panelWpx / 30f
        }
        val minPps = defaultPps * 0.35f
        val maxPps = defaultPps * 6f
        val pxPerSec = if (ppsOverride > 0f) ppsOverride.coerceIn(minPps, maxPps) else defaultPps

        val padPx = panelHpx * 0.045f
        val stripHpx = panelHpx * 0.085f
        val bandHpx = (panelHpx - padPx * 2f - stripHpx) / 2f
        val aTopPx = padPx
        val aCenterPx = padPx + bandHpx / 2f
        val aBottomPx = padPx + bandHpx
        val stripTopPx = aBottomPx
        val stripMidPx = stripTopPx + stripHpx / 2f
        val bTopPx = stripTopPx + stripHpx
        val bCenterPx = bTopPx + bandHpx / 2f
        val bBottomPx = bTopPx + bandHpx

        fun timeToXA(ms: Float): Float = windowLeftX + (ms - anchorMs) / 1000f * pxPerSec
        val windowRightX = timeToXA((anchorMs + windowMs).toFloat())
        val windowPx = (windowRightX - windowLeftX).coerceAtLeast(2f)
        val xOfBZero = windowLeftX - bStartMs * tempoScale / 1000f * pxPerSec

        val refPeakA = remember(waveA) { computeWaveReferencePeak(waveA?.peaks) }
        val refPeakB = remember(waveB) { computeWaveReferencePeak(waveB?.peaks) }

        val currentPps by rememberUpdatedState(pxPerSec)
        val currentDefaultPps by rememberUpdatedState(defaultPps)
        val currentMinPps by rememberUpdatedState(minPps)
        val currentMaxPps by rememberUpdatedState(maxPps)
        val currentAnchorMs by rememberUpdatedState(anchorMs)
        val currentBStart by rememberUpdatedState(bStartMs)
        val currentDurA by rememberUpdatedState(durationA)
        val currentDurB by rememberUpdatedState(durationB)
        val currentWindowMs by rememberUpdatedState(windowMs)
        val currentStripTopPx by rememberUpdatedState(stripTopPx)
        val currentStripBottomPx by rememberUpdatedState(bTopPx)
        val currentTempoScale by rememberUpdatedState(tempoScale)
        val currentOnAnchor by rememberUpdatedState(onAnchorChange)
        val currentOnBOffset by rememberUpdatedState(onBOffsetChange)

        val currentEditSection by rememberUpdatedState(editSection)
        val currentConfig by rememberUpdatedState(config)
        val currentOnCurvePoints by rememberUpdatedState(onCurvePoints)
        val currentWindowLeftX by rememberUpdatedState(windowLeftX)
        val currentWindowPx by rememberUpdatedState(windowPx)
        val currentABottomPx by rememberUpdatedState(aBottomPx)
        val currentBBottomPx by rememberUpdatedState(bBottomPx)
        val currentBandHeightPx by rememberUpdatedState(bandHpx)

        val currentBeatInfoA by rememberUpdatedState(beatInfoA)
        val currentBeatInfoB by rememberUpdatedState(beatInfoB)
        val currentBeatMsA by rememberUpdatedState(beatMsA)
        val currentBeatMsB by rememberUpdatedState(beatMsB)
        val waveHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current

        val snapPxThreshold = with(density) { 5.dp.toPx() }

        fun magneticSnapToBeat(
            rawMs: Long,
            startMs: Long,
            info: BeatInfoEntity?,
            beatPeriodMs: Float,
            maxMs: Long,
            pxPerSecForDeck: Float,
            minMs: Long = 0L,
        ): Pair<Long, Boolean> {
            val bpm = info?.bpm ?: 0f
            if (bpm <= 0f || beatPeriodMs <= 50f || pxPerSecForDeck <= 1f) return rawMs to false
            val gridAnchor = info!!.trustedAnchorMs.toDouble()
            val step = beatPeriodMs.toDouble()
            val nearestIdx = kotlin.math.round((rawMs - gridAnchor) / step).toLong()
            val upper = maxMs.coerceAtLeast(minMs)
            val snapped = (gridAnchor + nearestIdx * step).toLong().coerceIn(minMs, upper)
            if (snapped == startMs) return rawMs to false
            val snapWindowMs = (snapPxThreshold / pxPerSecForDeck * 1000f).toLong().coerceIn(10L, 35L)
            return if (abs(snapped - rawMs) <= snapWindowMs) snapped to true else rawMs to false
        }

        val gestureModifier = Modifier.pointerInput(trackA.id, trackB.id) {
            val slop = viewConfiguration.touchSlop
            var lastTapUpMs = 0L
            var lastTapX = 0f
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.isConsumed) return@awaitEachGesture
                val mode = when {
                    down.position.y < currentStripTopPx -> 1
                    down.position.y > currentStripBottomPx -> 2
                    else -> 0
                }
                if (mode == 0) return@awaitEachGesture
                var active = false
                var verticalBail = false
                var pinch = false
                var lastSpan = 1f
                var totalDx = 0f
                var totalDy = 0f
                var dragExactMs = 0.0
                var dragStartMs = 0L
                val firstId = down.id
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            val span = (pressed[0].position - pressed[1].position)
                                .getDistance().coerceAtLeast(1f)
                            if (!pinch) {
                                pinch = true
                                active = true
                                lastSpan = span
                            }
                            val basePps = if (ppsOverride > 0f) ppsOverride else currentDefaultPps
                            ppsOverride = (basePps * span / lastSpan)
                                .coerceIn(currentMinPps, currentMaxPps)
                            lastSpan = span
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        if (pinch) break
                        val change = event.changes.firstOrNull { it.id == firstId } ?: break
                        if (!change.pressed) break
                        val delta = change.positionChange()
                        val dx = delta.x
                        val dy = delta.y
                        totalDx += dx
                        totalDy += dy
                        if (!active && !verticalBail) {
                            if (abs(totalDy) > slop * 1.4f && abs(totalDy) > abs(totalDx) * 1.35f) {
                                verticalBail = true
                                break
                            }
                            if (abs(totalDx) > slop * 0.45f && abs(totalDx) >= abs(totalDy) * 0.7f) {
                                active = true
                                isDraggingWave = true
                                if (mode == 1) {
                                    dragStartMs = currentAnchorMs
                                    rawAnchorMs = dragStartMs
                                    anchorCustom = true
                                    dragExactMs = dragStartMs.toDouble()
                                } else {
                                    dragStartMs = currentBStart
                                    rawBOffsetMs = dragStartMs
                                    dragExactMs = dragStartMs.toDouble()
                                }
                            }
                        }
                        if (active && (dx != 0f || dy != 0f)) {
                            when (mode) {
                                1 -> {
                                    val maxA = (currentDurA - 1_500L).coerceAtLeast(0L).toDouble()
                                    dragExactMs = (dragExactMs - dx.toDouble() / currentPps.toDouble() * 1000.0)
                                        .coerceIn(0.0, maxA)
                                    rawAnchorMs = dragExactMs.toLong()
                                }
                                2 -> {
                                    val minB = -(currentWindowMs - 1_500L).coerceAtLeast(0L).toDouble()
                                    val maxB = (currentDurB - 1_500L).coerceAtLeast(0L).toDouble()
                                    dragExactMs = (dragExactMs - dx.toDouble() * 1000.0 / (currentPps.toDouble() * currentTempoScale.toDouble()))
                                        .coerceIn(minB, maxB)
                                    val cand = dragExactMs.toLong()
                                    rawBOffsetMs = if (cand in -49L..-1L) 0L else cand
                                }
                            }
                            change.consume()
                        }
                    }
                } finally {
                    isDraggingWave = false
                }
                if (verticalBail) return@awaitEachGesture
                if (!active && !pinch) {
                    val now = System.currentTimeMillis()
                    if (now - lastTapUpMs < 320L && abs(down.position.x - lastTapX) < 48f) {
                        ppsOverride = -1f
                        lastTapUpMs = 0L
                    } else {
                        lastTapUpMs = now
                        lastTapX = down.position.x
                    }
                }
                if (!pinch && active && mode == 1) {
                    val maxA = (currentDurA - 1_500L).coerceAtLeast(0L)
                    val (finalA, snapped) = magneticSnapToBeat(
                        rawMs = rawAnchorMs,
                        startMs = dragStartMs,
                        info = currentBeatInfoA,
                        beatPeriodMs = currentBeatMsA,
                        maxMs = maxA,
                        pxPerSecForDeck = currentPps,
                    )
                    rawAnchorMs = finalA
                    if (snapped) waveHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnAnchor(finalA)
                }
                if (!pinch && active && mode == 2) {
                    val minB = -(currentWindowMs - 1_500L).coerceAtLeast(0L)
                    val maxB = (currentDurB - 1_500L).coerceAtLeast(0L)
                    val infoA = currentBeatInfoA
                    val infoB = currentBeatInfoB
                    val phaseAlignedB: Pair<Long, Boolean> = if (
                        currentConfig.tempoMatch != TempoMatchMode.ORIGINAL &&
                        infoA != null && infoA.bpm > 0f && currentBeatMsA > 50f &&
                        infoB != null && infoB.bpm > 0f && currentBeatMsB > 50f
                    ) {
                        val aPhaseFrac = (((currentAnchorMs - infoA.trustedAnchorMs).toDouble() % currentBeatMsA.toDouble()) + currentBeatMsA.toDouble()) % currentBeatMsA.toDouble() / currentBeatMsA.toDouble()
                        val bStep = currentBeatMsB.toDouble()
                        val targetPhaseOffsetB = infoB.trustedAnchorMs.toDouble() + aPhaseFrac * bStep
                        val nearestIdx = kotlin.math.round((rawBOffsetMs - targetPhaseOffsetB) / bStep).toLong()
                        val snapped = (targetPhaseOffsetB + nearestIdx * bStep).toLong().coerceIn(minB, maxB)
                        val snapWinMs = (with(density) { 8.dp.toPx() } / (currentPps * currentTempoScale).coerceAtLeast(1f) * 1000f)
                            .toLong().coerceIn(15L, 55L)
                        if (snapped != dragStartMs && abs(snapped - rawBOffsetMs) <= snapWinMs) {
                            snapped to true
                        } else {
                            magneticSnapToBeat(
                                rawMs = rawBOffsetMs,
                                startMs = dragStartMs,
                                info = infoB,
                                beatPeriodMs = currentBeatMsB,
                                maxMs = maxB,
                                pxPerSecForDeck = currentPps * currentTempoScale,
                                minMs = minB,
                            )
                        }
                    } else {
                        magneticSnapToBeat(
                            rawMs = rawBOffsetMs,
                            startMs = dragStartMs,
                            info = infoB,
                            beatPeriodMs = currentBeatMsB,
                            maxMs = maxB,
                            pxPerSecForDeck = currentPps * currentTempoScale,
                            minMs = minB,
                        )
                    }
                    val safeFinalB = if (phaseAlignedB.first in -49L..-1L) 0L else phaseAlignedB.first
                    rawBOffsetMs = safeFinalB
                    if (phaseAlignedB.second) waveHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnBOffset(safeFinalB)
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(16.dp))
                .background(WavePanelBg)
                .then(gestureModifier),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f || windowPx <= 0f) return@Canvas

                val pxPerMsA = pxPerSec / 1000f
                val pxPerMsB = pxPerSec * tempoScale / 1000f

                val activeLoopSpanMsA = run {
                    val reqBeats = config.loopMode.beats
                    val halfBeats = if (beatMsA > 0f) floor((windowMs / 2f) / beatMsA).toInt() else 0
                    val effBeats = reqBeats.coerceAtMost(halfBeats)
                    if (effBeats >= 1 && effBeats * beatMsA >= 250f) (effBeats * beatMsA) else 0f
                }
                val wa = waveA
                if (wa != null && wa.peaks.isNotEmpty() && wa.peaksPerSecond > 0 && durationA > 0L) {
                    drawWaveBars(
                        peaks = wa.peaks,
                        samplesPerSecond = wa.peaksPerSecond,
                        durationMs = durationA,
                        refPeak = refPeakA,
                        xOfZero = timeToXA(0f),
                        pxPerMs = pxPerMsA,
                        cy = aCenterPx,
                        half = bandHpx * 0.46f,
                        width = w,
                        windowLeftX = windowLeftX,
                        windowRightX = windowRightX,
                        activeOuter = WaveBlueTip,
                        activeMid = WaveBrownMid,
                        activeCore = WaveCreamCore,
                        dimOuter = WaveDimEdge,
                        dimCore = WaveDimCore,
                        loopWindowStartMs = anchorMs.toFloat(),
                        loopSpanMs = activeLoopSpanMsA,
                    )
                }
                val wb = waveB
                if (wb != null && wb.peaks.isNotEmpty() && wb.peaksPerSecond > 0 && durationB > 0L) {
                    drawWaveBars(
                        peaks = wb.peaks,
                        samplesPerSecond = wb.peaksPerSecond,
                        durationMs = durationB,
                        refPeak = refPeakB,
                        xOfZero = xOfBZero,
                        pxPerMs = pxPerMsB,
                        cy = bCenterPx,
                        half = bandHpx * 0.46f,
                        width = w,
                        windowLeftX = windowLeftX,
                        windowRightX = windowRightX,
                        activeOuter = WaveBlueTip,
                        activeMid = WaveBrownMid,
                        activeCore = WaveIncomingCore,
                        dimOuter = WaveDimEdge,
                        dimCore = WaveDimCore,
                    )
                }

                val fade = 12.dp.toPx()
                if (w > fade * 2f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(WavePanelBg.copy(alpha = 0.92f), Color.Transparent),
                            startX = 0f,
                            endX = fade,
                        ),
                        topLeft = Offset(0f, 0f),
                        size = Size(fade, h),
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, WavePanelBg.copy(alpha = 0.92f)),
                            startX = w - fade,
                            endX = w,
                        ),
                        topLeft = Offset(w - fade, 0f),
                        size = Size(fade, h),
                    )
                }

                drawLine(
                    color = Color.White.copy(alpha = 0.10f),
                    start = Offset(0f, stripTopPx),
                    end = Offset(w, stripTopPx),
                    strokeWidth = 1f,
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.10f),
                    start = Offset(0f, bTopPx),
                    end = Offset(w, bTopPx),
                    strokeWidth = 1f,
                )
                drawBeatStrip(
                    info = beatInfoA,
                    beatMs = beatMsA,
                    maxMs = durationA,
                    windowLeftX = windowLeftX,
                    windowRightX = windowRightX,
                    tickTopPx = stripTopPx,
                    tickBottomPx = stripMidPx,
                    xOfZero = timeToXA(0f),
                    pxPerMs = pxPerMsA,
                    width = w,
                )
                drawBeatStrip(
                    info = beatInfoB,
                    beatMs = beatMsB,
                    maxMs = durationB,
                    windowLeftX = windowLeftX,
                    windowRightX = windowRightX,
                    tickTopPx = stripMidPx,
                    tickBottomPx = bTopPx,
                    xOfZero = xOfBZero,
                    pxPerMs = pxPerMsB,
                    width = w,
                )

                val frameTop = 1.dp.toPx()
                val frameBottom = h - 1.dp.toPx()
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.04f),
                    topLeft = Offset(windowLeftX, frameTop),
                    size = Size(windowPx, frameBottom - frameTop),
                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                )
                val barCount = config.duration.bars
                if (barCount > 1 && config.preset != com.alananasss.kittytune.audio.automix.MixPreset.NO_TRANSITION) {
                    for (barIdx in 1 until barCount) {
                        val frac = barIdx.toFloat() / barCount.toFloat()
                        val gx = windowLeftX + frac * windowPx
                        if (gx in 0f..w) {
                            val isPhraseLine = barIdx % 4 == 0
                            drawLine(
                                color = Color.White.copy(alpha = if (isPhraseLine) 0.28f else 0.13f),
                                start = Offset(gx, frameTop),
                                end = Offset(gx, frameBottom),
                                strokeWidth = if (isPhraseLine) 1.dp.toPx() else 0.7.dp.toPx(),
                            )
                        }
                    }
                }
                drawRoundRect(
                    color = WaveFrameBlue,
                    topLeft = Offset(windowLeftX, frameTop),
                    size = Size(windowPx, frameBottom - frameTop),
                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.75f),
                    start = Offset(windowLeftX, frameTop),
                    end = Offset(windowLeftX, frameBottom),
                    strokeWidth = 1.dp.toPx(),
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.75f),
                    start = Offset(windowRightX, frameTop),
                    end = Offset(windowRightX, frameBottom),
                    strokeWidth = 1.dp.toPx(),
                )

                drawLine(
                    color = WaveGreenTick,
                    start = Offset(windowLeftX, 0f),
                    end = Offset(windowLeftX, h),
                    strokeWidth = 1.2.dp.toPx(),
                )

                val segs = 48
                val pointR = (bandHpx * 0.30f).coerceIn(4.5.dp.toPx(), 7.dp.toPx())

                fun levelToY(owner: CurveOwner, level: Float): Float = when (owner) {
                    CurveOwner.VOLUME_OUT, CurveOwner.EFFECT, CurveOwner.EQ_OUT, CurveOwner.FILTER_OUT ->
                        aBottomPx - level.coerceIn(0f, 1f) * bandHpx
                    CurveOwner.VOLUME_IN, CurveOwner.EQ_IN, CurveOwner.FILTER_IN ->
                        bBottomPx - level.coerceIn(0f, 1f) * bandHpx
                }

                fun drawHandCurve(points: List<CurvePoint>, owner: CurveOwner, color: Color, showPoints: Boolean) {
                    if (points.isEmpty()) return
                    val sorted = points.sortedBy { it.x }
                    var prevX = windowLeftX
                    var prevY = levelToY(owner, curveLevelAt(sorted, 0f) ?: 0f)
                    for (i in 1..segs * 2) {
                        val c = i.toFloat() / (segs * 2)
                        val x = windowLeftX + c * windowPx
                        val y = levelToY(owner, curveLevelAt(sorted, c) ?: 0f)
                        drawLine(color, Offset(prevX, prevY), Offset(x, y), 1.6.dp.toPx())
                        prevX = x; prevY = y
                    }
                    if (showPoints) {
                        sorted.forEach { pt ->
                            val cx = windowLeftX + pt.x * windowPx
                            val cy = levelToY(owner, pt.y)
                            drawCircle(Color.White, radius = pointR, center = Offset(cx, cy))
                            drawCircle(color, radius = pointR, center = Offset(cx, cy), style = Stroke(width = 1.5.dp.toPx()))
                        }
                    }
                }

                val curveMode = config.volumeCurve
                if (config.customVolumeOut.isEmpty()) {
                    var prevOutX = windowLeftX
                    var prevOutY = levelToY(CurveOwner.VOLUME_OUT, volumeOutAt(curveMode, 0f))
                    for (i in 1..segs) {
                        val p = i.toFloat() / segs
                        val x = windowLeftX + p * windowPx
                        val outY = levelToY(CurveOwner.VOLUME_OUT, volumeOutAt(curveMode, p))
                        drawLine(TransitionVolumeColor, Offset(prevOutX, prevOutY), Offset(x, outY), 1.4.dp.toPx())
                        prevOutX = x; prevOutY = outY
                    }
                } else {
                    drawHandCurve(
                        config.customVolumeOut, CurveOwner.VOLUME_OUT, TransitionVolumeColor,
                        showPoints = editSection == EditSection.VOLUME,
                    )
                }
                if (config.customVolumeIn.isEmpty()) {
                    var prevInX = windowLeftX
                    var prevInY = levelToY(CurveOwner.VOLUME_IN, volumeInAt(curveMode, 0f))
                    for (i in 1..segs) {
                        val p = i.toFloat() / segs
                        val x = windowLeftX + p * windowPx
                        val inY = levelToY(CurveOwner.VOLUME_IN, volumeInAt(curveMode, p))
                        drawLine(TransitionVolumeColor, Offset(prevInX, prevInY), Offset(x, inY), 1.4.dp.toPx())
                        prevInX = x; prevInY = inY
                    }
                } else {
                    drawHandCurve(
                        config.customVolumeIn, CurveOwner.VOLUME_IN, TransitionVolumeColor,
                        showPoints = editSection == EditSection.VOLUME,
                    )
                }
                if (windowRightX < w) {
                    val inEndLevel = curveLevelAt(config.customVolumeIn, 1f) ?: volumeInAt(curveMode, 1f)
                    val inEndY = levelToY(CurveOwner.VOLUME_IN, inEndLevel)
                    drawLine(
                        color = TransitionVolumeColor.copy(alpha = 0.30f),
                        start = Offset(windowRightX, inEndY),
                        end = Offset(w, inEndY),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                if (config.customEqOut.isEmpty()) {
                    if (config.eqMode != EqTransitionMode.NONE) {
                        var prevBassX = windowLeftX
                        var prevBassY = levelToY(CurveOwner.EQ_OUT, bassLevelAt(config.eqMode, 0f))
                        for (i in 1..segs) {
                            val p = i.toFloat() / segs
                            val x = windowLeftX + p * windowPx
                            val y = levelToY(CurveOwner.EQ_OUT, bassLevelAt(config.eqMode, p))
                            drawLine(TransitionEqColor, Offset(prevBassX, prevBassY), Offset(x, y), 1.3.dp.toPx())
                            prevBassX = x; prevBassY = y
                        }
                    }
                } else {
                    drawHandCurve(
                        config.customEqOut, CurveOwner.EQ_OUT, TransitionEqColor,
                        showPoints = editSection == EditSection.EQ,
                    )
                }
                if (config.customEqIn.isEmpty()) {
                    if (config.eqMode != EqTransitionMode.NONE) {
                        var prevBassX = windowLeftX
                        var prevBassY = levelToY(CurveOwner.EQ_IN, bassLevelInAt(config.eqMode, 0f))
                        for (i in 1..segs) {
                            val p = i.toFloat() / segs
                            val x = windowLeftX + p * windowPx
                            val y = levelToY(CurveOwner.EQ_IN, bassLevelInAt(config.eqMode, p))
                            drawLine(TransitionEqColor, Offset(prevBassX, prevBassY), Offset(x, y), 1.3.dp.toPx())
                            prevBassX = x; prevBassY = y
                        }
                    }
                } else {
                    drawHandCurve(
                        config.customEqIn, CurveOwner.EQ_IN, TransitionEqColor,
                        showPoints = editSection == EditSection.EQ,
                    )
                }

                var sweepPrevX: Float? = null
                var sweepPrevY: Float? = null
                if (config.customFilterOut.isEmpty()) {
                    for (i in 0..segs) {
                        val p = i.toFloat() / segs
                        val frac = filterOutFractionAt(config.filterMode, p)
                        if (frac != null) {
                            val x = windowLeftX + p * windowPx
                            val y = levelToY(CurveOwner.FILTER_OUT, frac)
                            if (sweepPrevX != null && sweepPrevY != null) {
                                drawLine(
                                    color = TransitionFilterColor,
                                    start = Offset(sweepPrevX, sweepPrevY),
                                    end = Offset(x, y),
                                    strokeWidth = 1.2.dp.toPx(),
                                )
                            }
                            sweepPrevX = x; sweepPrevY = y
                        } else {
                            sweepPrevX = null; sweepPrevY = null
                        }
                    }
                } else {
                    drawHandCurve(
                        config.customFilterOut, CurveOwner.FILTER_OUT, TransitionFilterColor,
                        showPoints = editSection == EditSection.FILTER,
                    )
                }
                sweepPrevX = null; sweepPrevY = null
                if (config.customFilterIn.isEmpty()) {
                    for (i in 0..segs) {
                        val p = i.toFloat() / segs
                        val frac = filterInFractionAt(config.filterMode, p)
                        if (frac != null) {
                            val x = windowLeftX + p * windowPx
                            val y = levelToY(CurveOwner.FILTER_IN, frac)
                            if (sweepPrevX != null && sweepPrevY != null) {
                                drawLine(
                                    color = TransitionFilterColor,
                                    start = Offset(sweepPrevX, sweepPrevY),
                                    end = Offset(x, y),
                                    strokeWidth = 1.2.dp.toPx(),
                                )
                            }
                            sweepPrevX = x; sweepPrevY = y
                        } else {
                            sweepPrevX = null; sweepPrevY = null
                        }
                    }
                } else {
                    drawHandCurve(
                        config.customFilterIn, CurveOwner.FILTER_IN, TransitionFilterColor,
                        showPoints = editSection == EditSection.FILTER,
                    )
                }

                if (config.customEffect.isEmpty()) {
                    if (config.effectMode != EffectTransitionMode.NONE) {
                        var prevFxX = windowLeftX
                        var prevFxY = levelToY(CurveOwner.EFFECT, effectWetAt(config.effectMode, 0f))
                        for (i in 1..segs) {
                            val p = i.toFloat() / segs
                            val x = windowLeftX + p * windowPx
                            val y = levelToY(CurveOwner.EFFECT, effectWetAt(config.effectMode, p))
                            drawLine(TransitionEffectsColor, Offset(prevFxX, prevFxY), Offset(x, y), 1.dp.toPx())
                            prevFxX = x; prevFxY = y
                        }
                    }
                } else {
                    drawHandCurve(
                        config.customEffect, CurveOwner.EFFECT, TransitionEffectsColor,
                        showPoints = editSection == EditSection.EFFECTS,
                    )
                }

                val loopBeatsCount = config.loopMode.beats
                val loopHalfBeats = if (beatMsA > 0f) {
                    floor((windowMs / 2f) / beatMsA).toInt()
                } else 0
                val effectiveLoopBeats = loopBeatsCount.coerceAtMost(loopHalfBeats)
                if (effectiveLoopBeats >= 1 && effectiveLoopBeats * beatMsA >= 250f) {
                    val loopW = (effectiveLoopBeats * beatMsA * pxPerMsA).coerceAtMost(windowPx)
                    val rectLeft = windowLeftX + 1.5.dp.toPx()
                    val rectTop = aTopPx + 1.5.dp.toPx()
                    val rectSize = Size(
                        (loopW - 3.dp.toPx()).coerceAtLeast(4.dp.toPx()),
                        (stripTopPx - aTopPx - 3.dp.toPx()).coerceAtLeast(4.dp.toPx()),
                    )
                    drawRoundRect(
                        color = TransitionLoopColor.copy(alpha = 0.12f),
                        topLeft = Offset(rectLeft, rectTop),
                        size = rectSize,
                        cornerRadius = CornerRadius(4.5.dp.toPx(), 4.5.dp.toPx()),
                    )
                    drawRoundRect(
                        color = TransitionLoopColor,
                        topLeft = Offset(rectLeft, rectTop),
                        size = rectSize,
                        cornerRadius = CornerRadius(4.5.dp.toPx(), 4.5.dp.toPx()),
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }

                if (isPreviewing) {
                    val x = windowLeftX + previewProgress * windowPx
                    if (x >= 0f && x <= w) {
                        drawLine(
                            color = Color.White.copy(alpha = 0.28f),
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = 3.5.dp.toPx(),
                        )
                        drawLine(
                            color = WaveGreenTick,
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = 1.2.dp.toPx(),
                        )
                    }
                }
            }

            if (editSection != EditSection.NONE) {
                val haptics = LocalHapticFeedback.current
                val curveEditModifier = Modifier.pointerInput(editSection, trackA.id, trackB.id) {
                    val slop = viewConfiguration.touchSlop
                    val longPressMs = viewConfiguration.longPressTimeoutMillis
                    val hitRadiusPx = with(density) { 22.dp.toPx() }

                    fun ownerFor(section: EditSection, pos: Offset): CurveOwner? = when (section) {
                        EditSection.VOLUME -> when {
                            pos.y < currentStripTopPx -> CurveOwner.VOLUME_OUT
                            pos.y > currentStripBottomPx -> CurveOwner.VOLUME_IN
                            else -> null
                        }
                        EditSection.FILTER -> when {
                            pos.y < currentStripTopPx -> CurveOwner.FILTER_OUT
                            pos.y > currentStripBottomPx -> CurveOwner.FILTER_IN
                            else -> null
                        }
                        EditSection.EFFECTS -> if (pos.y < currentStripTopPx) CurveOwner.EFFECT else null
                        EditSection.EQ -> when {
                            pos.y < currentStripTopPx -> CurveOwner.EQ_OUT
                            pos.y > currentStripBottomPx -> CurveOwner.EQ_IN
                            else -> null
                        }
                        else -> null
                    }

                    fun pxToCurveX(px: Float): Float =
                        ((px - currentWindowLeftX) / currentWindowPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    fun curveXToPx(cx: Float): Float = currentWindowLeftX + cx * currentWindowPx
                    fun pyToLevel(owner: CurveOwner, py: Float): Float = when (owner) {
                        CurveOwner.VOLUME_OUT, CurveOwner.EFFECT, CurveOwner.EQ_OUT, CurveOwner.FILTER_OUT ->
                            ((currentABottomPx - py) / currentBandHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        CurveOwner.VOLUME_IN, CurveOwner.EQ_IN, CurveOwner.FILTER_IN ->
                            ((currentBBottomPx - py) / currentBandHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    }
                    fun levelToPy(owner: CurveOwner, level: Float): Float = when (owner) {
                        CurveOwner.VOLUME_OUT, CurveOwner.EFFECT, CurveOwner.EQ_OUT, CurveOwner.FILTER_OUT ->
                            currentABottomPx - level.coerceIn(0f, 1f) * currentBandHeightPx
                        CurveOwner.VOLUME_IN, CurveOwner.EQ_IN, CurveOwner.FILTER_IN ->
                            currentBBottomPx - level.coerceIn(0f, 1f) * currentBandHeightPx
                    }

                    fun withMovedPoint(points: List<CurvePoint>, index: Int, x: Float, y: Float): List<CurvePoint> {
                        val lo = (points.getOrNull(index - 1)?.x?.plus(CURVE_POINT_MARGIN) ?: 0f)
                            .coerceAtMost(1f)
                        val hi = (points.getOrNull(index + 1)?.x?.minus(CURVE_POINT_MARGIN) ?: 1f)
                            .coerceAtLeast(0f)
                        val cx = if (lo <= hi) x.coerceIn(lo, hi) else points[index].x
                        return points.toMutableList().apply { set(index, CurvePoint(cx, y)) }
                    }

                    suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.drainUntilUp() {
                        while (true) {
                            val ev = awaitPointerEvent()
                            ev.changes.forEach { it.consume() }
                            if (ev.changes.none { it.pressed }) break
                        }
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.isConsumed) return@awaitEachGesture
                        val owner = ownerFor(currentEditSection, down.position) ?: return@awaitEachGesture

                        val points = currentConfig.curvePoints(owner)
                        var dragIndex = -1
                        var best = hitRadiusPx * hitRadiusPx
                        points.forEachIndexed { i, pt ->
                            val dx = curveXToPx(pt.x) - down.position.x
                            val dy = levelToPy(owner, pt.y) - down.position.y
                            val d2 = dx * dx + dy * dy
                            if (d2 < best) { best = d2; dragIndex = i }
                        }

                        if (dragIndex >= 0) {
                            down.consume()
                            var moved = false
                            var deleteFired = false
                            val downAt = System.currentTimeMillis()
                            val longPressDeadline = downAt + longPressMs
                            while (true) {
                                val waitMs = if (!deleteFired && !moved) {
                                    (longPressDeadline - System.currentTimeMillis()).coerceIn(1L, 60_000L)
                                } else 60_000L
                                val event = withTimeoutOrNull(waitMs) { awaitPointerEvent() }
                                if (event == null) {
                                    if (!deleteFired && !moved &&
                                        System.currentTimeMillis() - downAt >= longPressMs
                                    ) {
                                        deleteFired = true
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        currentOnCurvePoints(
                                            owner,
                                            if (points.size <= 1) {
                                                listOf(CurvePoint(points[dragIndex].x, 0f))
                                            } else {
                                                points.filterIndexed { idx, _ -> idx != dragIndex }
                                            },
                                        )
                                    }
                                    if (deleteFired) {
                                        drainUntilUp()
                                        break
                                    }
                                    continue
                                }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val delta = change.positionChange()
                                if (!deleteFired && !moved && delta.getDistance() > slop) moved = true
                                if (!deleteFired && !moved &&
                                    System.currentTimeMillis() - downAt >= longPressMs
                                ) {
                                    deleteFired = true
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnCurvePoints(
                                        owner,
                                        if (points.size <= 1) {
                                            listOf(CurvePoint(points[dragIndex].x, 0f))
                                        } else {
                                            points.filterIndexed { idx, _ -> idx != dragIndex }
                                        },
                                    )
                                    change.consume()
                                    continue
                                }
                                if (moved) {
                                    currentOnCurvePoints(
                                        owner,
                                        withMovedPoint(
                                            points, dragIndex,
                                            pxToCurveX(change.position.x),
                                            pyToLevel(owner, change.position.y),
                                        ),
                                    )
                                    change.consume()
                                }
                            }
                        } else {
                            val windowRightEdgeX = currentWindowLeftX + currentWindowPx
                            if (down.position.x < currentWindowLeftX ||
                                down.position.x > windowRightEdgeX
                            ) return@awaitEachGesture
                            if (points.size >= MAX_CURVE_POINTS) {
                                down.consume()
                                drainUntilUp()
                                return@awaitEachGesture
                            }
                            val nx = pxToCurveX(down.position.x)
                            val ny = pyToLevel(owner, down.position.y)
                            if (points.any { abs(it.x - nx) < CURVE_POINT_MARGIN }) {
                                down.consume()
                                drainUntilUp()
                                return@awaitEachGesture
                            }
                            down.consume()
                            val at = points.count { it.x < nx }
                            var latest: List<CurvePoint> =
                                points.toMutableList().apply { add(at, CurvePoint(nx, ny)) }
                            currentOnCurvePoints(owner, latest)
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val delta = change.positionChange()
                                if (delta.getDistance() > slop) {
                                    latest = withMovedPoint(
                                        latest, at,
                                        pxToCurveX(change.position.x),
                                        pyToLevel(owner, change.position.y),
                                    )
                                    currentOnCurvePoints(owner, latest)
                                    change.consume()
                                }
                            }
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxSize().then(curveEditModifier))
            }

            if (editSection != EditSection.NONE) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .consumeDownEvents()
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = TransitionPlayheadColor,
                        contentColor = Color.Black,
                        modifier = Modifier
                            .clickable { onDoneEditing() },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.curve_editor_done),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            val windowLeftDp = with(density) { windowLeftX.toDp() }
            val windowRightDp = with(density) { windowRightX.toDp() }
            val anchorLabelX = (windowLeftDp + 6.dp)
                .coerceAtMost(panelW - 70.dp)
                .coerceAtLeast(0.dp)
            Text(
                text = makeTimeString(anchorMs.coerceAtLeast(0L)),
                color = WaveGreenTick,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = anchorLabelX, y = 3.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
            val endLabelX = (windowRightDp + 6.dp)
                .coerceAtMost(panelW - 70.dp)
                .coerceAtLeast(0.dp)
            Text(
                text = makeTimeString((anchorMs + windowMs).coerceAtLeast(0L)),
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = endLabelX, y = (-4).dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )

            val stripMidDp = with(density) { stripMidPx.toDp() }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = panelW / 2 - 22.dp, y = stripMidDp - 12.dp)
                    .size(width = 44.dp, height = 24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xE6141414))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                    .clickable { onTogglePreview() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isPreviewing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }

            if (waveA == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = 48.dp, y = with(density) { aTopPx.toDp() } + 2.dp)
                        .then(if (waveFailedA) Modifier.consumeDownEvents() else Modifier)
                ) {
                    Text(
                        text = if (waveFailedA) {
                            stringResource(R.string.wave_unavailable)
                        } else {
                            stringResource(R.string.wave_loading_pct, (waveProgressA * 100).toInt())
                        },
                        color = if (waveFailedA) Color(0xFFFF7A7A) else Color.White.copy(alpha = 0.6f),
                        fontSize = 11.sp,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .then(if (waveFailedA) Modifier.clickable(onClick = onRetryWaveA) else Modifier),
                    )
                }
            }
            if (waveB == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = 48.dp, y = (-4).dp)
                        .then(if (waveFailedB) Modifier.consumeDownEvents() else Modifier)
                ) {
                    Text(
                        text = if (waveFailedB) {
                            stringResource(R.string.wave_unavailable)
                        } else {
                            stringResource(R.string.wave_loading_pct, (waveProgressB * 100).toInt())
                        },
                        color = if (waveFailedB) Color(0xFFFF7A7A) else Color.White.copy(alpha = 0.6f),
                        fontSize = 11.sp,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .then(if (waveFailedB) Modifier.clickable(onClick = onRetryWaveB) else Modifier),
                    )
                }
            }
        }
    }
}

private fun Modifier.consumeDownEvents(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!down.isConsumed) down.consume()
    }
}

private fun computeWaveReferencePeak(peaks: FloatArray?): Float {
    if (peaks == null || peaks.isEmpty()) return 1f
    val step = (peaks.size / 512).coerceAtLeast(1)
    val sample = ArrayList<Float>((peaks.size / step) + 1)
    var i = 0
    while (i < peaks.size) {
        val v = peaks[i]
        if (v > 0.001f) sample.add(v)
        i += step
    }
    if (sample.isEmpty()) return 1f
    sample.sort()
    val p96 = sample[(sample.size * 0.96f).toInt().coerceIn(0, sample.lastIndex)]
    return p96.coerceIn(0.15f, 1.0f)
}

private fun DrawScope.drawWaveBars(
    peaks: FloatArray,
    samplesPerSecond: Int,
    durationMs: Long,
    refPeak: Float,
    xOfZero: Float,
    pxPerMs: Float,
    cy: Float,
    half: Float,
    width: Float,
    windowLeftX: Float,
    windowRightX: Float,
    activeOuter: Color,
    activeMid: Color,
    activeCore: Color,
    dimOuter: Color,
    dimCore: Color,
    loopWindowStartMs: Float = 0f,
    loopSpanMs: Float = 0f,
) {
    if (pxPerMs <= 0f || durationMs <= 0L || refPeak <= 0f) return
    val pitchPx = 2.6.dp.toPx().coerceAtLeast(2.5f)
    val strokePx = 1.65.dp.toPx().coerceAtLeast(1.5f)
    val xStart = xOfZero.coerceAtLeast(0f)
    val xEnd = (xOfZero + durationMs * pxPerMs).coerceAtMost(width)
    if (xEnd <= xStart) return

    val firstBarIndex = kotlin.math.ceil(((xStart - xOfZero) / pitchPx).toDouble()).toInt().coerceAtLeast(0)
    val lastBarIndex = kotlin.math.floor(((xEnd - xOfZero) / pitchPx).toDouble()).toInt()
    val windowSamples = (samplesPerSecond * pitchPx / pxPerMs / 1000f).toInt().coerceAtLeast(1)

    for (barIdx in firstBarIndex..lastBarIndex) {
        val x = xOfZero + barIdx * pitchPx
        if (x < 0f || x > width) continue
        val rawTMs = (x - xOfZero) / pxPerMs
        val tMs = if (loopSpanMs > 0f && x in windowLeftX..windowRightX && rawTMs > loopWindowStartMs + loopSpanMs) {
            loopWindowStartMs + ((rawTMs - loopWindowStartMs) % loopSpanMs)
        } else {
            rawTMs
        }
        val center = ((tMs * samplesPerSecond) / 1000f).toInt()
        val jStart = (center - windowSamples / 2).coerceAtLeast(0)
        val jEnd = (center + windowSamples / 2 + 1).coerceAtMost(peaks.size)
        if (jStart >= jEnd) continue

        var peak = 0f
        var sumSq = 0f
        var count = 0
        var j = jStart
        while (j < jEnd) {
            val v = peaks[j]
            if (v > peak) peak = v
            sumSq += v * v
            count++
            j++
        }
        val rms = if (count > 0) kotlin.math.sqrt(sumSq / count) else 0f
        val normPeak = (peak / refPeak).coerceIn(0f, 1.05f)
        val normRms = (rms / refPeak).coerceIn(0f, 1.0f)
        val outerH = (normPeak.pow(1.25f) * half).coerceAtLeast(1.2.dp.toPx()).coerceAtMost(half)
        val midH = (normRms.pow(1.40f) * half * 0.84f).coerceAtMost(outerH)
        val coreH = (normRms.pow(1.65f) * half * 0.46f).coerceAtMost(midH)

        val inWindow = x in windowLeftX..windowRightX
        if (inWindow) {
            drawLine(
                color = activeOuter,
                start = Offset(x, cy - outerH),
                end = Offset(x, cy + outerH),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
            if (midH > 1.dp.toPx()) {
                drawLine(
                    color = activeMid,
                    start = Offset(x, cy - midH),
                    end = Offset(x, cy + midH),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
            }
            if (coreH > 0.8.dp.toPx()) {
                drawLine(
                    color = activeCore,
                    start = Offset(x, cy - coreH),
                    end = Offset(x, cy + coreH),
                    strokeWidth = strokePx * 0.85f,
                    cap = StrokeCap.Round,
                )
            }
        } else {
            drawLine(
                color = dimOuter,
                start = Offset(x, cy - outerH),
                end = Offset(x, cy + outerH),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
            if (midH > 1.dp.toPx()) {
                drawLine(
                    color = dimCore,
                    start = Offset(x, cy - midH * 0.85f),
                    end = Offset(x, cy + midH * 0.85f),
                    strokeWidth = strokePx * 0.9f,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}


private fun DrawScope.drawBeatStrip(
    info: BeatInfoEntity?,
    beatMs: Float,
    maxMs: Long,
    windowLeftX: Float,
    windowRightX: Float,
    tickTopPx: Float,
    tickBottomPx: Float,
    xOfZero: Float,
    pxPerMs: Float,
    width: Float,
) {
    val tickH = tickBottomPx - tickTopPx
    if (tickH <= 0f) return
    val tickCenterY = tickTopPx + tickH / 2f
    if (info == null) {
        drawLine(
            color = WaveSubTick.copy(alpha = 0.5f),
            start = Offset(0f, tickCenterY),
            end = Offset(width, tickCenterY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 9f)),
        )
        return
    }
    if (beatMs <= 0f || pxPerMs <= 0f) return
    val beatPx = beatMs * pxPerMs
    if (beatPx * 4f < 3f) return
    val subdiv = if (beatPx >= 26f) 4 else if (beatPx >= 7f) 1 else 0
    val stepMs = when (subdiv) {
        4 -> beatMs / 4f
        1 -> beatMs
        else -> beatMs * 4f
    }
    val origin = info.trustedAnchorMs

    val tVisibleStart = (0f - xOfZero) / pxPerMs
    val tVisibleEnd = (width - xOfZero) / pxPerMs
    val firstK = floor((tVisibleStart - origin) / stepMs).toInt()
    val lastK = ceil((tVisibleEnd - origin) / stepMs).toInt()
    var k = firstK
    while (k <= lastK) {
        val tMs = origin + k * stepMs
        val x = xOfZero + tMs * pxPerMs
        if (x >= -2f && x <= width + 2f && tMs >= 0f && tMs <= maxMs.toFloat()) {
            val inWindow = x >= windowLeftX && x <= windowRightX
            val alpha = if (inWindow) 1f else 0.42f
            val isDownbeat = when (subdiv) {
                4 -> (k % 16) == 0
                1 -> (k % 4) == 0
                else -> true
            }
            val isBeat = when (subdiv) {
                4 -> (k % 4) == 0
                1 -> true
                else -> false
            }
            val h = when {
                isDownbeat -> tickH * 0.92f
                isBeat -> tickH * 0.58f
                else -> tickH * 0.34f
            }
            val color = when {
                isDownbeat -> WaveGreenTick
                isBeat -> WaveBeatTick
                else -> WaveSubTick
            }
            drawLine(
                color = color.copy(alpha = alpha),
                start = Offset(x, tickCenterY - h / 2f),
                end = Offset(x, tickCenterY + h / 2f),
                strokeWidth = if (isDownbeat) 1.dp.toPx() else 0.6.dp.toPx(),
            )
        }
        k++
    }
}
