package com.alananasss.kittytune

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import com.alananasss.kittytune.data.SoundCloudAudioRendition
import com.alananasss.kittytune.data.selectedAudioFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SoundCloudAudioRenditionTest {
    @Test
    fun `selected AAC rendition replaces container bitrate`() {
        val aac = format(MimeTypes.AUDIO_AAC, 14_000)
        val tracks = tracks(
            group(format(MimeTypes.AUDIO_OPUS, 64_000), selected = false),
            group(aac, selected = true),
        )

        val selected = tracks.selectedAudioFormat(SoundCloudAudioRendition.fromPreset("aac_160k"))

        assertEquals(160_000, selected?.bitrate)
        assertEquals(MimeTypes.AUDIO_AAC, selected?.sampleMimeType)
        assertEquals(44_100, selected?.sampleRate)
    }

    @Test
    fun `unknown presets and different codecs retain the selected format metadata`() {
        val aac = format(MimeTypes.AUDIO_AAC, 96_000)
        val opus = format(MimeTypes.AUDIO_OPUS, 64_000)
        val rendition = SoundCloudAudioRendition.fromPreset("aac_160k")

        assertNull(SoundCloudAudioRendition.fromPreset("abr_sq"))
        assertEquals(aac, tracks(group(aac, selected = true)).selectedAudioFormat(null))
        assertEquals(opus, tracks(group(opus, selected = true)).selectedAudioFormat(rendition))
        assertNull(tracks(group(aac, selected = false)).selectedAudioFormat(rendition))
    }

    private fun format(mimeType: String, bitrate: Int): Format = Format.Builder()
        .setSampleMimeType(mimeType)
        .setSampleRate(44_100)
        .setPeakBitrate(bitrate)
        .build()

    private fun group(format: Format, selected: Boolean): Tracks.Group = Tracks.Group(
        TrackGroup(format), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(selected)
    )

    private fun tracks(vararg groups: Tracks.Group) = Tracks(groups.toList())
}
