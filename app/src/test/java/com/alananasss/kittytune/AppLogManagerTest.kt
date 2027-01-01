package com.alananasss.kittytune

import com.alananasss.kittytune.utils.AppLogManager
import org.junit.Assert.assertEquals
import org.junit.Test

class AppLogManagerTest {

    @Test
    fun testSanitizeLogLine() {
        val bearer = "Authorization: Bearer mySecretToken123456"
        assertEquals("Authorization: Bearer [REDACTED]", AppLogManager.sanitizeLogLine(bearer))

        val clientSecret = "client_secret=super_secret_key"
        assertEquals("client_secret=[REDACTED]", AppLogManager.sanitizeLogLine(clientSecret))

        val oauth = "oauth_token=token_abc_xyz"
        assertEquals("oauth_token=[REDACTED]", AppLogManager.sanitizeLogLine(oauth))

        val json = """{"user_auth_token":"aB3-x\/9+z=","user":{"id":7},"token" : "t0k"}"""
        assertEquals(
            """{"user_auth_token":"[REDACTED]","user":{"id":7},"token" : "[REDACTED]"}""",
            AppLogManager.sanitizeLogLine(json),
        )

        val cleanLine = "Normal logcat message from ExoPlayer"
        assertEquals(cleanLine, AppLogManager.sanitizeLogLine(cleanLine))
    }

    @Test
    fun systemChatterIsLeftOutOfReportsButItsErrorsStay() {
        assertEquals(true, AppLogManager.isNoise("12-26 11:03:35.827 D/CCodecConfig( 6743):   c2::u32 raw.channel-count.value = 1"))
        assertEquals(true, AppLogManager.isNoise("12-26 11:03:37.209 D/VRI[LauncherIcon]( 6743): getMiuiFreeformStackInfo"))
        assertEquals(false, AppLogManager.isNoise("12-26 11:03:35.827 E/MediaCodec( 6743): Codec reported err"))
        assertEquals(false, AppLogManager.isNoise("12-26 11:03:35.827 W/OfflineDrmLicenses( 6743): Could not renew"))
        assertEquals(false, AppLogManager.isNoise("12-26 11:03:35.740 I/ExoPlayerImpl( 6743): Init 4044acb"))
    }
}
