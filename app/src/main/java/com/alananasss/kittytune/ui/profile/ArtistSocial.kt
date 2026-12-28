package com.alananasss.kittytune.ui.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.network.parseSoundCloudUrnId
import com.alananasss.kittytune.domain.GraphQlRequest
import com.alananasss.kittytune.ui.player.GRAPHQL
import com.alananasss.kittytune.ui.player.child
import com.alananasss.kittytune.ui.player.rows
import com.alananasss.kittytune.ui.player.text
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Which releases of a followed artist SoundCloud tells the listener about, by its own names. */
enum class ReleaseNotices { NEW_RELEASES, PERSONALIZED, NONE }

/** Someone the listener follows who follows the artist too. */
data class KnownFollower(val id: Long, val name: String, val avatarUrl: String?)

internal data class KnownFollowersPage(val people: List<KnownFollower>, val total: Int, val cursor: String?)

/** What ties the listener to the artist on show: the people they both know, and the notifications they asked for. */
class ArtistSocial(private val scope: CoroutineScope, private val api: SoundCloudApi, private val onFailed: () -> Unit = {}) {
    var artistId = 0L
        private set
    var known by mutableStateOf<List<KnownFollower>>(emptyList())
        private set
    var knownTotal by mutableIntStateOf(0)
        private set
    /** Null until it is known. */
    var notices by mutableStateOf<ReleaseNotices?>(null)
        private set
    var saving by mutableStateOf(false)
        private set

    private var cursor: String? = null
    private var more: Job? = null
    private var noticesAsked = false
    private var followedJustNow = false

    /** [id] is 0 for a profile that is not SoundCloud's, or when signed out. */
    fun load(id: Long) {
        if (id == artistId) return
        artistId = id
        known = emptyList()
        knownTotal = 0
        cursor = null
        more?.cancel()
        more = null
        notices = null
        noticesAsked = false
        followedJustNow = false
        saving = false
        if (id > 0L) loadMoreKnown()
    }

    fun loadMoreKnown() {
        if (more?.isActive == true || (known.isNotEmpty() && (cursor == null || known.size >= knownTotal))) return
        val id = artistId
        more = scope.launch {
            val page = ask("fetchMutuals", KNOWN, mapOf("urn" to urn(id), "input" to listOfNotNull("pageSize" to PAGE, cursor?.let { "cursor" to it }).toMap()))?.knownFollowers()
            if (page == null || artistId != id) return@launch
            val before = known.size
            known = (known + page.people).distinctBy { it.id }
            knownTotal = page.total
            // A page with nobody new ends the list, whatever the cursor says.
            cursor = page.cursor.takeIf { known.size > before }
        }
    }

    /** Only asked for an artist the listener follows: SoundCloud notifies about nobody else. */
    fun loadNotices() {
        val id = artistId
        if (id <= 0L || noticesAsked) return
        noticesAsked = true
        val wait = followedJustNow
        scope.launch {
            // SoundCloud needs a moment to have the follow before it has a setting for it.
            if (wait) delay(FOLLOW_SETTLES_MS)
            val level = api.releaseNoticesOf(id)
            if (artistId == id) notices = level
        }
    }

    /** Following again starts from SoundCloud's own choice, not from the one left before. */
    fun forgetNotices() {
        noticesAsked = false
        followedJustNow = true
        notices = null
    }

    fun chooseNotices(level: ReleaseNotices) {
        val id = artistId
        val before = notices
        if (saving || id <= 0L || level == before) return
        saving = true
        notices = level
        scope.launch {
            val now = ask("NotifyForTarget", NOTIFY, mapOf("targetUrn" to urn(id), "scope" to level.name))?.releaseNotices("notifyForTarget")
            if (artistId == id) {
                notices = now ?: before
                saving = false
            }
            if (now != level) onFailed()
        }
    }

    private suspend fun ask(name: String, query: String, variables: Map<String, Any>): JsonObject? = try {
        api.postGraphQl(GRAPHQL, GraphQlRequest(name, query, variables))
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun urn(id: Long) = "soundcloud:users:$id"

    private companion object {
        const val PAGE = 30
        const val FOLLOW_SETTLES_MS = 1500L
        const val KNOWN =
            "query fetchMutuals(\$urn: ID!, \$input: KnownFollowersInput) { user(urn: \$urn) { knownFollowers(input: \$input) { users { urn avatarUrl username } total cursor } } }"
        const val NOTIFY =
            "mutation NotifyForTarget(\$targetUrn: ID!, \$scope: NotificationScopeInput!) { notifyForTarget(targetUrn: \$targetUrn, scope: \$scope) " +
                "{ ... on NotificationSetting { targetUrn scopes } ... on MalformedInputError { errorMessage } ... on UnknownError { errorMessage } } }"
    }
}

private const val SETTING = "query MyNotificationSetting(\$targetUrn: ID!) { myNotificationSetting(targetUrn: \$targetUrn) { targetUrn scopes } }"

/** Null when SoundCloud could not be asked. */
internal suspend fun SoundCloudApi.releaseNoticesOf(artistId: Long): ReleaseNotices? = try {
    postGraphQl(GRAPHQL, GraphQlRequest("MyNotificationSetting", SETTING, mapOf("targetUrn" to "soundcloud:users:$artistId"))).releaseNotices("myNotificationSetting")
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

internal fun JsonObject.knownFollowers(): KnownFollowersPage? {
    val answer = child("data")?.child("user")?.child("knownFollowers") ?: return null
    val people = answer.rows("users").mapNotNull { row ->
        KnownFollower(
            id = parseSoundCloudUrnId(row.text("urn")).takeIf { it > 0L } ?: return@mapNotNull null,
            name = row.text("username")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null,
            avatarUrl = row.text("avatarUrl"),
        )
    }
    return KnownFollowersPage(people, maxOf(answer.text("total")?.toIntOrNull() ?: 0, people.size), answer.text("cursor")?.takeIf { it.isNotBlank() })
}

/** Null when SoundCloud refused, or answered with a level this app does not know. */
internal fun JsonObject.releaseNotices(field: String): ReleaseNotices? {
    val scopes = child("data")?.child(field)?.get("scopes")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
    if (scopes.isEmpty) return ReleaseNotices.NONE
    return ReleaseNotices.entries.firstOrNull { level -> scopes.any { it.isJsonPrimitive && it.asString == level.name } }
}
