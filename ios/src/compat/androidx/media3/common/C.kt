package androidx.media3.common

/** The media3 constants the shared audio code uses. */
object C {
    const val ENCODING_INVALID = 0
    const val ENCODING_PCM_16BIT = 2
    const val ENCODING_PCM_8BIT = 3
    const val ENCODING_PCM_FLOAT = 4
    const val ENCODING_PCM_24BIT = 21
    const val ENCODING_PCM_32BIT = 22
    const val TIME_UNSET = Long.MIN_VALUE + 1
    const val LENGTH_UNSET = -1
    const val INDEX_UNSET = -1
    const val RESULT_END_OF_INPUT = -1
    const val TRACK_TYPE_AUDIO = 1
    const val TRACK_TYPE_VIDEO = 2
    const val VIDEO_SCALING_MODE_SCALE_TO_FIT = 1
    const val VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING = 2
    const val WAKE_MODE_NONE = 0
    const val WAKE_MODE_LOCAL = 1
    const val WAKE_MODE_NETWORK = 2
    const val USAGE_MEDIA = 1
    const val USAGE_ALARM = 4
    const val AUDIO_CONTENT_TYPE_MUSIC = 2
    const val ENCODING_PCM_24BIT_BIG_ENDIAN = 0x50000000
    const val ENCODING_PCM_32BIT_BIG_ENDIAN = 0x60000000
    const val TIME_END_OF_SOURCE = Long.MIN_VALUE
    val WIDEVINE_UUID: java.util.UUID = java.util.UUID.fromString("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed")
}
