package com.alananasss.kittytune.ui.player

import androidx.compose.runtime.mutableStateMapOf
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.domain.GraphQlRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Someone's repost: [urn] names the repost itself, [item] the track or playlist that was reposted. */
data class Repost(val urn: String, val item: String)

/** How many people left each emoji on a repost, and which of them are the signed-in user's. */
data class RepostEmoji(val counts: Map<String, Int> = emptyMap(), val mine: Set<String> = emptySet()) {
    fun toggled(emoji: String): RepostEmoji {
        val add = emoji !in mine
        val count = (counts[emoji] ?: 0) + if (add) 1 else -1
        return RepostEmoji(if (count > 0) counts + (emoji to count) else counts - emoji, if (add) mine + emoji else mine - emoji)
    }
}

/**
 * The emoji left on the reposts of Home. Unlike those on a track, a repost has no moment to leave one on: each person
 * has each emoji once, and a second click takes it back, as in SoundCloud's own app.
 */
class RepostReactions(private val scope: CoroutineScope, private val api: SoundCloudApi) {
    /** What changed since Home was loaded, by repost. */
    private val changed = mutableStateMapOf<String, RepostEmoji>()
    private val sending = mutableSetOf<Pair<String, String>>()

    fun of(repost: Repost, loaded: RepostEmoji): RepostEmoji = changed[repost.urn] ?: loaded

    fun toggle(repost: Repost, loaded: RepostEmoji, emoji: String, onError: (Exception) -> Unit) {
        if (!sending.add(repost.urn to emoji)) return
        val before = of(repost, loaded)
        changed[repost.urn] = before.toggled(emoji)
        scope.launch {
            try {
                api.writeReaction(emoji !in before.mine, REPOST, repost.item, repost.urn, emoji)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Another emoji may have been clicked meanwhile: only this one goes back.
                changed[repost.urn] = of(repost, loaded).toggled(emoji)
                onError(e)
            } finally {
                sending.remove(repost.urn to emoji)
            }
        }
    }

    /** Everyone who left [emoji], or any emoji when it is null, on the repost; null when SoundCloud could not say. */
    suspend fun people(repost: Repost, emoji: String?): List<TrackReaction>? = try {
        val all = mutableListOf<TrackReaction>()
        var cursor: String? = null
        for (page in 1..MAX_PAGES) {
            val variables = mapOf(
                "parentUrn" to repost.item, "interactionTypeUrn" to REPOST, "targetUrns" to listOf(repost.urn), "limit" to 50,
            ) + (emoji?.let { mapOf("interactionTypeValueUrn" to it.reactionUrn()) } ?: emptyMap()) + (cursor?.let { mapOf("cursor" to it) } ?: emptyMap())
            val answer = api.postGraphQl(GRAPHQL, GraphQlRequest("PaginatedTargetInteractions", PEOPLE, variables))
            all += answer.reactionPeople("targetInteractionsPaginated", "entries")
            cursor = answer.nextReactionCursor("targetInteractionsPaginated")?.takeIf { it != cursor } ?: break
        }
        all.distinctBy { it.userId to it.emoji }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val REPOST = "sc:interactiontype:repost"
        const val MAX_PAGES = 4
        const val PEOPLE =
            "query PaginatedTargetInteractions(\$parentUrn: String!, \$interactionTypeUrn: String!, \$targetUrns: [String!]!, \$interactionTypeValueUrn: String, \$limit: Int, \$cursor: String) { targetInteractionsPaginated(parentUrn: \$parentUrn, interactionTypeUrn: \$interactionTypeUrn, targetUrns: \$targetUrns, interactionTypeValueUrn: \$interactionTypeValueUrn, limit: \$limit, cursor: \$cursor) { entries { targetUrn, interactionTypeValueUrn, user { urn, username, userAvatarUrlTemplate } }, pageInfo { hasNextPage, endCursor } } }"
    }
}
