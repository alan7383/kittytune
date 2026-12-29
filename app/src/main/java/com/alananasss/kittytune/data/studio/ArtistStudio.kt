package com.alananasss.kittytune.data.studio

import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.network.parseSoundCloudUrnId
import com.alananasss.kittytune.domain.GraphQlRequest
import com.alananasss.kittytune.ui.player.GRAPHQL
import com.alananasss.kittytune.ui.player.child
import com.alananasss.kittytune.ui.player.rows
import com.alananasss.kittytune.ui.player.text
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.OffsetDateTime

/** What the artist pays SoundCloud for, which decides whether tracks can be amplified. */
enum class StudioPlan {
    FREE, ARTIST, PRO;

    companion object {
        fun of(planId: String?): StudioPlan = when (planId) {
            null, "" -> FREE
            "creator-mid-tier" -> ARTIST
            else -> PRO
        }
    }
}

enum class StudioMetric { PLAYS, LIKES, COMMENTS, REPOSTS, DOWNLOADS }

/** The periods SoundCloud's statistics accept for every account, by its own names. */
enum class StudioWindow { DAYS_7, DAYS_30, MONTHS_12, ALL_TIME }

/** Who can listen to a track, by SoundCloud's own names. */
enum class StudioAccess { PUBLIC, PRIVATE, PRIVATE_FOLLOWS }

data class StudioTotals(val plays: Long = 0, val likes: Long = 0, val comments: Long = 0, val reposts: Long = 0, val downloads: Long = 0) {
    fun of(metric: StudioMetric): Long = when (metric) {
        StudioMetric.PLAYS -> plays
        StudioMetric.LIKES -> likes
        StudioMetric.COMMENTS -> comments
        StudioMetric.REPOSTS -> reposts
        StudioMetric.DOWNLOADS -> downloads
    }
}

/**
 * Where a track is with Amplify, SoundCloud's one-time recommendation to new listeners. [NONE] is a track nothing can
 * be said about: SoundCloud did not answer.
 */
enum class Amplify { NONE, AVAILABLE, PENDING, ACTIVE, COMPLETE, NOT_ELIGIBLE }

data class StudioTrack(
    val id: Long,
    val title: String,
    val artworkUrl: String?,
    val createdAtMs: Long?,
    val access: StudioAccess,
    val counts: StudioTotals,
    val amplify: Amplify,
    val amplifyLeftMs: Long = 0,
)

data class StudioFan(val id: Long, val name: String, val avatarUrl: String?, val count: Long, val followed: Boolean)

data class StudioHome(
    val userId: Long,
    val plan: StudioPlan,
    /** Null for the parts SoundCloud could not say. */
    val tracks: List<StudioTrack>?,
    val week: StudioTotals?,
    val allTime: StudioTotals?,
    val fans: List<StudioFan>?,
)

data class StudioTracksPage(val tracks: List<StudioTrack>, val cursor: String?)

data class InsightPoint(val timeMs: Long, val value: Long)

data class InsightPlace(val name: String, val countryCode: String?, val count: Long)

/** A track, a playlist or a source of plays, and how much of the metric came from it. */
data class InsightItem(val id: Long, val name: String, val artworkUrl: String?, val count: Long)

data class Insights(
    val totals: StudioTotals?,
    val points: List<InsightPoint>?,
    val tracks: List<InsightItem>,
    val fans: List<StudioFan>,
    val countries: List<InsightPlace>,
    val cities: List<InsightPlace>,
    val playlists: List<InsightItem>,
    val sources: List<InsightItem>,
)

/** [total] null when the plan has no limit; [renewsAtMs] null when SoundCloud gives none. */
data class AmplifyCredits(val left: Int, val total: Int?, val renewsAtMs: Long?)

data class UploadQuota(val usedSeconds: Long, val limitSeconds: Long?) {
    val fraction: Float get() = limitSeconds?.takeIf { it > 0 }?.let { (usedSeconds.toFloat() / it).coerceIn(0f, 1f) } ?: 0f

    /** Whether [seconds] more would go past the plan's limit. */
    fun exceededBy(seconds: Int): Boolean = limitSeconds != null && usedSeconds + seconds > limitSeconds
}

