package com.alananasss.kittytune

import com.alananasss.kittytune.data.DrmAuthorization
import com.alananasss.kittytune.data.HlsDownload
import com.alananasss.kittytune.data.LicenseRefusedException
import com.alananasss.kittytune.data.OfflineDrmLicenses
import com.alananasss.kittytune.data.ProtectedRenditions
import com.alananasss.kittytune.data.SoundCloudDrmCallback
import com.alananasss.kittytune.data.StreamResolver
import com.alananasss.kittytune.domain.Format
import com.alananasss.kittytune.domain.Transcoding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Pins the license behaviour taken from the official app (2026.12.04). */
class SoundCloudDrmLicenseTest {
    private val day = 24L * 60 * 60 * 1000

    private fun rendition(preset: String, type: String? = null) = Transcoding(
        "https://example.test/$preset", preset, Format("ctr-encrypted-hls", "audio/mp4"), type = type
    )

    @Test
    fun `each key request after the first one gets its own token`() {
        var issued = 0
        val grant = DrmAuthorization("resolved", refresh = { "fresh-${++issued}" })
        assertEquals(listOf("resolved", "fresh-1", "fresh-2"), List(3) { grant.take() })
    }

    @Test
    fun `a refused token is replaced once`() {
        val grant = DrmAuthorization("expired", refresh = { "fresh" })
        val sent = mutableListOf<String>()
        val result = SoundCloudDrmCallback.requestWithRenewal(grant) { token ->
            sent += token
            if (token == "expired") throw LicenseRefusedException(403, "token_expired") else "license"
        }
        assertEquals("license", result)
        assertEquals(listOf("expired", "fresh"), sent)
    }

    @Test
    fun `rate limiting is not answered with another request`() {
        var refreshes = 0
        val grant = DrmAuthorization("token", refresh = { refreshes++; "fresh" })
        try {
            SoundCloudDrmCallback.requestWithRenewal(grant) { throw LicenseRefusedException(429, null) }
            fail("expected the refusal to surface")
        } catch (refused: LicenseRefusedException) {
            assertEquals(429, refused.httpCode)
        }
        assertEquals(0, refreshes)
    }

    @Test
    fun `license end dates follow the official seven day window`() {
        val now = 1_000_000L
        assertEquals(OfflineDrmLicenses.State.EXPIRED, OfflineDrmLicenses.stateOf(OfflineDrmLicenses.expiryFrom(0, now), now))
        assertEquals(OfflineDrmLicenses.State.EXPIRING, OfflineDrmLicenses.stateOf(now + 6 * day, now))
        assertEquals(OfflineDrmLicenses.State.VALID, OfflineDrmLicenses.stateOf(now + 8 * day, now))
        // MediaDrm reports an unlimited license as Long.MAX_VALUE, or not at all.
        for (unlimited in listOf(Long.MAX_VALUE, Long.MIN_VALUE + 1)) {
            assertEquals(Long.MAX_VALUE, OfflineDrmLicenses.expiryFrom(unlimited, now))
        }
    }

    @Test
    fun `a streaming token stored by an older version is not taken for a license`() {
        val url = "https://cdn.test/aac_160k/playlist.m3u8?a=b"
        val good = HlsDownload.parse("exo_cache://42::$url::a3NpZDEyMw==")!!
        assertTrue(good.hasStoredLicense)
        assertEquals("exo_cache://42::$url::a3NpZDEyMw==", good.toPath())

        val broken = HlsDownload.parse("exo_cache://42::$url::eyJh.eyJi.c2ln")!!
        assertTrue(broken.isEncrypted)
        assertFalse(broken.hasStoredLicense)

        assertFalse(HlsDownload.parse("exo_cache://42::$url::")!!.isEncrypted)
        assertNull(HlsDownload.parse("/storage/song.mp3"))
    }

    @Test
    fun `renewal asks first for the rendition that was downloaded`() {
        val all = listOf("aac_256k", "aac_160k", "aac_96k").map { rendition(it) }
        val order = StreamResolver.renewalCandidates(all, "https://cdn.test/x/aac_96k/y/playlist.m3u8")
        assertEquals(listOf("aac_96k", "aac_256k", "aac_160k"), order.map { it.preset })
    }

    @Test
    fun `excerpts are never played as the track and the best quality comes first`() {
        val story = rendition("aac_160k", type = "story-preview")
        val full = listOf(rendition("aac_160k", type = "stream"), rendition("aac_256k"))
        val selected = StreamResolver.buildTranscodingCandidates(listOf(story) + full, "HIGH", false, true)
        assertEquals(full.reversed(), selected)
    }

    @Test
    fun `the best protected rendition comes last on a device that cannot play it`() {
        val all = listOf("aac_256k", "aac_new", "aac_96k", "aac_160k").map { rendition(it) }
        val selected = StreamResolver.buildTranscodingCandidates(all, "HIGH", true, true, bestProtectedPlays = false)
        assertEquals(listOf("aac_160k", "aac_96k", "aac_new", "aac_256k"), selected.map { it.preset })
        // Still used by the song that offers nothing else.
        assertEquals(all.take(1), StreamResolver.buildTranscodingCandidates(all.take(1), "HIGH", true, true, bestProtectedPlays = false))
    }

    @Test
    fun `a rendition is only blamed when the same song fails twice without playing`() {
        val song = 4_242L
        assertFalse(ProtectedRenditions.isRepeatedFailure(song))
        ProtectedRenditions.onPlaying(song)
        assertFalse(ProtectedRenditions.isRepeatedFailure(song))
        assertTrue(ProtectedRenditions.isRepeatedFailure(song))
        assertTrue(ProtectedRenditions.isBest("https://cdn.test/cenc/x/aac_256k/y/playlist.m3u8?a=b"))
        assertFalse(ProtectedRenditions.isBest("https://cdn.test/cenc/x/aac_160k/y/playlist.m3u8?a=b"))
    }
}
