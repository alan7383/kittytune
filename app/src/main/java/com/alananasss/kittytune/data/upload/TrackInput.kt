package com.alananasss.kittytune.data.upload

import com.alananasss.kittytune.data.studio.parseStudioTime
import com.alananasss.kittytune.ui.player.child
import com.alananasss.kittytune.ui.player.text
import com.google.gson.JsonObject
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** SoundCloud's own limits. */
const val MAX_DESCRIPTION = 4000
const val MAX_CAPTION = 140
const val MAX_TAGS = 20
const val SNIPPET_SECONDS = 20

val UploadMetadata.access: String get() = if (isScheduled) TrackPrivacy.PRIVATE.name else privacy.name

private fun UploadMetadata.regions(): List<String> = geoBlockingRegions.split(",").map { it.trim().uppercase() }.filter { it.isNotBlank() }

private fun UploadMetadata.geoBlocking(): GeoBlockingInput? {
    val regions = regions().ifEmpty { return null }
    return when (geoBlockingMode) {
        GeoBlockingMode.EVERYWHERE -> null
        GeoBlockingMode.EXCLUSIVE -> GeoBlockingInput(exclusiveRegions = regions, blockedRegions = emptyList())
        GeoBlockingMode.BLOCKED -> GeoBlockingInput(exclusiveRegions = emptyList(), blockedRegions = regions)
    }
}

private fun UploadMetadata.scheduleInput(): TrackScheduleInput? = scheduledDateEpochMs?.takeIf { isScheduled }?.let {
    val format = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(java.time.ZoneOffset.UTC)
    TrackScheduleInput(format.format(Instant.ofEpochMilli(it).truncatedTo(ChronoUnit.MINUTES)), scheduledTimezone?.takeIf { zone -> zone.isNotBlank() } ?: java.time.ZoneId.systemDefault().id)
}

/**
 * What to send to SoundCloud. A new track says everything that is filled in. An edit, told by [before], only says
 * what changed: a field left out keeps its value there, and an emptied one is sent empty, or it would come back.
 */
fun UploadMetadata.toTrackInput(filename: String?, before: UploadMetadata? = null): TrackInputData {
    fun <T> changed(of: UploadMetadata.() -> T): T? = of().takeIf { before == null || before.of() != it }
    fun words(of: UploadMetadata.() -> String): String? = of().takeIf { if (before == null) it.isNotBlank() else before.of() != it }

    val rights: UploadMetadata.() -> List<Any> = {
        listOf(artist, albumTitle, containsMusic, publisher, iswc, upcOrEan, explicitContent, cLine, pLine, composer, releaseTitle, isrc)
    }
    val rightsChanged = before == null || before.rights() != rights()
    // Rights are one object there: SoundCloud empties those an edit leaves out, so they go whole.
    fun right(of: UploadMetadata.() -> String): String? = if (before != null) of() else words(of)

    val sameSchedule = before != null && before.isScheduled == isScheduled && before.scheduledDateEpochMs == scheduledDateEpochMs && before.scheduledTimezone == scheduledTimezone
    val sameRegions = before != null && before.geoBlockingMode == geoBlockingMode && before.regions() == regions()
    return TrackInputData(
        title = title,
        originalFilename = filename?.takeIf { it.isNotBlank() },
        permalink = words { permalink }?.takeIf { it.isNotBlank() },
        description = words { description },
        genre = words { genre },
        // As a list: in one text, whatever separates them, SoundCloud keeps a single tag or cuts those of two words.
        tagList = tags.takeIf { if (before == null) it.isNotEmpty() else before.tags != it },
        shareAccess = if (sameSchedule) changed { access } else access,
        commentable = changed { commentable },
        revealComments = changed { revealComments },
        revealStats = changed { revealStats },
        downloadable = changed { downloadable },
        feedable = changed { feedable },
        embeddable = changed { embeddable },
        apiStreamable = changed { apiStreamable },
        caption = words { caption },
        labelName = words { labelName },
        license = changed { license.apiValue },
        releaseDate = words { releaseDate.orEmpty() },
        purchaseTitle = words { purchaseTitle },
        purchaseUrl = words { purchaseUrl },
        publisherMetadata = if (!rightsChanged) null else PublisherMetadataInput(
            artist = right { artist }, albumTitle = right { albumTitle }, containsMusic = containsMusic, publisher = right { publisher },
            iswc = right { iswc }, upcOrEan = right { upcOrEan }, explicit = explicitContent, cLine = right { cLine }, pLine = right { pLine },
            composer = right { composer }, releaseTitle = right { releaseTitle }, // The one that can be changed and never taken away: an empty one fails the whole edit.
            isrc = isrc.takeIf { it.isNotBlank() },
        ),
        schedule = when {
            isScheduled && !sameSchedule -> scheduleInput()
            before?.isScheduled == true && !isScheduled -> TrackScheduleInput()
            else -> null
        },
        snippetPresets = if (snippetStartSeconds != null && snippetEndSeconds != null) TrackSnippetPresetsInput(snippetStartSeconds, snippetEndSeconds) else null,
        geoBlocking = when {
            sameRegions -> null
            before != null && geoBlockingMode == GeoBlockingMode.EVERYWHERE -> GeoBlockingInput(emptyList(), emptyList())
            else -> geoBlocking()
        },
        firstFansPreEnrollment = if (amplify && (before == null || !before.amplify)) "ENROLLED" else if (before?.amplify == true && !amplify) "NOT_ENROLLED" else null,
    )
}