/**
 * SoundCloud's Artist Studio: what an artist's tracks did, who listens to them, and what can be done about it.
 * A question that fails answers null, and the page says so where the answer would have been.
 */
class ArtistStudioSource(private val api: SoundCloudApi) {
    suspend fun home(): StudioHome? = ask("FetchMyTracks", HOME, mapOf("first" to 3, "topListenersLimit" to 3))?.studioHome()

    suspend fun tracks(cursor: String? = null): StudioTracksPage? =
        ask("MyTracks", TRACKS, listOfNotNull("first" to PAGE, cursor?.let { "after" to it }).toMap())?.studioTracks()

    /** [trackId] narrows everything to one track; 0 is all of the artist's. */
    suspend fun insights(metric: StudioMetric, window: StudioWindow, trackId: Long = 0): Insights? {
        val variables = listOfNotNull(
            "metric" to metric.name,
            "window" to mapOf("timewindow" to window.name, "limit" to TOP),
            trackId.takeIf { it > 0 }?.let { "track" to "soundcloud:tracks:$it" },
        ).toMap()
        val answer = ask("ArtistInsights", if (trackId > 0) TRACK_INSIGHTS else INSIGHTS, variables) ?: return null
        val top = answer.topTracks()
        // Deleted tracks stay in the counts without a title, and asking for the title there loses the whole list.
        val known = if (top.isEmpty()) emptyMap() else
            ask("InsightTracks", TITLES, mapOf("urns" to top.map { "soundcloud:tracks:${it.first}" }))?.trackTitles().orEmpty()
        return answer.insights(top.map { (id, count) -> InsightItem(id, known[id]?.first.orEmpty(), known[id]?.second, count) })
    }

    suspend fun credits(): AmplifyCredits? = ask("CreatorCredits", CREDITS, emptyMap())?.amplifyCredits()

    suspend fun quota(): UploadQuota? = ask("UploadQuotaQuery", QUOTA, emptyMap())?.uploadQuota()

    suspend fun plan(): StudioPlan? = ask("ActivePlan", PLAN, emptyMap())?.child("data")
        ?.let { StudioPlan.of(it.child("activeCreatorSubscription")?.text("planId")) }

    /** Music genres and audio genres, as SoundCloud lists them today. */
    suspend fun genres(): Pair<List<String>, List<String>>? = ask("GenresQuery", "query GenresQuery { genres { music audio } }", emptyMap())?.genreLists()

    /** Whether the first and top fans are shown on the artist's tracks. */
    suspend fun showsFans(userId: Long): Boolean? = ask("FeaturedFansOptOutStatus", FANS_SHOWN, mapOf("input" to mapOf("userUrn" to "soundcloud:users:$userId")))?.fansShown("featuredFansArtistOptOutStatus")

    suspend fun showFans(show: Boolean): Boolean? =
        ask("UpdateFeaturedFansArtistOptOutStatus", SHOW_FANS, mapOf("input" to mapOf("optedOut" to !show)))?.fansShown("updateFeaturedFansArtistOptOutStatus")

    private fun JsonObject.fansShown(answer: String): Boolean? = child("data")?.child(answer)?.text("optedOut")?.toBooleanStrictOrNull()?.not()

    /** Null when it could not be checked: that must not stop an upload. */
    suspend fun linkTaken(userPermalink: String, permalink: String): Boolean? = ask(
        "TrackPermalinkAvailability", LINK, mapOf("input" to mapOf("userPermalink" to userPermalink, "permalink" to permalink)),
    )?.child("data")?.child("trackPermalinkAvailability")?.text("alreadyExists")?.toBooleanStrictOrNull()

    /** The state of the track once amplified, or null when SoundCloud refused. */
    suspend fun amplify(trackId: Long): StudioTrack? =
        ask("EnableFirstFans", ENABLE, mapOf("urn" to "soundcloud:tracks:$trackId"))?.child("data")?.child("enableFirstFans")?.child("track")?.studioTrack()

