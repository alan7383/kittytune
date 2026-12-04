package com.alananasss.kittytune.data

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks

internal data class SoundCloudAudioRendition(val bitrateBps: Int) {
    companion object {
        private val aacPreset = Regex("aac_([0-9]+)k")

        fun fromPreset(preset: String?): SoundCloudAudioRendition? {
            val bitrateKbps = preset?.let(aacPreset::matchEntire)?.groupValues?.get(1)?.toIntOrNull()
                ?: return null
            return bitrateKbps.takeIf { it in 1..Int.MAX_VALUE / 1000 }
                ?.let { SoundCloudAudioRendition(it * 1000) }
        }
    }
}

internal fun Tracks.selectedAudioFormat(rendition: SoundCloudAudioRendition?): Format? {
    for (group in groups) {
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (index in 0 until group.length) {
            if (!group.isTrackSelected(index)) continue
            val format = group.getTrackFormat(index)
            // A selected SoundCloud AAC preset declares the nominal rate of this rendition.
            // The extractor's bitrate can come from metadata in an individual HLS segment.
            return if (rendition != null && format.sampleMimeType == MimeTypes.AUDIO_AAC) {
                format.buildUpon()
                    .setAverageBitrate(rendition.bitrateBps)
                    .setPeakBitrate(Format.NO_VALUE)
                    .build()
            } else format
        }
    }
    return null
}
