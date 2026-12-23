package com.alananasss.kittytune.data.coloros.artwork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorOSArtworkContractTest {

    @Test
    fun queryValidation_acceptsValidAppleUrlAndRejectsMalformedOrOversized() {
        val valid = ColorOSArtworkContract.ArtworkQuery(
            title = "Midnight Rain",
            artist = "Luna Echo",
            album = "Nightfall",
            durationMs = 215_000L,
            appleMusicUrl = "https://music.apple.com/us/album/nightfall/1440857781?i=1440857786",
            displayWidthPx = 400,
            displayHeightPx = 400,
            maxWidth = 1080,
            maxHeight = 1080,
            maxFileBytes = 10L * 1024 * 1024,
        )
        assertEquals("Midnight Rain", valid.title)

        // Rejects non-Apple host
        val badHost = runCatching {
            ColorOSArtworkContract.validateAppleMusicUrl("https://evil.example/us/album/foo/123")
        }.exceptionOrNull()
        assertNotNull(badHost)

        // Rejects port / fragment / userinfo
        val badPort = runCatching {
            ColorOSArtworkContract.validateAppleMusicUrl("https://music.apple.com:443/us/album/foo/123")
        }.exceptionOrNull()
        assertNotNull(badPort)

        // Rejects maxWidth > 1280
        val badLimit = runCatching {
            valid.copy(maxWidth = 2160)
        }.exceptionOrNull()
        assertNotNull(badLimit)
    }

    @Test
    fun assetValidation_enforcesSquareCodecResolutionAndFitsQuery() {
        val asset1280 = ColorOSArtworkContract.ArtworkAsset(
            assetId = "asset_01-ABC",
            version = "deadbeef1234",
            codec = "video/avc",
            width = 1280,
            height = 1280,
            durationMs = 8_500L,
            fileBytes = 4_200_000L,
            validForMs = 30_000L,
        )

        val query1280 = ColorOSArtworkContract.ArtworkQuery(
            title = "Song",
            artist = "Artist",
            album = "",
            durationMs = 180_000L,
            appleMusicUrl = "",
            displayWidthPx = 500,
            displayHeightPx = 500,
            maxWidth = 1280,
            maxHeight = 1280,
            maxFileBytes = 10_000_000L,
        )
        val query1080 = query1280.copy(maxWidth = 1080, maxHeight = 1080)
        val querySmallBytes = query1280.copy(maxFileBytes = 2_000_000L)

        assertTrue(asset1280.fits(query1280))
        assertFalse(asset1280.fits(query1080))
        assertFalse(asset1280.fits(querySmallBytes))

        // Rejects portrait 3:4 video
        val tallRejected = runCatching {
            asset1280.copy(width = 720, height = 960)
        }.exceptionOrNull()
        assertNotNull(tallRejected)

        // Rejects unsupported codec
        val vp9Rejected = runCatching {
            asset1280.copy(codec = "video/x-vnd.on2.vp9")
        }.exceptionOrNull()
        assertNotNull(vp9Rejected)

        // Rejects lease TTL > 60s
        val ttlRejected = runCatching {
            asset1280.copy(validForMs = 60_001L)
        }.exceptionOrNull()
        assertNotNull(ttlRejected)
    }

    @Test
    fun resultValidation_enforcesStatusAndReasonCodeContracts() {
        val asset = ColorOSArtworkContract.ArtworkAsset(
            assetId = "a1",
            version = "v1",
            codec = "video/hevc",
            width = 720,
            height = 720,
            durationMs = 5_000L,
            fileBytes = 1_000_000L,
            validForMs = 60_000L,
        )

        val ready = ColorOSArtworkContract.ArtworkResult.ready(asset, "tidal_square")
        assertEquals(ColorOSArtworkContract.ArtworkResult.Status.READY, ready.status)

        val retry = ColorOSArtworkContract.ArtworkResult.retryLater(1_500L, "request_budget")
        assertEquals(1_500L, retry.retryAfterMs)

        // Reason code must be lowercase [a-z0-9_]* only (no PII/URLs/uppercase)
        val badReason = runCatching {
            ColorOSArtworkContract.ArtworkResult.failure(
                ColorOSArtworkContract.ArtworkResult.Status.ERROR,
                "Failed: https://example.com",
            )
        }.exceptionOrNull()
        assertNotNull(badReason)

        // Non-RETRY_LATER cannot carry positive retryAfterMs
        val badRetry = runCatching {
            ColorOSArtworkContract.ArtworkResult(
                status = ColorOSArtworkContract.ArtworkResult.Status.ERROR,
                asset = null,
                retryAfterMs = 1_000L,
                reason = "err",
            )
        }.exceptionOrNull()
        assertNotNull(badRetry)
    }

    @Test
    fun leaseTable_enforcesPerUidTotalLimitsAndExpiry() {
        val table = ColorOSArtworkLeaseTable<String>(maxTotal = 5, maxPerUid = 2)
        assertTrue(table.add(uid = 1000, id = "r1", value = "v1", nowMs = 1_000L, ttlMs = 10_000L))
        assertTrue(table.add(uid = 1000, id = "r2", value = "v2", nowMs = 1_000L, ttlMs = 10_000L))
        // Per-UID limit reached
        assertFalse(table.add(uid = 1000, id = "r3", value = "v3", nowMs = 1_000L, ttlMs = 10_000L))
        // Different UID still allowed
        assertTrue(table.add(uid = 2000, id = "r1", value = "v4", nowMs = 1_000L, ttlMs = 5_000L))

        assertEquals("v1", table.get(uid = 1000, id = "r1", nowMs = 5_000L))
        assertNull(table.get(uid = 2000, id = "r1", nowMs = 6_000L))

        val reaped = table.reap(nowMs = 6_000L)
        assertEquals(listOf("v4"), reaped)
        assertEquals("v1", table.get(uid = 1000, id = "r1", nowMs = 6_000L))
    }
}
