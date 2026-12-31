package com.alananasss.kittytune.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

internal object PlaybackVisibility {
    private var activities = 0
    private val visible = MutableStateFlow(false)
    val phone = visible.asStateFlow()
    val carLyrics = MutableStateFlow(false)

    suspend fun awaitLyricsConsumer() {
        combine(phone, carLyrics) { visible, car -> visible || car }.first { it }
    }

    fun started() {
        activities++
        visible.value = true
    }

    fun stopped() {
        activities--
        visible.value = activities > 0
    }
}

internal fun progressTickMs(
    visible: Boolean, transition: Boolean, remainingMs: Long?, dj: Boolean, beatUi: Boolean,
): Long = when {
    dj && beatUi -> 40L
    dj -> 250L
    remainingMs != null && remainingMs < 25_000L &&
        (visible || transition || remainingMs <= 2_000L) -> 200L
    else -> 500L
}

internal fun reuseLyricsMiss(ageMs: Long, onlinePrefetch: Boolean): Boolean =
    ageMs in 0L..(if (onlinePrefetch) 300_000L else 60_000L)
