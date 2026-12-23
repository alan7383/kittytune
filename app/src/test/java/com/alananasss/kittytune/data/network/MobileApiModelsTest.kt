package com.alananasss.kittytune.data.network

import com.alananasss.kittytune.domain.User
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MobileApiModelsTest {
    private val gson = Gson()

    @Test
    fun editProfileLimitsMatchOfficialApkConstants() {
        assertEquals(50, EditProfileLimits.USERNAME_MAX_LENGTH)
        assertEquals(35, EditProfileLimits.CITY_MAX_LENGTH)
        assertEquals(4000, EditProfileLimits.BIO_MAX_LENGTH)
    }

    @Test
    fun updateProfileRequestSerializesOverwriteFieldsAndOmitsNullCountry() {
        val cleared = MobileUpdateProfileRequest(
            username = "Alan",
            city = "",
            description = "",
            countryCode = null,
        )
        val json = gson.toJson(cleared)
        assertTrue(json.contains("\"username\":\"Alan\""))
        assertTrue(json.contains("\"city\":\"\""))
        assertTrue(json.contains("\"description\":\"\""))
        assertFalse(json.contains("country_code"))

        val withCountry = MobileUpdateProfileRequest(
            username = "Alan",
            city = "Paris",
            description = "Producer",
            countryCode = "FR",
        )
        val jsonWithCountry = gson.toJson(withCountry)
        assertTrue(jsonWithCountry.contains("\"country_code\":\"FR\""))
    }

    @Test
    fun mobileUserMapsTemplatesAndClearsEditableFieldsWhenOverwriteIsActive() {
        val rawJson = """
            {
              "urn": "soundcloud:users:123456",
              "username": "KittyArtist",
              "avatar_url_template": "https://i1.sndcdn.com/avatars-abc-{size}.jpg",
              "visual_url_template": "https://i1.sndcdn.com/visuals-xyz-{size}.jpg",
              "city": "",
              "country_code": "FR",
              "description": "",
              "followers_count": 420,
              "followings_count": 33,
              "tracks_count": 12,
              "playlists_count": 4,
              "verified": true,
              "is_pro": true,
              "permalink": "kittyartist"
            }
        """.trimIndent()
        val mobileUser = gson.fromJson(rawJson, MobileApiUser::class.java)
        val oldUser = User(
            id = 123456L,
            username = "OldName",
            avatarUrl = null,
            city = "OldCity",
            description = "OldBio",
        )
        val mapped = mobileUser.toDomainUser(fallback = oldUser, preserveEditableFieldsFromFallback = false)

        assertEquals(123456L, mapped.id)
        assertEquals("KittyArtist", mapped.username)
        assertEquals("https://i1.sndcdn.com/avatars-abc-t500x500.jpg", mapped.avatarUrl)
        assertEquals("https://i1.sndcdn.com/visuals-xyz-t2480x520.jpg", mapped.bannerUrl)
        assertEquals("", mapped.city)
        assertEquals("", mapped.description)
        assertEquals("FR", mapped.countryCode)
        assertEquals(420, mapped.followersCount)
        assertEquals(33, mapped.followingsCount)
        assertEquals(12, mapped.trackCount)
        assertEquals(4, mapped.playlistCount)
        assertTrue(mapped.verified)
        assertTrue(mapped.isPro)
    }

    @Test
    fun mobileProfileAndInfoDeserializeSocialLinksAndEmbeddedTracks() {
        val profileJson = """
            {
              "user": { "urn": "soundcloud:users:777", "username": "SynthLab" },
              "support_link": { "title": "Bandcamp", "network": "bandcamp", "url": "https://synthlab.bandcamp.com" },
              "top_tracks": {
                "collection": [
                  {
                    "track": {
                      "urn": "soundcloud:tracks:9988",
                      "title": "Midnight Pulse",
                      "full_duration": 185000,
                      "artwork_url_template": "https://i1.sndcdn.com/artworks-9988-{size}.jpg",
                      "_embedded": {
                        "user": { "urn": "soundcloud:users:777", "username": "SynthLab" },
                        "stats": { "playback_count": 1200, "likes_count": 88, "reposts_count": 9 }
                      }
                    }
                  }
                ]
              }
            }
        """.trimIndent()
        val profile = gson.fromJson(profileJson, MobileApiUserProfile::class.java)
        assertEquals(777L, parseSoundCloudUrnId(profile.user?.urn))
        assertEquals("https://synthlab.bandcamp.com", profile.supportLink?.toDomain()?.url)
        val track = profile.topTracks?.collection?.firstOrNull()?.track?.toDomainTrack()
        assertNotNull(track)
        assertEquals(9988L, track!!.id)
        assertEquals("Midnight Pulse", track.title)
        assertEquals("https://i1.sndcdn.com/artworks-9988-t500x500.jpg", track.artworkUrl)
        assertEquals(1200, track.playbackCount)
        assertEquals(88, track.likesCount)
        assertNull(track.media)

        val infoJson = """
            {
              "description": "Full bio text",
              "social_media_links": {
                "collection": [
                  { "title": "Instagram", "network": "instagram", "url": "https://instagram.com/synthlab" }
                ]
              }
            }
        """.trimIndent()
        val info = gson.fromJson(infoJson, MobileApiUserProfileInfo::class.java)
        assertEquals("Full bio text", info.description)
        assertEquals(1, info.socialMediaLinks?.collection?.size)
        assertEquals("https://instagram.com/synthlab", info.socialMediaLinks?.collection?.first()?.toDomain()?.url)

        val meJson = """{"user": {"urn": "soundcloud:users:42", "username": "Me"}}"""
        val me = gson.fromJson(meJson, MobileApiMeResponse::class.java)
        assertEquals(42L, me.user?.toDomainUser()?.id)

        assertEquals(
            "https://i1.sndcdn.com/x-t2480x520.jpg",
            resolveSoundCloudImageTemplate("https://i1.sndcdn.com/x-{size}.jpg", "t2480x520"),
        )
    }
}
