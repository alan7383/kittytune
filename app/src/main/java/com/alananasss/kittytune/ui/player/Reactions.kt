package com.alananasss.kittytune.ui.player

import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.network.parseSoundCloudUrnId
import com.alananasss.kittytune.domain.GraphQlRequest
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The emoji SoundCloud's own app offers for a track. There is no heart among them: SoundCloud refuses it. */
internal val REACTION_EMOJIS = listOf("🔥", "👏", "🥹")

/** Left by SoundCloud's own app after a payment to the artist. Sent without one only when that is switched on. */
internal const val SUPPORT_REACTION = "💸"

/** How long SoundCloud's own app waits before it sends the same emoji for the same track again. */
internal const val REACTION_COOLDOWN_MS = 5_000L

/**
 * The emoji to show for a track: the three always there, then whatever else people left on it. SoundCloud picks other
 * emoji for some tracks and only its own app is told which, but the count names every one that was used.
 */
internal fun shownReactions(counts: Map<String, Int>): List<String> =
    REACTION_EMOJIS + (counts.keys - REACTION_EMOJIS.toSet()).sortedBy { it == SUPPORT_REACTION }

/** Someone's emoji: on one second of a track, or on a repost. [emoji] is only given when a list mixes several. */
data class TrackReaction(val userId: Long, val username: String, val avatarUrl: String?, val second: Long, val target: String = reactionTarget(second), val emoji: String? = null)

/** One emoji left on each second of a track, asked for a minute at a time while it plays. */
class ReactionMoments(private val scope: CoroutineScope, private val api: SoundCloudApi) {
    private var trackId = 0L
    private val moments = mutableMapOf<Long, String>()
    private val askedWindows = mutableSetOf<Long>()

    fun at(track: Long, second: Long): String? {
        if (track <= 0L || second < 0) return null
        if (track != trackId) {
            trackId = track
            moments.clear()
            askedWindows.clear()
        }
        // The next minute is asked for a little early, so that its first seconds are not missed.
        for (window in setOf(second / WINDOW, (second + AHEAD) / WINDOW)) if (askedWindows.add(window)) load(track, window)
        return moments[second]
    }

    private fun load(track: Long, window: Long) {
        val seconds = window * WINDOW until (window + 1) * WINDOW
        val variables = mapOf(
            "interactionTypeUrn" to TRACK_REACTION, "parentUrn" to "soundcloud:tracks:$track",
            "limitPerTarget" to 1, "targetUrns" to seconds.map(::reactionTarget),
        )
        scope.launch {
            try {
                val answer = api.postGraphQl(GRAPHQL, GraphQlRequest("ReactionsPerTarget", QUERY, variables)).reactionMoments()
                if (track == trackId) moments += answer
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // No emoji go by for this minute.
            }
        }
    }

    private companion object {
        const val WINDOW = 60L
        const val AHEAD = 5L
        const val QUERY =
            "query ReactionsPerTarget(\$interactionTypeUrn: String!, \$limitPerTarget: Int!, \$parentUrn: String!, \$targetUrns: [String!]!) { targetInteractions(interactionTypeUrn: \$interactionTypeUrn, parentUrn: \$parentUrn, limitPerTarget: \$limitPerTarget, targetUrns: \$targetUrns) { targetUrn, userInteraction } }"
    }
}

internal const val TRACK_REACTION = "sc:interactiontype:trackreaction"
internal const val GRAPHQL = "https://graph.soundcloud.com/graphql"
private val ADD_REACTION = "UpsertInteraction" to
    "mutation UpsertInteraction(\$input: InteractionInput!) { upsertInteraction(input: \$input) { interactionTypeUrn } }"
private val REMOVE_REACTION = "RemoveInteraction" to
    "mutation RemoveInteraction(\$input: InteractionInput!) { removeInteraction(input: \$input) }"

/** Leaves or takes back an emoji; throws when SoundCloud does not take it. */
internal suspend fun SoundCloudApi.writeReaction(add: Boolean, type: String, parent: String, target: String, emoji: String) {
    val input = mapOf(
        "parentUrn" to parent, "targetUrn" to target,
        "interactionTypeUrn" to type, "interactionTypeValueUrn" to emoji.reactionUrn(),
    )
    val (name, query) = if (add) ADD_REACTION else REMOVE_REACTION
    check(postGraphQl(GRAPHQL, GraphQlRequest(name, query, mapOf("input" to input))).commentLikeAccepted(add)) { "SoundCloud refused the reaction" }
}

