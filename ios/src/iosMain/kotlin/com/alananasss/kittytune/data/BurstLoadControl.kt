package com.alananasss.kittytune.data

import androidx.media3.exoplayer.DefaultLoadControl

/** Here the readers fetch in bursts themselves: see Bursts in Feed.kt. */
internal fun BurstLoadControl(): DefaultLoadControl = DefaultLoadControl.Builder().build()
