package com.alananasss.kittytune.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.network.parseSoundCloudUrnId
import com.alananasss.kittytune.domain.GraphQlRequest
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Someone among those who played a track the most. [canHide] is true for the listener's own place, and for the artist. */
data class TopFan(val userId: Long, val name: String, val avatarUrl: String?, val verified: Boolean, val plays: Int, val canHide: Boolean)

enum class FanPeriod { ALL_TIME, FIRST_WEEK }

/** Something SoundCloud gives a track, such as its first hundred listeners. [earnedAt] is null until it has it. */
data class TrackBadge(val kind: String, val icon: String?, val earnedAt: Long?)

/** The fans and the badges of the track on show, as SoundCloud's own app has them under a track. Nothing when signed out. */
class TrackHonours(private val scope: CoroutineScope, private val api: SoundCloudApi, private val onHideFailed: () -> Unit = {}) {
    var trackId = 0L
        private set
    var fans by mutableStateOf<Map<FanPeriod, List<TopFan>>>(emptyMap())
        private set
    var badges by mutableStateOf<List<TrackBadge>>(emptyList())
        private set

    val hasFans get() = fans.values.any { it.isNotEmpty() }
    val hasBadges get() = badges.any { it.earnedAt != null }

    private var fansAsked = false
    private var badgesAsked = false

    /** [id] is 0 for a track that is not SoundCloud's. Only what is shown is asked for, once a track. */
    fun load(id: Long, withFans: Boolean, withBadges: Boolean) {
        if (id != trackId) {
            trackId = id
            fans = emptyMap()
            badges = emptyList()
            fansAsked = false
            badgesAsked = false
        }
        if (id <= 0L) return
        val urn = "soundcloud:tracks:$id"
        if (withFans && !fansAsked) {
            fansAsked = true
            ask(id, "TopFans", FANS, mapOf("input" to mapOf("trackUrn" to urn), "trackUrn" to urn)) { fans = it.topFans() }
        }
        if (withBadges && !badgesAsked) {
            badgesAsked = true
            ask(id, "TrackBadges", BADGES, mapOf("trackUrn" to urn)) { badges = it.trackBadges() }
        }
    }

    private fun ask(id: Long, name: String, query: String, variables: Map<String, Any>, onAnswer: (JsonObject) -> Unit) {
        scope.launch {
            try {
                val answer = api.postGraphQl(GRAPHQL, GraphQlRequest(name, query, variables))
                if (trackId == id) onAnswer(answer)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The track is shown without them.
            }
        }
    }