private const val REACTION_VALUE = "sc:interactiontypevalue:"

/** The second of the track a reaction is left on, as SoundCloud's own app writes it. */
internal fun reactionTarget(second: Long): String = "ts:$second"

/** SoundCloud names an emoji by its code points. */
internal fun String.reactionUrn(): String =
    REACTION_VALUE + codePoints().toArray().joinToString("-") { Integer.toHexString(it) }

private val CODE_POINTS = Regex("[0-9a-f]{4,6}(-[0-9a-f]{4,6})*")

/** The emoji SoundCloud names so, or null for a value that is not one, such as the "like" of a comment. */
internal fun emojiOfReaction(urn: String?): String? {
    val name = urn?.removePrefix(REACTION_VALUE)?.lowercase()?.takeIf(CODE_POINTS::matches) ?: return null
    val points = name.split('-').map { it.toInt(16) }
    // Nothing below the arrows is an emoji on its own.
    if (points.first() < 0x2190 || points.any { !Character.isValidCodePoint(it) }) return null
    return String(points.toIntArray(), 0, points.size)
}

internal fun JsonObject.child(name: String): JsonObject? = get(name)?.takeIf { it.isJsonObject }?.asJsonObject
internal fun JsonObject.text(name: String): String? = get(name)?.takeIf { it.isJsonPrimitive }?.asString
internal fun JsonObject.rows(name: String): List<JsonObject> =
    get(name)?.takeIf { it.isJsonArray }?.asJsonArray?.filter { it.isJsonObject }?.map { it.asJsonObject }.orEmpty()

internal fun JsonObject.reactionCounts(): Map<String, Int> {
    return child("data")?.child("interactionCountsByParent")?.rows("interactionCounts").orEmpty().emojiCounts("interactionTypeValueUrn")
}

/** How many people left each emoji, from rows that name it under [name]. */
internal fun List<JsonObject>.emojiCounts(name: String): Map<String, Int> = mapNotNull { row ->
    val emoji = emojiOfReaction(row.text(name)) ?: return@mapNotNull null
    val count = row.get("count")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
    if (count > 0) emoji to count else null
}.toMap()

internal fun JsonObject.reactionMoments(): Map<Long, String> =
    child("data")?.rows("targetInteractions").orEmpty().mapNotNull { row ->
        val second = row.text("targetUrn")?.substringAfterLast(':')?.toLongOrNull() ?: return@mapNotNull null
        emojiOfReaction(row.text("userInteraction"))?.let { second to it }
    }.toMap()

/** Where the next page of [list] starts, or null at its end. */
internal fun JsonObject.nextReactionCursor(list: String): String? {
    val page = child("data")?.child(list)?.child("pageInfo") ?: return null
    if (page.get("hasNextPage")?.takeIf { it.isJsonPrimitive }?.asBoolean != true) return null
    return page.text("endCursor")?.takeIf { it.isNotBlank() }
}

internal fun JsonObject.reactionPeople(list: String = "parentInteractions", rows: String = "interactions"): List<TrackReaction> =
    child("data")?.child(list)?.rows(rows).orEmpty().mapNotNull { row ->
        val user = row.child("user") ?: return@mapNotNull null
        val target = row.text("targetUrn").orEmpty()
        TrackReaction(
            userId = parseSoundCloudUrnId(user.text("urn")),
            username = user.text("username").orEmpty(),
            avatarUrl = user.text("userAvatarUrlTemplate")?.takeIf { it.isNotBlank() }?.replace("{size}", "t50x50"),
            // KittyTune for Android used to write "soundcloud:tracks:1#secondsTimestamp=73".
            second = target.substringAfterLast(':').substringAfterLast('=').toLongOrNull() ?: 0L,
            target = target,
            emoji = emojiOfReaction(row.text("interactionTypeValueUrn")),
        )
    }.distinct()
