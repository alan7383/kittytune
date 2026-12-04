package com.alananasss.kittytune.ui.game

import kotlin.math.abs

/**
 * Plays Lyric Run like a decent player who reads the road: hops pits and spikes, holds for tall ones and
 * steps up, ducks under birds. Proves the game can be cleared.
 */
internal class RunBot {
    private var holding = 0L
    private var ducking = false
    private var lastPress = 0L

    fun play(c: RunCourse, e: LyricRunEngine, at: Long) {
        if (holding > 0 && at >= holding) { e.release(); holding = 0 }
        if (e.phase != RunPhase.RUNNING) return
        if (c.floatAt(at) != null) {
            // Weightless: keep near the perfect path.
            if (e.y < c.idealY(at + 250) - 0.15f && at - lastPress > 120) { e.press(); e.release(); lastPress = at }
            return
        }
        // Birds at head height: duck.
        val bird = c.obstacles.firstOrNull { it.kind == ObstacleKind.FLYER_MID && abs(it.t - at) < c.overlapHalfMs(it) + 80 }
        if (bird != null) { if (!ducking) { e.down(true); ducking = true }; return }
        if (ducking) { e.down(false); ducking = false }
        if (at - lastPress < 200) return
        val obstacle = c.obstacles.firstOrNull { it.kind.jump && it.kind != ObstacleKind.DRIFTER && it.hitAt < 0 && (it.t - c.overlapHalfMs(it).toLong() - at) in 40..110 }
        val here = c.groundAt(at)
        if (obstacle != null) {
            press(e, at, if (obstacle.kind == ObstacleKind.TALL || obstacle.kind == ObstacleKind.CLUSTER) 240L else 60L)
            return
        }
        if (!e.grounded || here == null) return
        // The ground ends or steps up soon: jump, harder for a big gap or a step up.
        val probe = at + 70
        val ahead = c.groundAt(probe)
        if (ahead == null || ahead.top > here.top + 0.65f) {
            val next = c.grounds.getOrNull(c.firstGroundAfter(probe))
            val gap = (next?.start ?: probe) - here.end
            val up = (next?.top ?: here.top) - here.top
            press(e, at, if (up > 0.65f || gap > 380) 220L else 50L)
        }
    }

    private fun press(e: LyricRunEngine, at: Long, hold: Long) {
        e.press()
        lastPress = at
        holding = at + hold
    }
}
