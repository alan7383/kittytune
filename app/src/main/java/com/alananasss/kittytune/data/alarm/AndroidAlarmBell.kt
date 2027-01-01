package com.alananasss.kittytune.data.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack

/** Loops [AlarmChime] on the alarm volume, whatever state the player is in. */
internal class AndroidAlarmBell(context: Context) : AlarmBell {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes).build()
    private var track: AudioTrack? = null
    private var level = 1f

    override fun setLevel(level: Float) {
        this.level = level.coerceIn(0f, 1f)
        track?.setVolume(this.level)
    }

    override fun start() {
        if (track != null) return
        audio.requestAudioFocus(focus)
        val pcm = AlarmChime.pcm
        track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(AlarmChime.SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
            .apply {
                write(pcm, 0, pcm.size)
                setLoopPoints(0, pcm.size, -1)
                setVolume(level)
                play()
            }
    }

    override fun stop() {
        track?.run {
            runCatching { stop() }
            release()
        }
        track = null
        audio.abandonAudioFocusRequest(focus)
    }
}
