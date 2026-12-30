package com.alananasss.kittytune.audio.automix

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

object DjSetSequencer {

    data class OrderOptions(
        val keyWeight: Float = 0.50f,
        val energyWeight: Float = 0.30f,
        val vibeWeight: Float = 0.25f,
        val lockFirst: Boolean = false,
        val lockLast: Boolean = false,
        val iterations: Int = 24_000,
    )

    data class OrderItem(
        val id: String,
        val bpm: Float? = null,
        val camelotCode: String? = null,
        val energy: Float? = null,
        val styleEmbedding: FloatArray? = null,
    )

    fun bpmDistance(a: Float, b: Float): Float {
        val d0 = abs(b - a)
        val d2 = abs(b * 2f - a)
        val dH = abs(b * 0.5f - a)
        return min(d0, min(d2, dH))
    }

    private fun keyCompatibility(a: String?, b: String?): Float {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return 0.5f
        return when (KeyHarmony.between(a, b)) {
            KeyHarmony.Fit.SAME -> 1.0f
            KeyHarmony.Fit.NEIGHBOUR -> 0.90f
            KeyHarmony.Fit.DIAGONAL -> 0.78f
            KeyHarmony.Fit.LIFT -> 0.72f
            KeyHarmony.Fit.UNKNOWN -> 0.50f
            KeyHarmony.Fit.CLASH -> 0.08f
        }
    }

    fun pairCost(a: OrderItem, b: OrderItem, options: OrderOptions = OrderOptions()): Float {
        val keyCost = 1f - keyCompatibility(a.camelotCode, b.camelotCode)

        val bpmCost = if (a.bpm != null && a.bpm > 1f && b.bpm != null && b.bpm > 1f) {
            val d = bpmDistance(a.bpm, b.bpm)
            val norm = d / 6f
            val base = (norm * norm).coerceAtMost(4f)
            val directDrop = abs(b.bpm - a.bpm) <= d + 0.01f && b.bpm < a.bpm - 0.5f
            base + if (directDrop) 0.25f else 0f
        } else {
            0.65f
        }

        val energyCost = if (a.energy != null && b.energy != null) {
            val diff = (b.energy - a.energy) * 10f
            if (diff >= 0f) {
                (diff - 1f).coerceAtLeast(0f) * 0.25f
            } else {
                -diff * 0.35f
            }
        } else {
            0f
        }

        val vibeCost = if (options.vibeWeight > 0f && a.styleEmbedding != null && b.styleEmbedding != null) {
            val sim = OnnxStyleTracker.cosineSimilarity(a.styleEmbedding, b.styleEmbedding)
            if (sim != null) (1f - sim).coerceIn(0f, 1.5f) else 0f
        } else {
            0f
        }

        val kw = options.keyWeight.coerceIn(0f, 1f)
        return kw * keyCost * 2f +
            (1f - kw) * bpmCost * 2f +
            options.energyWeight * energyCost +
            options.vibeWeight * vibeCost
    }

    private fun arcCost(items: List<OrderItem>, order: IntArray, options: OrderOptions): Float {
        if (options.energyWeight <= 0f || order.size < 4) return 0f
        val n = order.size
        val denom = (n - 1).toFloat()
        var sum = 0f
        for (i in 0 until n) {
            val e = items[order[i]].energy ?: continue
            val e10 = e.coerceIn(0f, 1f) * 10f
            val pos = i.toFloat() / denom
            val target = if (pos < 0.75f) 4f + (pos / 0.75f) * 4f else 8f - (pos - 0.75f) * 4f
            val d = (e10 - target) / 4f
            sum += d * d
        }
        return options.energyWeight * (sum / n.toFloat()) * 2f
    }

    private fun totalCost(items: List<OrderItem>, order: IntArray, costMatrix: FloatArray, n: Int, options: OrderOptions): Float {
        var c = 0f
        for (i in 0 until n - 1) {
            c += costMatrix[order[i] * n + order[i + 1]]
        }
        return c + arcCost(items, order, options)
    }

