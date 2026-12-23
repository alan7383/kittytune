package com.alananasss.kittytune.ui.player.cover

import android.content.Context
import androidx.media3.exoplayer.DefaultRenderersFactory

/** The Android file works around the emulator's video decoders. */
internal fun videoRenderers(context: Context) = DefaultRenderersFactory(context)
