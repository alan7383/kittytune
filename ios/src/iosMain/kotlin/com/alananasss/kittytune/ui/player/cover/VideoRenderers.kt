package com.alananasss.kittytune.ui.player.cover

import android.content.Context
import androidx.media3.exoplayer.VideoRenderersFactory
import com.alananasss.kittytune.data.YoutubeAudioResolver

/** The Android file works around the emulator's video decoders; here this says that a video is wanted. */
internal fun videoRenderers(context: Context) = VideoRenderersFactory(context) { url -> if ("googlevideo.com" in url) YoutubeAudioResolver.requestHeaders(url) else emptyMap() }