private fun JsonObject.flag(name: String): Boolean? = text(name)?.toBooleanStrictOrNull()

/** The editor gives links as they are when clicked, behind SoundCloud's own redirection. */
internal fun String?.withoutGate(): String {
    val link = orEmpty()
    val inside = link.substringAfter("://gate.sc?url=", "").substringBefore("&token=")
    return if (inside.isEmpty()) link else runCatching { java.net.URLDecoder.decode(inside.replace("+", "%2B"), "UTF-8") }.getOrDefault(inside)
}

/** "2026-12-28T00:00:00Z" as the date alone. */
private fun String?.day(): String = orEmpty().substringBefore("T").substringBefore(" ").replace('/', '-')

/** The tags of a track as api-v2 writes them: separated by spaces, with quotes around those that have some. */
fun parseTagList(raw: String): List<String> = Regex("\"([^\"]+)\"|(\\S+)").findAll(raw)
    .map { (it.groupValues[1].ifEmpty { it.groupValues[2] }).removePrefix("#").trim() }.filter { it.isNotBlank() }.distinct().toList()

/**
 * A track as it is on SoundCloud now, to fill the form of an edit. Two answers are needed: the editor's has no rights,
 * caption or embedding, which only [web], the track of the web site, tells.
 */
fun EditableTrackItemData.toMetadata(web: JsonObject?): UploadMetadata {
    val rights = web?.child("publisher_metadata")
    val scheduled = parseStudioTime(schedule?.makePublicAt)?.takeIf { it > System.currentTimeMillis() }
    return UploadMetadata(
        title = title ?: web?.text("title").orEmpty(),
        permalink = permalink ?: web?.text("permalink").orEmpty(),
        artist = artist?.takeIf { it.isNotBlank() } ?: rights?.text("artist") ?: web?.child("user")?.text("username").orEmpty(),
        description = description ?: web?.text("description").orEmpty(),
        genre = genre ?: web?.text("genre").orEmpty(),
        tags = userTags ?: parseTagList(web?.text("tag_list").orEmpty()),
        privacy = TrackPrivacy.entries.firstOrNull { it.name == share?.access }
            ?: if (isPublic == true || (isPublic == null && web?.text("sharing") == "public")) TrackPrivacy.PUBLIC else TrackPrivacy.PRIVATE,
        caption = web?.text("caption").orEmpty(),
        labelName = labelName ?: web?.text("label_name").orEmpty(),
        releaseDate = (releaseDate ?: web?.text("release_date")).day(),
        license = TrackLicense.entries.firstOrNull { it.apiValue.equals(license ?: web?.text("license"), ignoreCase = true) } ?: TrackLicense.ALL_RIGHTS_RESERVED,
        downloadable = downloadable ?: web?.flag("downloadable") ?: false,
        feedable = feedable ?: false,
        embeddable = web?.text("embeddable_by")?.let { it == "all" } ?: true,
        apiStreamable = web?.flag("api_streamable") ?: true,
        commentable = commentable ?: web?.flag("commentable") ?: true,
        revealComments = revealComments ?: true,
        revealStats = displayStats ?: true,
        containsMusic = rights?.flag("contains_music") ?: true,
        albumTitle = rights?.text("album_title").orEmpty(),
        isrc = rights?.text("isrc").orEmpty(),
        iswc = rights?.text("iswc").orEmpty(),
        upcOrEan = rights?.text("upc_or_ean").orEmpty(),
        publisher = rights?.text("publisher").orEmpty(),
        composer = rights?.text("writer_composer").orEmpty(),
        releaseTitle = rights?.text("release_title").orEmpty(),
        pLine = rights?.text("p_line").orEmpty(),
        cLine = rights?.text("c_line").orEmpty(),
        explicitContent = rights?.flag("explicit") ?: false,
        purchaseTitle = purchaseTitle ?: web?.text("purchase_title").orEmpty(),
        purchaseUrl = (web?.text("purchase_url") ?: purchaseUrl).withoutGate(),
        isScheduled = scheduled != null,
        scheduledDateEpochMs = scheduled,
        scheduledTimezone = schedule?.timezone?.takeIf { scheduled != null },
        amplify = firstFansPreEnrollment?.status == "ENROLLED",
    )
}

/** Where the preview starts, [start] kept inside a track of [duration] seconds. */
fun snippetWindow(start: Int, duration: Int): IntRange {
    val length = if (duration > 0) minOf(SNIPPET_SECONDS, duration) else SNIPPET_SECONDS
    val from = start.coerceIn(0, (duration - length).coerceAtLeast(0))
    return from..from + length
}
