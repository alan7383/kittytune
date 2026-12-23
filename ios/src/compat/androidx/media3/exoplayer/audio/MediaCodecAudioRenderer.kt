package androidx.media3.exoplayer.audio

import android.content.Context
import android.os.Handler
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource

interface AudioRendererEventListener

/** Tells its subclass which song the samples about to enter the sink belong to. */
open class MediaCodecAudioRenderer(context: Context, codecAdapterFactory: MediaCodecAdapter.Factory, mediaCodecSelector: MediaCodecSelector, enableDecoderFallback: Boolean, eventHandler: Handler?, eventListener: AudioRendererEventListener?, internal val audioSink: AudioSink) : Renderer {
    protected var timeline: Timeline = Timeline.EMPTY; private set
    protected var outputStreamOffsetUs = 0L; private set
    protected open fun onStreamChanged(formats: Array<out Format>, startPositionUs: Long, offsetUs: Long, mediaPeriodId: MediaSource.MediaPeriodId) = Unit
    protected open fun onProcessedStreamChange() = Unit
    protected open fun onPositionReset(positionUs: Long, joining: Boolean, sampleStreamIsResetToKeyFrame: Boolean) = Unit

    internal fun started(item: MediaItem, format: Format, startUs: Long, offsetUs: Long, follows: Boolean) {
        timeline = Timeline(listOf(item), listOf(androidx.media3.common.C.TIME_UNSET)); outputStreamOffsetUs = offsetUs
        onStreamChanged(arrayOf(format), startUs, offsetUs, MediaSource.MediaPeriodId(0))
        if (follows) onProcessedStreamChange() else onPositionReset(startUs, false, false)
    }
}