    private suspend fun ask(name: String, query: String, variables: Map<String, Any>): JsonObject? = try {
        api.postGraphQl(GRAPHQL, GraphQlRequest(name, query, variables))
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    internal companion object {
        const val PAGE = 50
        const val TOP = 10

        private const val AMPLIFY_FIELDS = "firstFansOptIn { eligibilityStatus enabledAtTimestamp countdownMillis } firstFansPreEnrollment { status }"
        private const val TRACK = "urn title artworkUrlTemplate createdAt public share { access } counts { plays likes comments reposts } $AMPLIFY_FIELDS"
        private const val TOTALS = "plays likes comments reposts downloads"

        const val HOME =
            "query FetchMyTracks(\$first: Int, \$topListenersLimit: Int) { myTracks(first: \$first) { tracks { $TRACK } } " +
                "activeCreatorSubscription { planId } me { urn username } " +
                "stats7Days: totalsByWindow(windowInput: { timewindow: DAYS_7 }) { $TOTALS } " +
                "statsAllTime: totalsByWindow(windowInput: { timewindow: ALL_TIME }) { $TOTALS } " +
                "topListeners: topFansByWindow(metric: PLAYS, windowInput: { timewindow: DAYS_7, limit: \$topListenersLimit }) { count fan { urn username avatarUrl followed } } }"
        const val TRACKS = "query MyTracks(\$first: Int, \$after: String) { myTracks(first: \$first, after: \$after) { tracks { $TRACK } pageInfo { endCursor } } }"

        /** The parts all of an artist's statistics share; [scope] is the track they are narrowed to, when there is one. */
        private fun insightParts(scope: String) =
            "totals: totalsByWindow(${scope}windowInput: \$window) { $TOTALS } " +
                "points: timeseriesByWindow(${scope}metric: \$metric, windowInput: \$window) { value timestamp } " +
                "fans: topFansByWindow(${scope}metric: \$metric, windowInput: \$window) { count fan { urn username avatarUrl followed } } " +
                "countries: topCountriesByWindow(${scope}metric: \$metric, windowInput: \$window) { count country { name countryCode } } " +
                "cities: topCitiesByWindow(${scope}metric: \$metric, windowInput: \$window) { count city { name country { countryCode } } } " +
                "playlists: topPlaylistsByWindow(${scope}metric: \$metric, windowInput: \$window) { count playlist { urn title } } " +
                "sources: topAlgorithmsByWindow(${scope}metric: \$metric, windowInput: \$window) { count algorithm { name } } "
        val INSIGHTS = "query ArtistInsights(\$metric: MetricType!, \$window: TimeWindowInput!) { ${insightParts("")}" +
            "tracks: topTracksByWindow(metric: \$metric, windowInput: \$window) { count track { urn } } }"
        val TRACK_INSIGHTS = "query ArtistInsights(\$metric: MetricType!, \$window: TimeWindowInput!, \$track: String!) { ${insightParts("trackUrn: \$track, ")}}"
        const val TITLES = "query InsightTracks(\$urns: [ID!]!) { tracks(urns: \$urns) { urn title artworkUrlTemplate } }"
        const val CREDITS = "query CreatorCredits { me { featureCredits { windowEndTimestamp promotedTracksFeature { availableTotalCredits subscriptionCreditLimit } } } }"
        const val QUOTA = "query UploadQuotaQuery { me { uploadQuota { secondsUploaded secondsLimit overQuota } } }"
        const val FANS_SHOWN = "query FeaturedFansOptOutStatus(\$input: FeaturedFansUserOptOutStatusInput!) { featuredFansArtistOptOutStatus(input: \$input) { optedOut } }"
        const val SHOW_FANS = "mutation UpdateFeaturedFansArtistOptOutStatus(\$input: FeaturedFansUserOptOutUpdateInput!) { updateFeaturedFansArtistOptOutStatus(input: \$input) { optedOut } }"
        const val PLAN = "query ActivePlan { activeCreatorSubscription { planId } }"
        const val LINK = "query TrackPermalinkAvailability(\$input: TrackPermalinkAvailabilityInput!) { trackPermalinkAvailability(input: \$input) { alreadyExists } }"
        const val ENABLE = "mutation EnableFirstFans(\$urn: ID!) { enableFirstFans(urn: \$urn) { track { $TRACK } } }"
    }
}

/** Amplify only takes tracks uploaded or made public in the last two weeks. */
private const val AMPLIFY_DAYS_MS = 14 * 86_400_000L

private fun JsonObject.long(name: String): Long = text(name)?.toDoubleOrNull()?.toLong() ?: 0L

/** "2026/12/28 16:02:34 +0000", which is how the dates of tracks come. */
private val SOUNDCLOUD_TIME = java.time.format.DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss Z", java.util.Locale.ROOT)

internal fun parseStudioTime(value: String?): Long? {
    if (value.isNullOrBlank()) return null
    value.toLongOrNull()?.let { return it }
    return runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(value, SOUNDCLOUD_TIME).toInstant().toEpochMilli() }.getOrNull()
}

