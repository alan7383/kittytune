package com.alananasss.kittytune.data.network

import com.alananasss.kittytune.domain.Comment
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.google.gson.Gson
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class MobileCommentsTest {

    private val gson = Gson()

    @Test
    fun `resolveMobileCommentTrackTime replaces zero and negative timestamps with 1 to 999 ms`() {
        assertEquals(42L, resolveMobileCommentTrackTime(0L) { 42L })
        assertEquals(999L, resolveMobileCommentTrackTime(-50L) { 999L })
        val generated = resolveMobileCommentTrackTime(0L)
        assertTrue("Expected generated timestamp in 1..999, got $generated", generated in 1L..999L)
        assertEquals(123_456L, resolveMobileCommentTrackTime(123_456L) { 42L })
    }

    @Test
    fun `ensureReplyMention adds handle once and normalizes legacy colon prefix and newlines`() {
        val parent = Comment(
            id = 10L,
            body = "hello",
            createdAt = "2026-12-23T12:00:00Z",
            trackTimestamp = 5_000L,
            user = User(id = 2L, username = "Cade parker", avatarUrl = null),
        )
        assertEquals("@Cade parker nice track", ensureReplyMention("nice\ntrack", parent))
        assertEquals("@Cade parker nice track", ensureReplyMention("@Cade parker nice track", parent))
        assertEquals("@Cade parker nice track", ensureReplyMention("@cade parker:   nice track", parent))
        assertEquals("plain comment", ensureReplyMention("  plain\ncomment  ", null))
    }

    @Test
    fun `sanitizeCommentInput replaces newlines and caps at 1000 characters`() {
        assertEquals("line1 line2", sanitizeCommentInput("line1\nline2"))
        assertEquals(1000, sanitizeCommentInput("a".repeat(1200)).length)
    }

    @Test
    fun `classifySoundCloudCommentError maps network, 403 disabled vs not allowed, 429, 401, and 422`() {
        assertEquals(SoundCloudCommentError.Network, classifySoundCloudCommentError(IOException("timeout")))

        val errorJson = "application/json".toMediaType()
        val forbidden = HttpException(Response.error<Any>(403, """{"reason":"confirm_email"}""".toResponseBody(errorJson)))
        assertEquals(SoundCloudCommentError.NotAllowed, classifySoundCloudCommentError(forbidden))

        val disabledTrack = Track(id = 1L, title = "T", artworkUrl = null, durationMs = 1000L, user = null, commentable = false)
        assertEquals(SoundCloudCommentError.Disabled, classifySoundCloudCommentError(forbidden, disabledTrack))

        val rateLimited = HttpException(Response.error<Any>(429, """{"error_key":"rate_limited"}""".toResponseBody(errorJson)))
        assertEquals(SoundCloudCommentError.RateLimited, classifySoundCloudCommentError(rateLimited))

        val unauth = HttpException(Response.error<Any>(401, """{}""".toResponseBody(errorJson)))
        assertEquals(SoundCloudCommentError.Unauthorized, classifySoundCloudCommentError(unauth))

        val tooLong = HttpException(Response.error<Any>(422, """{"error_key":"comment_too_long"}""".toResponseBody(errorJson)))
        assertEquals(SoundCloudCommentError.TooLong, classifySoundCloudCommentError(tooLong))

        val dataDome = HttpException(
            Response.error<Any>(
                403,
                """{"url":"https://geo.captcha-delivery.com/interstitial/?initialCid=x"}""".toResponseBody(errorJson),
            )
        )
        assertEquals(
            "a DataDome 403 is a security check, never an e-mail verification prompt",
            SoundCloudCommentError.SecurityCheck,
            classifySoundCloudCommentError(dataDome),
        )
    }

    @Test
    fun `MobileApiComment maps mobile api response with legacy created_at and missing track_time`() {
        val json = """
            {
              "urn": "soundcloud:comments:987654321",
              "created_at": "2026/12/23 19:10:00 +0000",
              "body": "hi",
              "commenter": {
                "urn": "soundcloud:users:555",
                "username": "alan",
                "permalink": "alan",
                "avatar_url_template": "https://i1.sndcdn.com/avatars-000-{size}.jpg",
                "verified": true
              }
            }
        """.trimIndent()

        val apiComment = gson.fromJson(json, MobileApiComment::class.java)
        val mapped = apiComment.toDomainComment(sentTrackTimeMs = 456L, fallbackUser = null)

        assertNotNull(mapped)
        assertEquals(987654321L, mapped!!.id)
        assertEquals("hi", mapped.body)
        assertEquals("2026-12-23T19:10:00Z", mapped.createdAt)
        assertEquals(456L, mapped.trackTimestamp)
        assertEquals(555L, mapped.user?.id)
        assertEquals("alan", mapped.user?.username)
        assertEquals("https://i1.sndcdn.com/avatars-000-t500x500.jpg", mapped.user?.avatarUrl)
        assertEquals(true, mapped.user?.verified)
    }

    @Test
    fun `MobileApiComment falls back to local user when commenter missing and omits invalid urn`() {
        val fallback = User(id = 77L, username = "FallbackUser", avatarUrl = null)
        val valid = MobileApiComment(
            urn = "soundcloud:comments:42",
            body = "yo",
            createdAt = "2026-12-23T19:10:00Z",
            commenter = null,
        ).toDomainComment(sentTrackTimeMs = 12_000L, fallbackUser = fallback)

        assertNotNull(valid)
        assertEquals(42L, valid!!.id)
        assertEquals(12_000L, valid.trackTimestamp)
        assertEquals(fallback, valid.user)

        val invalid = MobileApiComment(urn = "bad-urn", body = "yo").toDomainComment(100L)
        assertNull(invalid)
    }
}
