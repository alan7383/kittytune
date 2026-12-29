package com.alananasss.kittytune.data.upload

import com.alananasss.kittytune.ui.upload.UploadBlock
import com.alananasss.kittytune.ui.upload.withDay
import com.alananasss.kittytune.ui.upload.withTime
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class TrackInputTest {
    private val track = UploadMetadata(
        title = "Song", artist = "Alan", permalink = "song", description = "Words", genre = "Pop", tags = listOf("a", "b c"),
        license = TrackLicense.CC_BY, labelName = "Label", isrc = "US123", downloadable = true,
    )

    /** What is really sent: Gson leaves the nulls out. */
    private fun sent(input: TrackInputData) = Gson().toJsonTree(input).asJsonObject

    @Test
    fun anEditSaysOnlyWhatChanged() {
        assertEquals(setOf("title"), sent(track.toTrackInput(null, track)).keySet())
        assertEquals(setOf("title", "genre"), sent(track.copy(genre = "Rock").toTrackInput(null, track)).keySet())
    }

    @Test
    fun anEmptiedFieldIsSentEmpty() {
        val input = sent(track.copy(description = "", labelName = "", tags = emptyList()).toTrackInput(null, track))
        assertEquals("", input.get("description").asString)
        assertEquals("", input.get("labelName").asString)
        assertEquals(0, input.getAsJsonArray("tagList").size())
    }

    @Test
    fun rightsGoWhole() {
        val known = sent(track.copy(isrc = "US999").toTrackInput(null, track)).getAsJsonObject("publisherMetadata")
        assertEquals("Alan", known.get("artist").asString)
        assertTrue(known.has("pLine"))
        // An empty ISRC fails the whole edit.
        assertFalse(sent(track.copy(isrc = "", pLine = "").toTrackInput(null, track.copy(isrc = "US999"))).getAsJsonObject("publisherMetadata").has("isrc"))
    }

    @Test
    fun anEmptiedLinkIsSentAsNull() {
        val linked = track.copy(purchaseUrl = "https://example.com/buy")
        assertTrue(sent(track.copy(purchaseUrl = "").toTrackInput(null, linked)).get("purchaseUrl").isJsonNull)
        assertFalse(sent(linked.toTrackInput(null, linked)).has("purchaseUrl"))
        assertEquals("https://example.com/buy", sent(linked.toTrackInput(null, track.copy(purchaseUrl = ""))).get("purchaseUrl").asString)
    }

    @Test
    fun linksAreReadWithoutTheRedirection() {
        assertEquals("https://example.com/a?b=c", "https://gate.sc?url=https%3A%2F%2Fexample.com%2Fa%3Fb%3Dc&token=1".withoutGate())
        assertEquals("https://example.com/buy", "https://gate.sc?url=https://example.com/buy".withoutGate())
        assertEquals("https://example.com/buy", "https://example.com/buy".withoutGate())
        assertEquals("", null.withoutGate())
    }

    @Test
    fun aNewTrackLeavesBlanksOut() {
        val input = sent(track.copy(description = "", privacy = TrackPrivacy.PRIVATE_FOLLOWS, amplify = true).toTrackInput("song.mp3"))
        assertFalse(input.has("description"))
        assertEquals("PRIVATE_FOLLOWS", input.get("shareAccess").asString)
        assertEquals(listOf("a", "b c"), input.getAsJsonArray("tagList").map { it.asString })
        assertEquals("ENROLLED", input.get("firstFansPreEnrollment").asString)
        assertEquals("cc-by", input.get("license").asString)
    }

    @Test
    fun aScheduledTrackStaysPrivateUntilItsTime() {
        val at = Instant.parse("2027-01-02T18:30:00Z").toEpochMilli()
        val input = sent(track.copy(isScheduled = true, scheduledDateEpochMs = at, scheduledTimezone = "Europe/Paris").toTrackInput(null, track))
        assertEquals("PRIVATE", input.get("shareAccess").asString)
        assertEquals("2027-01-02T18:30:00.000Z", input.getAsJsonObject("schedule").get("scheduledPublicDate").asString)
    }

    @Test
    fun anEditedTrackIsReadFromBothAnswers() {
        val editor = Gson().fromJson(
            """{"urn":"soundcloud:tracks:1","title":"T","share":{"access":"PRIVATE_FOLLOWS"},"license":"cc-by-nc","releaseDate":"2020-05-04T00:00:00Z","displayStats":false,"commentable":false,"downloadable":true}""",
            EditableTrackItemData::class.java,
        )
        val web = JsonParser.parseString("""{"caption":"hey","api_streamable":false,"embeddable_by":"me","tag_list":"one \"two words\"","publisher_metadata":{"artist":"A","isrc":"X","explicit":true}}""").asJsonObject
        val read = editor.toMetadata(web)
        assertEquals(TrackPrivacy.PRIVATE_FOLLOWS, read.privacy)
        assertEquals(TrackLicense.CC_BY_NC, read.license)
        assertEquals("2020-05-04", read.releaseDate)
        assertEquals(listOf("one", "two words"), read.tags)
        assertEquals("hey", read.caption)
        assertFalse(read.embeddable)
        assertFalse(read.commentable)
        assertFalse(read.revealStats)
        assertTrue(read.downloadable && read.explicitContent)
        assertFalse(read.apiStreamable)
    }

    @Test
    fun aBrokenQueryNeverComesBack() {
        // SoundCloud refuses the whole query for one field it does not know, and the form then filled with defaults.
        for (unknown in listOf("geoBlockings", "caption", "revealStats", "embeddable", "publisherMetadata")) assertFalse(unknown, FETCH_EDITABLE_TRACK_QUERY.contains(unknown))
    }

    @Test
    fun theSnippetStaysInsideTheTrack() {
        assertEquals(0..20, snippetWindow(-5, 200))
        assertEquals(180..200, snippetWindow(195, 200))
        assertEquals(0..12, snippetWindow(4, 12))
    }

    @Test
    fun choosingADayKeepsTheHourOfHere() {
        val zone = ZoneId.of("America/Los_Angeles")
        val evening = Instant.parse("2026-12-29T06:15:00Z").toEpochMilli() // the 28th, 22:15 there
        val picked = Instant.parse("2027-01-05T00:00:00Z").toEpochMilli()
        assertEquals("2027-01-05T22:15", Instant.ofEpochMilli(withDay(evening, picked, zone)).atZone(zone).toLocalDateTime().toString())
        assertEquals("2026-12-28T08:30", Instant.ofEpochMilli(withTime(evening, 8, 30, zone)).atZone(zone).toLocalDateTime().toString())
    }

    @Test
    fun eachRefusalHasItsReason() {
        assertEquals(UploadBlock.EMAIL, UploadBlock.of(listOf("primary_email_not_confirmed")))
        assertEquals(UploadBlock.TRACKS, UploadBlock.of(listOf("tracks_limit_reached")))
        assertEquals(UploadBlock.DURATION, UploadBlock.of(listOf("duration_limit_reached")))
        assertEquals(UploadBlock.OTHER, UploadBlock.of(emptyList()))
    }
}
