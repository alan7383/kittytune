package androidx.media3.common

class Format private constructor(b: Builder) {
    val id = b.id; val sampleMimeType = b.mime; val containerMimeType = b.container; val codecs = b.codecs; val sampleRate = b.rate; val channelCount = b.channels
    val pcmEncoding = b.encoding; val bitrate = b.bitrate; val averageBitrate = b.bitrate; val peakBitrate = b.peak; val drmInitData = b.drm; val width = b.width; val height = b.height
    fun buildUpon() = Builder().also { b -> b.id = id; b.mime = sampleMimeType; b.container = containerMimeType; b.codecs = codecs; b.rate = sampleRate; b.channels = channelCount; b.encoding = pcmEncoding; b.bitrate = bitrate; b.peak = peakBitrate; b.drm = drmInitData; b.width = width; b.height = height }
    class Builder {
        internal var id: String? = null; internal var mime: String? = null; internal var container: String? = null; internal var codecs: String? = null; internal var rate = NO_VALUE; internal var channels = NO_VALUE
        internal var encoding = NO_VALUE; internal var bitrate = NO_VALUE; internal var peak = NO_VALUE; internal var drm: DrmInitData? = null; internal var width = NO_VALUE; internal var height = NO_VALUE
        fun setId(v: String?) = apply { id = v }
        fun setSampleMimeType(v: String?) = apply { mime = v }
        fun setContainerMimeType(v: String?) = apply { container = v }
        fun setCodecs(v: String?) = apply { codecs = v }
        fun setSampleRate(v: Int) = apply { rate = v }
        fun setChannelCount(v: Int) = apply { channels = v }
        fun setPcmEncoding(v: Int) = apply { encoding = v }
        fun setAverageBitrate(v: Int) = apply { bitrate = v }
        fun setPeakBitrate(v: Int) = apply { peak = v }
        fun setDrmInitData(v: DrmInitData?) = apply { drm = v }
        fun build() = Format(this)
    }
    companion object { const val NO_VALUE = -1 }
}
