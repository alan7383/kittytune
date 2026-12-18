package com.alananasss.kittytune.data.wave

import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

internal fun <T> List<T>.randomPair(random: Random = Random.Default): List<T> {
    if (size < 2) return toList()
    val first = random.nextInt(size)
    val second = random.nextInt(size - 1)
    return listOf(this[first], this[if (second >= first) second + 1 else second])
}

internal suspend fun <T, R> relatedPages(seeds: List<T>, fetch: suspend (T) -> List<R>): List<List<R>> =
    coroutineScope {
        seeds.map { seed ->
            async {
                try {
                    fetch(seed)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }.awaitAll()
    }
