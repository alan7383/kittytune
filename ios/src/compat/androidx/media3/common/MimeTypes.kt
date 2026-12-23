package androidx.media3.common

object MimeTypes {
    const val APPLICATION_M3U8 = "application/x-mpegURL"
    const val APPLICATION_MPD = "application/dash+xml"
    const val AUDIO_AAC = "audio/mp4a-latm"
    const val AUDIO_FLAC = "audio/flac"
    const val AUDIO_MPEG = "audio/mpeg"
    const val AUDIO_ALAC = "audio/alac"
    const val AUDIO_WAV = "audio/wav"
    const val AUDIO_OPUS = "audio/opus"
    const val AUDIO_RAW = "audio/raw"
    const val VIDEO_H264 = "video/avc"
    fun isVideo(type: String?) = type?.startsWith("video/") == true
}
