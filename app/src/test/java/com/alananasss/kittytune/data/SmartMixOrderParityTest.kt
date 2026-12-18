package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.mix.MixPlaylistAnalyzer.MixTrackProfile
import com.alananasss.kittytune.data.mix.MixQueuePlanner
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class SmartMixOrderParityTest {
    @Test fun smartOrderMatchesReferenceWithTiesMissingKeysAndRepeatedSongs() {
        val random = Random(231)
        val pool = List(25) { i ->
            if (i % 3 == 0) null else MixTrackProfile(
                i.toString(), random.nextInt(70, 165), listOf("7B", "1A", "8A", null).random(random),
                if (i % 2 == 0) null else random.nextFloat()
            )
        }
        repeat(80) {
            val input = List(random.nextInt(3, 80)) { pool.random(random) }
            val rest = input.indices.drop(1).toMutableList()
            val expected = mutableListOf(0)
            while (rest.isNotEmpty()) {
                val index = rest.minBy { MixQueuePlanner.mixDistance(input[expected.last()], input[it]) }
                expected.add(index)
                rest.remove(index)
            }
            var calls = 0
            assertEquals(expected, MixQueuePlanner.greedyMixOrder(input.indices.toList()) { calls++; input[it] })
            assertEquals(input.size, calls)
        }
    }
}
