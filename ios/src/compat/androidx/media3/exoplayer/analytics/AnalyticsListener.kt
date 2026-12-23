package androidx.media3.exoplayer.analytics

import androidx.media3.exoplayer.audio.AudioSink

interface AnalyticsListener {
    class EventTime(val realtimeMs: Long)
    fun onAudioTrackInitialized(eventTime: EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) = Unit
}