    fun orderIndices(items: List<OrderItem>, options: OrderOptions = OrderOptions()): IntArray {
        val n = items.size
        if (n <= 2) return IntArray(n) { it }

        val limit = n.coerceAtMost(160)
        val sub = if (limit == n) items else items.subList(0, limit)

        val costMatrix = FloatArray(limit * limit)
        for (i in 0 until limit) {
            val rowOff = i * limit
            val a = sub[i]
            for (j in 0 until limit) {
                if (i != j) {
                    costMatrix[rowOff + j] = pairCost(a, sub[j], options)
                }
            }
        }

        val lastLocked = if (options.lockLast && limit > 1) limit - 1 else -1
        val startLimit = if (lastLocked >= 0) lastLocked else limit
        val start = if (options.lockFirst) {
            0
        } else {
            var bestStart = 0
            var bestKey = Float.MAX_VALUE
            for (i in 0 until startLimit) {
                val bpm = sub[i].bpm?.takeIf { it > 1f } ?: 999f
                val e10 = (sub[i].energy ?: 0.5f) * 10f
                val score = bpm + e10 * 0.5f
                if (score < bestKey) {
                    bestKey = score
                    bestStart = i
                }
            }
            bestStart
        }
        val used = BooleanArray(limit)
        val order = IntArray(limit)
        var pos = 0
        order[pos++] = start
        used[start] = true
        if (lastLocked >= 0 && lastLocked != start) {
            used[lastLocked] = true
        }

        val fillTarget = if (lastLocked >= 0 && lastLocked != start) limit - 1 else limit
        while (pos < fillTarget) {
            val cur = order[pos - 1]
            val rowOff = cur * limit
            var nextIdx = -1
            var bestEdge = Float.MAX_VALUE
            for (j in 0 until limit) {
                if (!used[j]) {
                    val edge = costMatrix[rowOff + j]
                    if (edge < bestEdge) {
                        bestEdge = edge
                        nextIdx = j
                    }
                }
            }
            if (nextIdx < 0) break
            used[nextIdx] = true
            order[pos++] = nextIdx
        }
        if (lastLocked >= 0 && pos < limit) {
            order[pos] = lastLocked
        }

        val lo = if (options.lockFirst) 1 else 0
        val hi = if (options.lockLast) limit - 1 else limit
        if (hi - lo >= 2) {
            var rng = 0x2545F4914F6CDD1DL
            fun nextRng(): Long {
                rng = rng xor (rng shl 13)
                rng = rng xor (rng ushr 7)
                rng = rng xor (rng shl 17)
                return rng
            }
            fun nextIntBound(bound: Int): Int = ((nextRng() ushr 1) % bound.toLong()).toInt()

            var curCost = totalCost(sub, order, costMatrix, limit, options)
            val best = order.copyOf()
            var bestCost = curCost
            val cand = IntArray(limit)
            val span = hi - lo
            val effectiveIters = when {
                limit <= 30 -> options.iterations.coerceAtLeast(1)
                limit <= 80 -> options.iterations.coerceAtMost(12_000).coerceAtLeast(1)
                else -> options.iterations.coerceAtMost(6_000).coerceAtLeast(1)
            }

            for (it in 0 until effectiveIters) {
                val frac = 1f - it.toFloat() / effectiveIters.toFloat()
                val temp = frac * frac * frac + 1e-4f
                val a = lo + nextIntBound(span)
                val b = lo + nextIntBound(span)
                if (a == b) continue

                System.arraycopy(order, 0, cand, 0, limit)
                if ((nextRng() and 1L) == 0L) {
                    var l = min(a, b)
                    var r = if (a > b) a else b
                    while (l < r) {
                        val tmp = cand[l]
                        cand[l] = cand[r]
                        cand[r] = tmp
                        l++
                        r--
                    }
                } else {
                    val moved = cand[a]
                    if (a < b) {
                        System.arraycopy(cand, a + 1, cand, a, b - a)
                    } else {
                        System.arraycopy(cand, b, cand, b + 1, a - b)
                    }
                    cand[b] = moved
                }

                val c = totalCost(sub, cand, costMatrix, limit, options)
                val accept = if (c < curCost) {
                    true
                } else {
                    val p = exp((-(c - curCost) / temp).toDouble())
                    (nextIntBound(1_000_000) / 1_000_000.0) < p
                }
                if (accept) {
                    System.arraycopy(cand, 0, order, 0, limit)
                    curCost = c
                    if (c < bestCost) {
                        bestCost = c
                        System.arraycopy(order, 0, best, 0, limit)
                    }
                }
            }
            System.arraycopy(best, 0, order, 0, limit)
        }

        if (limit == n) return order
        return IntArray(n) { idx -> if (idx < limit) order[idx] else idx }
    }

    fun <T> orderTracks(
        tracks: List<T>,
        items: List<OrderItem>,
        options: OrderOptions = OrderOptions(),
    ): List<T> {
        if (tracks.size != items.size || tracks.size <= 2) return tracks
        val idx = orderIndices(items, options)
        return List(tracks.size) { tracks[idx[it]] }
    }
}
