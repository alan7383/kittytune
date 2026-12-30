package com.alananasss.kittytune.audio.automix

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import kotlin.math.abs

data class BeatLockSync(
    val outPointMs: Long,
    val inStartMs: Long,
    val speed: Double,
    val prerollMs: Long,
) {
    fun expectedInMs(outPosMs: Long): Double = inStartMs + (outPosMs - outPointMs) * speed

    val prerollStartMs: Long
        get() = (inStartMs - prerollMs * speed).toLong().coerceAtLeast(0L)
}

class BeatLock(
    val sync: BeatLockSync,
    private val outgoing: Player,
    private val incoming: Player,
    private val baseSpeed: Float = 1f,
    private val basePitch: Float = 1f,
    private val logTag: String = "BeatLock",
    private val onLockDelayMs: ((Double) -> Unit)? = null,
    private val bidirectionalLeadLock: Boolean = false,
    private val onScrubbedBack: (() -> Unit)? = null,
    private val canApplyLeadShift: ((Double) -> Boolean)? = null,
    @Suppress("UNUSED_PARAMETER")
    incomingLatencyMs: (() -> Double)? = null,
) {
    private var lastInPos = Long.MIN_VALUE
    private var moving = false
    private var movingTicks = 0
    private var seeks = 0
    private var startupObserved = false
    private var playIssuedAtMs = 0L

    private var seekLatencyMs = learnedSeekLatencyMs
    private var appliedSpeed = 0f
    private var lastSpeedChangeAt = 0L
    private var lastSeekAt = 0L
    private var lastSeekWasClamped = false

    private val errSamples = DoubleArray(5)
    private var errSampleCount = 0
    private val retrimSamples = DoubleArray(3)
    private var retrimSampleCount = 0

    var lockedDelayMs: Double = 0.0
        private set

    private var delayLocked: Boolean = false

    var errorMs: Double = 0.0
        private set

    val effectiveErrorMs: Double
        get() = errorMs + lockedDelayMs

    val matchedSpeed: Float
        get() = (baseSpeed * sync.speed).toFloat().coerceIn(0.5f, 2.0f)

    fun markPlayIssued() {
        if (playIssuedAtMs == 0L) {
            playIssuedAtMs = SystemClock.elapsedRealtime()
        }
    }

    fun step() {
        val outPos = try { outgoing.currentPosition } catch (_: Exception) { return }
        val leadToTriggerMs = sync.outPointMs - outPos
        val earlyPadMs = if (onLockDelayMs != null) 380L else 140L
        val wallScale = baseSpeed.toDouble().coerceIn(0.5, 2.0)
        val earlyStartWindowMs = sync.prerollMs + ((startupLeadMs() + earlyPadMs) * wallScale).toLong()
        if (leadToTriggerMs > earlyStartWindowMs) {
            moving = false
            movingTicks = 0
            errSampleCount = 0
            retrimSampleCount = 0
            lastInPos = Long.MIN_VALUE
            startupObserved = false
            playIssuedAtMs = 0L
            delayLocked = false
            lockedDelayMs = 0.0
            if (onScrubbedBack != null) {
                onScrubbedBack.invoke()
                return
            }
            if (!bidirectionalLeadLock) {
                onLockDelayMs?.invoke(0.0)
            }
            runCatching {
                if (incoming.isPlaying) incoming.pause()
                if (abs(incoming.currentPosition - sync.prerollStartMs) > 80L) {
                    incoming.seekTo(sync.prerollStartMs)
                }
            }
            return
        } else if (!incoming.isPlaying && incoming.playbackState == Player.STATE_READY) {
            runCatching {
                incoming.volume = 0f
                incoming.play()
                if (playIssuedAtMs == 0L) playIssuedAtMs = SystemClock.elapsedRealtime()
            }
        }

        val wasMoving = moving
        if (!measure()) return
        val now = SystemClock.elapsedRealtime()

        if (!startupObserved) {
            startupObserved = true
            if (playIssuedAtMs > 0L) {
                val rawWall = (now - playIssuedAtMs).toDouble()
                if (rawWall in 60.0..520.0 && errorMs in -450.0..450.0) {
                    val wallStartup = rawWall.coerceIn(100.0, 480.0)
                    val effSpeed = matchedSpeed.toDouble().coerceAtLeast(0.25)
                    val effectiveStartup = if (errorMs > 40.0) {
                        maxOf(wallStartup, (errorMs / effSpeed).coerceAtMost(480.0))
                    } else {
                        wallStartup
                    }
                    learnedStartupLatencyMs = (learnedStartupLatencyMs * 0.65 + effectiveStartup * 0.35).coerceIn(140.0, 420.0)
                }
            }
        } else if (!wasMoving && seeks > 0 && !lastSeekWasClamped) {
            val effSpeed = matchedSpeed.toDouble().coerceAtLeast(0.25)
            val observed = (seekLatencyMs + errorMs / effSpeed).coerceIn(280.0, 680.0)
            seekLatencyMs = seekLatencyMs * 0.3 + observed * 0.7
            learnedSeekLatencyMs = (learnedSeekLatencyMs * 0.7 + seekLatencyMs * 0.3).coerceIn(300.0, 640.0)
        }

        movingTicks++

        if (onLockDelayMs != null) {
            if (delayLocked) {
                if (leadToTriggerMs >= 160L) {
                    val effErr = errorMs + lockedDelayMs
                    if (abs(effErr) <= 18.0) {
                        retrimSampleCount = 0
                        return
                    }
                    if (retrimSampleCount < retrimSamples.size) {
                        retrimSamples[retrimSampleCount++] = errorMs
                        if (retrimSampleCount < retrimSamples.size) return
                    } else {
                        retrimSamples[0] = retrimSamples[1]
                        retrimSamples[1] = retrimSamples[2]
                        retrimSamples[2] = errorMs
                    }
                    val rs = retrimSamples.copyOf().apply { sort() }
                    val medErr = rs[1]
                    val medEff = medErr + lockedDelayMs
                    if (abs(medEff) >= 20.0) {
                        if (bidirectionalLeadLock) {
                            val newTotalShift = (-medErr).coerceIn(-650.0, 900.0)
                            if (abs(newTotalShift - lockedDelayMs) >= 15.0 &&
                                (canApplyLeadShift == null || canApplyLeadShift.invoke(newTotalShift))
                            ) {
                                lockedDelayMs = newTotalShift
                                retrimSampleCount = 0
                                onLockDelayMs.invoke(newTotalShift)
                                Log.d(
                                    logTag,
                                    "BeatLock seam-lead-retrim: effErr=%.1fms -> totalShift=%.1fms".format(
                                        medEff, newTotalShift,
                                    ),
                                )
                            }
                        } else if (medErr in -1_200.0..12.0) {
                            val newDelay = (-medErr).coerceIn(0.0, 1_200.0)
                            if (abs(newDelay - lockedDelayMs) >= 15.0) {
                                lockedDelayMs = newDelay
                                retrimSampleCount = 0
                                onLockDelayMs.invoke(newDelay)
                                Log.d(
                                    logTag,
                                    "BeatLock delay-retrim: effErr=%.1fms -> muted FIFO delay=%.1fms".format(
                                        medEff, newDelay,
                                    ),
                                )
                            }
                        } else if (medErr > 45.0) {
                            if (lockedDelayMs > 0.5) {
                                lockedDelayMs = 0.0
                                onLockDelayMs.invoke(0.0)
                            }
                            retrimSampleCount = 0
                            if (seeks < MAX_SEEKS && leadToTriggerMs >= MIN_LEAD_FOR_SEEK_MS) {
                                delayLocked = false
                                errSampleCount = 0
                            }
                        }
                    }
                }
                return
            }
            val minTicks = if (seeks > 0) 3 else 6
            val needSamples = if (seeks > 0) 3 else errSamples.size
            if (movingTicks < minTicks) return
            if (errSampleCount < needSamples) {
                errSamples[errSampleCount++] = errorMs
                if (errSampleCount < needSamples) return
            } else {
                for (i in 0 until needSamples - 1) errSamples[i] = errSamples[i + 1]
                errSamples[needSamples - 1] = errorMs
            }

            val sorted = errSamples.copyOf(needSamples).apply { sort() }
            val medianErr = sorted[needSamples / 2]
            if (!bidirectionalLeadLock && leadToTriggerMs > 650L) {
                val spread = sorted[needSamples - 1] - sorted[0]
                if (spread > 40.0) return
            }

            if (bidirectionalLeadLock) {
                if (medianErr in -8.0..8.0) {
                    delayLocked = true
                    return
                }
                val shiftMs = (-medianErr).coerceIn(-650.0, 900.0)
                if (canApplyLeadShift != null && !canApplyLeadShift.invoke(shiftMs)) {
                    delayLocked = true
                    Log.w(
                        logTag,
                        "BeatLock seam-lead-lock skipped: err=%.1fms (shift=%.1fms unapplicable after seam started)".format(
                            medianErr, shiftMs,
                        ),
                    )
                    return
                }
                lockedDelayMs = shiftMs
                delayLocked = true
                onLockDelayMs.invoke(shiftMs)
                Log.d(
                    logTag,
                    "BeatLock seam-lead-lock: err=%.1fms -> shiftSeamLead=%.1fms (seeks=0)".format(
                        medianErr, shiftMs,
                    ),
                )
                return
            }

            if (medianErr in -900.0..-8.0) {
                val delayMs = -medianErr
                lockedDelayMs = delayMs
                delayLocked = true
                onLockDelayMs.invoke(delayMs)
                Log.d(
                    logTag,
                    "BeatLock delay-lock: ahead by %.1fms -> muted FIFO delay=%.1fms (seeks=%d)".format(
                        delayMs, delayMs, seeks,
                    ),
                )
                return
            }

            if (medianErr in -8.0..25.0) {
                return
            }

            if ((medianErr > 25.0 || medianErr < -900.0) &&
                seeks < MAX_SEEKS &&
                leadToTriggerMs >= MIN_LEAD_FOR_SEEK_MS &&
                now - lastSeekAt >= MIN_SEEK_INTERVAL_MS
            ) {
                val aimAheadMs = 200.0
                val rawAim = sync.expectedInMs(outgoing.currentPosition) + (seekLatencyMs + aimAheadMs) * matchedSpeed.toDouble()
                if (rawAim >= 0.0) {
                    seeks++
                    lastSeekAt = now
                    lastSeekWasClamped = false
                    Log.d(
                        logTag,
                        "BeatLock pre-roll: behind by %.0fms, aim-early seek %d to %.0fms (lat %.0f+%.0fms)".format(
                            medianErr, seeks, rawAim, seekLatencyMs, aimAheadMs,
                        ),
                    )
                    runCatching { incoming.seekTo(rawAim.toLong()) }
                    moving = false
                    movingTicks = 0
                    errSampleCount = 0
                    lastInPos = Long.MIN_VALUE
                    return
                } else {
                    lastSeekWasClamped = true
                }
            }
            return
        }

        if (abs(errorMs) > SEEK_THRESHOLD_MS &&
            seeks < MAX_SEEKS &&
            leadToTriggerMs >= MIN_LEAD_FOR_SEEK_MS &&
            now - lastSeekAt >= MIN_SEEK_INTERVAL_MS
        ) {
            val rawAim = sync.expectedInMs(outgoing.currentPosition) + seekLatencyMs * matchedSpeed.toDouble()
            if (rawAim >= 0.0) {
                seeks++
                lastSeekAt = now
                lastSeekWasClamped = false
                Log.d(
                    logTag,
                    "BeatLock pre-roll: off by %.0fms, seek %d to %.0fms (latency %.0fms)".format(
                        errorMs, seeks, rawAim, seekLatencyMs,
                    ),
                )
                runCatching { incoming.seekTo(rawAim.toLong()) }
                moving = false
                movingTicks = 0
                errSampleCount = 0
                lastInPos = Long.MIN_VALUE
                return
            } else {
                lastSeekWasClamped = true
            }
        }

        if (!AutomixEngineConfig.useSignalsmithStretch()) {
            if (appliedSpeed == 0f || abs(matchedSpeed - appliedSpeed) > 0.002f) {
                runCatching { incoming.playbackParameters = PlaybackParameters(matchedSpeed, basePitch) }
                appliedSpeed = matchedSpeed
                lastSpeedChangeAt = now
            }
            return
        }

        if (abs(matchedSpeed - 1f) < 0.0015f) {
            if (appliedSpeed == 0f || abs(matchedSpeed - appliedSpeed) > 0.001f) {
                runCatching { incoming.playbackParameters = PlaybackParameters(matchedSpeed, basePitch) }
                appliedSpeed = matchedSpeed
                lastSpeedChangeAt = now
            }
            return
        }

        if (abs(errorMs) <= 25.0) {
            if (appliedSpeed == 0f || abs(matchedSpeed - appliedSpeed) > 0.002f) {
                runCatching { incoming.playbackParameters = PlaybackParameters(matchedSpeed, basePitch) }
                appliedSpeed = matchedSpeed
                lastSpeedChangeAt = now
            }
            return
        }

        val nudge = (errorMs / 1_000.0).coerceIn(-PREROLL_MAX_NUDGE, PREROLL_MAX_NUDGE)
        val target = (matchedSpeed * (1.0 + nudge)).toFloat().coerceIn(0.5f, 2.0f)
        if (abs(target - appliedSpeed) > 0.003f && now - lastSpeedChangeAt >= NUDGE_INTERVAL_MS) {
            runCatching { incoming.playbackParameters = PlaybackParameters(target, basePitch) }
            appliedSpeed = target
            lastSpeedChangeAt = now
        }
    }

    fun measure(): Boolean {
        val inPos = try { incoming.currentPosition } catch (_: Exception) { return false }
        moving = lastInPos != Long.MIN_VALUE && inPos > lastInPos
        lastInPos = inPos
        if (!moving) return false
        val outPos = try { outgoing.currentPosition } catch (_: Exception) { return false }
        errorMs = sync.expectedInMs(outPos) - inPos
        return true
    }

    fun settle() {
        if (onLockDelayMs != null && moving) {
            if (!delayLocked) {
                if (bidirectionalLeadLock && abs(errorMs) > 10.0) {
                    val shiftMs = (-errorMs).coerceIn(-650.0, 900.0)
                    if (canApplyLeadShift == null || canApplyLeadShift.invoke(shiftMs)) {
                        lockedDelayMs = shiftMs
                        delayLocked = true
                        onLockDelayMs.invoke(shiftMs)
                    }
                } else if (!bidirectionalLeadLock && errorMs in -900.0..-12.0) {
                    val delayMs = -errorMs
                    lockedDelayMs = delayMs
                    delayLocked = true
                    onLockDelayMs.invoke(delayMs)
                }
            } else if (!bidirectionalLeadLock && abs(effectiveErrorMs) >= 18.0 && errorMs in -1_200.0..12.0) {
                val newDelay = (-errorMs).coerceIn(0.0, 1_200.0)
                if (abs(newDelay - lockedDelayMs) >= 12.0) {
                    lockedDelayMs = newDelay
                    onLockDelayMs.invoke(newDelay)
                }
            }
        }
        if (appliedSpeed == 0f || abs(matchedSpeed - appliedSpeed) > 0.001f) {
            runCatching { incoming.playbackParameters = PlaybackParameters(matchedSpeed, basePitch) }
            appliedSpeed = matchedSpeed
        }
        val finalErr = effectiveErrorMs
        Log.d(
            logTag,
            "BeatLock settled: speed=%.4f, residual error=%.1fms (delay=%.0fms)".format(
                matchedSpeed, finalErr, lockedDelayMs,
            ),
        )
        val settleMsg = "PREROLL_SETTLE speed=%.4f residualMs=%.1f delayMs=%.0f seeks=%d startLead=%.0fms".format(
            matchedSpeed, finalErr, lockedDelayMs, seeks, learnedStartupLatencyMs,
        )
        Log.i("AutomixDiag", settleMsg)
        com.alananasss.kittytune.utils.AppLogManager.recordAutomixDiag('I', settleMsg)
    }

    companion object {
        const val PREROLL_MS = 1_800L
        const val MIN_PREROLL_MS = 250L
        const val SEEK_THRESHOLD_MS = 65.0
        const val PREROLL_MAX_NUDGE = 0.05
        private const val MAX_SEEKS = 2
        private const val MIN_LEAD_FOR_SEEK_MS = 520L
        private const val MIN_SEEK_INTERVAL_MS = 280L
        private const val NUDGE_INTERVAL_MS = 280L

        @Volatile
        private var learnedSeekLatencyMs: Double = 460.0

        @Volatile
        private var learnedStartupLatencyMs: Double = 260.0

        fun startupLeadMs(): Long = learnedStartupLatencyMs.toLong().coerceIn(140L, 480L)

        fun syncFor(
            outPointMs: Long,
            inStartMs: Long,
            speed: Double,
            incomingDelayMs: Long = 0L,
            maxLeadInMs: Long = PREROLL_MS,
        ): BeatLockSync? {
            if (incomingDelayMs > 0L || speed <= 0.1 || inStartMs <= 0L) return null
            val availIn = (inStartMs / speed).toLong()
            val preroll = minOf(PREROLL_MS, maxLeadInMs.coerceAtLeast(0L), availIn)
            if (preroll < MIN_PREROLL_MS) return null
            return BeatLockSync(
                outPointMs = outPointMs,
                inStartMs = inStartMs,
                speed = speed,
                prerollMs = preroll,
            )
        }
    }
}