private fun JsonObject.totals() = StudioTotals(long("plays"), long("likes"), long("comments"), long("reposts"), long("downloads"))

private fun String.artwork(size: String = "t500x500") = replace("{size}", size)

internal fun JsonObject.studioTrack(now: Long = System.currentTimeMillis()): StudioTrack? {
    val id = parseSoundCloudUrnId(text("urn")).takeIf { it > 0L } ?: return null
    val created = parseStudioTime(text("createdAt"))
    val access = StudioAccess.entries.firstOrNull { it.name == child("share")?.text("access") }
        ?: if (text("public") == "true") StudioAccess.PUBLIC else StudioAccess.PRIVATE
    val optIn = child("firstFansOptIn")
    val left = optIn?.long("countdownMillis") ?: 0L
    return StudioTrack(
        id = id,
        title = text("title").orEmpty(),
        artworkUrl = text("artworkUrlTemplate")?.artwork(),
        createdAtMs = created,
        access = access,
        counts = child("counts")?.totals() ?: StudioTotals(),
        amplify = amplifyState(
            status = optIn?.text("eligibilityStatus"),
            enabled = !optIn?.text("enabledAtTimestamp").isNullOrBlank(),
            leftMs = left,
            enrolled = child("firstFansPreEnrollment")?.text("status") == "ENROLLED",
            recent = created != null && now - created <= AMPLIFY_DAYS_MS,
        ),
        amplifyLeftMs = left,
    )
}

/** An amplified track is active while its countdown runs; one that is not can only start within two weeks of its release. */
internal fun amplifyState(status: String?, enabled: Boolean, leftMs: Long, enrolled: Boolean, recent: Boolean): Amplify = when {
    enabled && leftMs > 0 -> Amplify.ACTIVE
    enabled -> Amplify.COMPLETE
    status == null -> if (enrolled) Amplify.PENDING else Amplify.NONE
    // SoundCloud is still checking whether the track can be amplified, which starts nothing by itself.
    status == "PROCESSING" -> if (enrolled) Amplify.PENDING else Amplify.NONE
    status.startsWith("NOT_ELIGIBLE") -> Amplify.NOT_ELIGIBLE
    enrolled -> Amplify.PENDING
    recent -> Amplify.AVAILABLE
    else -> Amplify.NOT_ELIGIBLE
}

private fun JsonObject.fanRow(): StudioFan? {
    val fan = child("fan") ?: return null
    return StudioFan(
        id = parseSoundCloudUrnId(fan.text("urn")).takeIf { it > 0L } ?: return null,
        name = fan.text("username")?.takeIf { it.isNotBlank() } ?: return null,
        avatarUrl = fan.text("avatarUrl"),
        count = long("count"),
        followed = fan.text("followed") == "true",
    )
}

private fun JsonObject.has(list: String) = get(list)?.isJsonArray == true

internal fun JsonObject.studioHome(): StudioHome? {
    val data = child("data") ?: return null
    return StudioHome(
        userId = parseSoundCloudUrnId(data.child("me")?.text("urn")),
        plan = StudioPlan.of(data.child("activeCreatorSubscription")?.text("planId")),
        tracks = data.child("myTracks")?.rows("tracks")?.mapNotNull { it.studioTrack() },
        week = data.child("stats7Days")?.totals(),
        allTime = data.child("statsAllTime")?.totals(),
        // SoundCloud answers with more rows than asked for.
        fans = if (data.has("topListeners")) data.rows("topListeners").mapNotNull { it.fanRow() }.take(3) else null,
    )
}

