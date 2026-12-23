package com.alananasss.kittytune.music.recognition

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjection

/** iOS never lets an app hear what the others play: only the microphone can be used. */
object AudioCaptureManager {
    fun startCapture(context: Context, resultCode: Int, data: Intent, onReady: (MediaProjection) -> Unit, onError: ((String) -> Unit)? = null, onCancel: (() -> Unit)? = null) { onCancel?.invoke() }
    fun stopCapture(context: Context) = Unit
    fun notifySuccess(context: Context, title: String, artist: String) = Unit
}