    /** Takes [fan] off the list for good: SoundCloud has no way back. */
    fun hide(period: FanPeriod, fan: TopFan) {
        val id = trackId
        val field = if (period == FanPeriod.ALL_TIME) "updateTopFansAllTimeStatus" else "updateTopFansFirstWeekStatus"
        val input = mapOf("trackUrn" to "soundcloud:tracks:$id", "fanUrn" to "soundcloud:users:${fan.userId}", "removed" to true)
        scope.launch {
            val hidden = try {
                api.postGraphQl(
                    GRAPHQL,
                    GraphQlRequest("RemoveAsATopFan", "mutation RemoveAsATopFan(\$input: TopFansUpdateStatusInput) { $field(input: \$input) { removed } }", mapOf("input" to input)),
                ).child("data")?.child(field)?.text("removed") == "true"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (!hidden) onHideFailed()
            else if (trackId == id) fans = fans.mapValues { (of, list) -> if (of == period) list.filterNot { it.userId == fan.userId } else list }
        }
    }

    private companion object {
        const val PERIOD =
            "{ fans { totalPlays fan { allowedInteractions(trackUrn: \$trackUrn) { canRemove } avatarUrlTemplate username verified urn } } }"
        const val FANS =
            "query TopFans(\$input: TopFansInput!, \$trackUrn: ID!) { topFans(input: \$input) { hasArtistOptedOut allTime $PERIOD firstPeriod $PERIOD } }"
        const val BADGES =
            "query TrackBadges(\$trackUrn: ID!) { trackBadges(trackUrn: \$trackUrn) { earnedAt template { icon lockedIcon templateName } } }"
    }
}

internal fun JsonObject.topFans(): Map<FanPeriod, List<TopFan>> {
    val all = child("data")?.child("topFans")?.takeIf { it.text("hasArtistOptedOut") != "true" } ?: return emptyMap()
    fun of(name: String) = all.child(name)?.rows("fans").orEmpty().mapNotNull { row ->
        val fan = row.child("fan") ?: return@mapNotNull null
        TopFan(
            userId = parseSoundCloudUrnId(fan.text("urn")).takeIf { it > 0L } ?: return@mapNotNull null,
            name = fan.text("username")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null,
            avatarUrl = fan.text("avatarUrlTemplate")?.replace("{size}", "t120x120"),
            verified = fan.text("verified") == "true",
            plays = row.text("totalPlays")?.toIntOrNull() ?: 0,
            canHide = fan.child("allowedInteractions")?.text("canRemove") == "true",
        )
    }.distinctBy { it.userId }
    return mapOf(FanPeriod.ALL_TIME to of("allTime"), FanPeriod.FIRST_WEEK to of("firstPeriod"))
}

/** The earned ones first, the newest at the top. */
internal fun JsonObject.trackBadges(): List<TrackBadge> =
    child("data")?.rows("trackBadges").orEmpty().mapNotNull { row ->
        val template = row.child("template") ?: return@mapNotNull null
        val earnedAt = row.text("earnedAt")?.toDoubleOrNull()?.toLong()?.takeIf { it > 0L }
        TrackBadge(
            kind = template.text("templateName") ?: return@mapNotNull null,
            icon = template.text(if (earnedAt != null) "icon" else "lockedIcon")?.takeIf { it.startsWith("https://") },
            earnedAt = earnedAt,
        )
    }.sortedByDescending { it.earnedAt ?: 0L }

private val COUNTS = mapOf("TEN" to 10, "HUNDRED" to 100, "FIVE_HUNDRED" to 500, "THOUSAND" to 1000)
private val COUNTED = Regex("FIRST_(TEN|HUNDRED|FIVE_HUNDRED|THOUSAND)_(LISTENERS|REPEAT_LISTENERS|COMMENTS)")

/** The name of a badge, what it says once earned and until then, and the number they mention; null for one this app does not know. */
internal fun TrackBadge.wording(): Pair<BadgeTexts, Int?>? {
    COUNTED.matchEntire(kind)?.destructured?.let { (count, of) ->
        val texts = when (of) {
            "LISTENERS" -> BadgeTexts.FIRST_FANS
            "REPEAT_LISTENERS" -> BadgeTexts.ON_REPEAT
            else -> BadgeTexts.TALKED_ABOUT
        }
        return texts to COUNTS.getValue(count)
    }
    return when (kind) {
        "P1000_PLACEMENT" -> BadgeTexts.TAKING_OFF
        "PLAYLISTED_BUZZING" -> BadgeTexts.BUZZING
        "CHARTED" -> BadgeTexts.CHARTED
        "GOATED" -> BadgeTexts.GOATED
        else -> null
    }?.let { it to null }
}

internal enum class BadgeTexts(val title: Int, val earned: Int, val locked: Int) {
    FIRST_FANS(R.string.badge_first_fans_name, R.string.badge_first_fans_earned, R.string.badge_first_fans_locked),
    ON_REPEAT(R.string.badge_on_repeat_name, R.string.badge_on_repeat_earned, R.string.badge_on_repeat_locked),
    TALKED_ABOUT(R.string.badge_talked_about_name, R.string.badge_talked_about_earned, R.string.badge_talked_about_locked),
    TAKING_OFF(R.string.badge_taking_off_name, R.string.badge_taking_off_earned, R.string.badge_taking_off_locked),
    BUZZING(R.string.badge_buzzing_name, R.string.badge_buzzing_earned, R.string.badge_buzzing_locked),
    CHARTED(R.string.badge_charted_name, R.string.badge_charted_earned, R.string.badge_charted_locked),
    GOATED(R.string.badge_goated_name, R.string.badge_goated_earned, R.string.badge_goated_locked),
}