internal fun JsonObject.studioTracks(): StudioTracksPage? {
    val mine = child("data")?.child("myTracks") ?: return null
    val rows = mine.rows("tracks").mapNotNull { it.studioTrack() }
    return StudioTracksPage(rows, mine.child("pageInfo")?.text("endCursor")?.takeIf { it.isNotBlank() && rows.isNotEmpty() })
}

internal fun JsonObject.topTracks(): List<Pair<Long, Long>> = child("data")?.rows("tracks").orEmpty().mapNotNull { row ->
    parseSoundCloudUrnId(row.child("track")?.text("urn")).takeIf { it > 0L }?.let { it to row.long("count") }
}.take(ArtistStudioSource.TOP)

internal fun JsonObject.trackTitles(): Map<Long, Pair<String, String?>> = child("data")?.rows("tracks").orEmpty()
    .associate { parseSoundCloudUrnId(it.text("urn")) to (it.text("title").orEmpty() to it.text("artworkUrlTemplate")?.artwork("t200x200")) }

internal fun JsonObject.insights(tracks: List<InsightItem>): Insights? {
    val data = child("data") ?: return null
    if (data.child("totals") == null && !data.has("points")) return null
    val top = ArtistStudioSource.TOP
    return Insights(
        totals = data.child("totals")?.totals(),
        points = if (data.has("points")) data.rows("points").mapNotNull { row -> parseStudioTime(row.text("timestamp"))?.let { InsightPoint(it, row.long("value")) } } else null,
        tracks = tracks,
        fans = data.rows("fans").mapNotNull { it.fanRow() }.take(top),
        countries = data.rows("countries").mapNotNull { row ->
            row.child("country")?.let { c -> InsightPlace(c.text("name") ?: return@mapNotNull null, c.text("countryCode"), row.long("count")) }
        }.take(top),
        cities = data.rows("cities").mapNotNull { row ->
            row.child("city")?.let { c -> InsightPlace(c.text("name") ?: return@mapNotNull null, c.child("country")?.text("countryCode"), row.long("count")) }
        }.take(top),
        playlists = data.rows("playlists").mapNotNull { row ->
            val list = row.child("playlist") ?: return@mapNotNull null
            InsightItem(parseSoundCloudUrnId(list.text("urn")), list.text("title") ?: return@mapNotNull null, null, row.long("count"))
        }.take(top),
        sources = data.rows("sources").mapNotNull { row ->
            InsightItem(0L, row.child("algorithm")?.text("name") ?: return@mapNotNull null, null, row.long("count"))
        }.take(top),
    )
}

/** Null both when SoundCloud did not answer and when the plan has no Amplify at all. */
internal fun JsonObject.amplifyCredits(): AmplifyCredits? {
    val credits = child("data")?.child("me")?.child("featureCredits") ?: return null
    val feature = credits.child("promotedTracksFeature") ?: return null
    val left = feature.long("availableTotalCredits").toInt()
    val total = feature.long("subscriptionCreditLimit").toInt()
    // Plans without a limit answer with a negative or a huge number.
    val unlimited = left < 0 || total < 0 || total >= 10_000
    return AmplifyCredits(if (unlimited) Int.MAX_VALUE else left, total.takeIf { !unlimited }, credits.long("windowEndTimestamp").takeIf { it > 0 })
}

internal fun JsonObject.uploadQuota(): UploadQuota? {
    val quota = child("data")?.child("me")?.child("uploadQuota") ?: return null
    return UploadQuota(quota.long("secondsUploaded"), quota.long("secondsLimit").takeIf { it > 0 })
}

internal fun JsonObject.genreLists(): Pair<List<String>, List<String>>? {
    val genres = child("data")?.child("genres") ?: return null
    fun of(name: String) = genres.get(name)?.takeIf { it.isJsonArray }?.asJsonArray?.toList().orEmpty()
        // The first of each list stands for the whole of it: it is a chart, not a genre.
        .filter { it.isJsonPrimitive }.map { it.asString }.filterNot { it.startsWith("All ") }
    return (of("music") to of("audio")).takeIf { it.first.isNotEmpty() }
}
