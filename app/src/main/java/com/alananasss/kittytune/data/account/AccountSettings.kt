package com.alananasss.kittytune.data.account

import com.alananasss.kittytune.data.messages.MessagesRepository
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.domain.GraphQlRequest
import com.alananasss.kittytune.ui.player.GRAPHQL
import com.alananasss.kittytune.ui.player.child
import com.alananasss.kittytune.ui.player.rows
import com.alananasss.kittytune.ui.player.text
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * The switches SoundCloud keeps on the account itself. Its usage data, news and advertising ones are left out on
 * purpose: they only steer SoundCloud's own app, and nothing here has to do with them.
 */
enum class AccountSwitch {
    /** Being named among the first and top fans of other artists' tracks. */
    FAN,

    /** The first and top fans shown on one's own tracks. */
    ARTIST_FANS,

    /** Likes and reactions shown to others in discovery, such as "Liked by" playlists. */
    ACTIVITIES,
    MESSAGES,
}

/** [UNKNOWN]: SoundCloud could not be reached, so the account may or may not be gone. */
enum class AccountDeletion { DELETED, REFUSED, UNKNOWN }

/** Reads and changes the account's settings with the requests of SoundCloud's own app. */
class AccountSettingsSource(private val api: SoundCloudApi) {
    /** What SoundCloud answered for; a switch it said nothing about is left out. */
    suspend fun read(userId: Long): Map<AccountSwitch, Boolean> = withContext(Dispatchers.IO) {
        coroutineScope {
            val user = mapOf("input" to mapOf("userUrn" to "soundcloud:users:$userId"))
            val fan = async { ask("FeaturedFansOptOutStatus", FAN_STATUS, user)?.shown("featuredFansFanOptOutStatus") }
            val artist = async { ask("FeaturedFansOptOutStatus", ARTIST_STATUS, user)?.shown("featuredFansArtistOptOutStatus") }
            val activities = async { ask("me", PRIVACY, emptyMap())?.activitiesShown() }
            val messages = async { MessagesRepository.allowsMessagesFromAnyone() }
            buildMap {
                fan.await()?.let { put(AccountSwitch.FAN, it) }
                artist.await()?.let { put(AccountSwitch.ARTIST_FANS, it) }
                activities.await()?.let { put(AccountSwitch.ACTIVITIES, it) }
                messages.await()?.let { put(AccountSwitch.MESSAGES, it) }
            }
        }
    }

    /** What the switch is now, or null when SoundCloud did not take the change. */
    suspend fun write(switch: AccountSwitch, on: Boolean): Boolean? = withContext(Dispatchers.IO) {
        when (switch) {
            AccountSwitch.FAN -> ask("UpdateFeaturedFansFanOptOutStatus", SET_FAN, optOut(!on))?.shown("updateFeaturedFansFanOptOutStatus")
            AccountSwitch.ARTIST_FANS -> ask("UpdateFeaturedFansArtistOptOutStatus", SET_ARTIST, optOut(!on))?.shown("updateFeaturedFansArtistOptOutStatus")
            AccountSwitch.ACTIVITIES -> ask(
                "UpdateSetting", SET_PRIVACY, mapOf("input" to mapOf("name" to ACTIVITIES_NAME, "value" to mapOf("booleanValue" to on))),
            )?.child("data")?.child("updateSetting")?.child("setting")?.text("booleanValue")?.toBooleanStrictOrNull()
            AccountSwitch.MESSAGES -> on.takeIf { MessagesRepository.setAllowsMessagesFromAnyone(on) }
        }
    }

    /** Deletes the SoundCloud account for good, with its tracks and comments. */
    suspend fun deleteAccount(userId: Long): AccountDeletion = withContext(Dispatchers.IO) {
        if (userId <= 0L) return@withContext AccountDeletion.REFUSED
        val answer = attempt { api.deleteAccount("soundcloud:users:$userId").isSuccessful }
        if (answer == true) return@withContext AccountDeletion.DELETED
        // An answer lost on the way says nothing about the account itself, so that is what gets looked at.
        val found = attempt { api.lookUpUsers(listOf(userId)) }
        when {
            found != null && found[userId] == null -> AccountDeletion.DELETED
            answer == false || found != null -> AccountDeletion.REFUSED
            else -> AccountDeletion.UNKNOWN
        }
    }

    private fun optOut(out: Boolean) = mapOf("input" to mapOf("optedOut" to out))

    private suspend fun ask(name: String, query: String, variables: Map<String, Any>): JsonObject? =
        attempt { api.postGraphQl(GRAPHQL, GraphQlRequest(name, query, variables)) }

    private suspend fun <T> attempt(call: suspend () -> T): T? = try {
        call()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    internal companion object {
        const val ACTIVITIES_NAME = "liked_by_playlist"
        const val FAN_STATUS = "query FeaturedFansOptOutStatus(\$input: FeaturedFansUserOptOutStatusInput!) { featuredFansFanOptOutStatus(input: \$input) { optedOut } }"
        const val ARTIST_STATUS = "query FeaturedFansOptOutStatus(\$input: FeaturedFansUserOptOutStatusInput!) { featuredFansArtistOptOutStatus(input: \$input) { optedOut } }"
        const val SET_FAN = "mutation UpdateFeaturedFansFanOptOutStatus(\$input: FeaturedFansUserOptOutUpdateInput!) { updateFeaturedFansFanOptOutStatus(input: \$input) { optedOut } }"
        const val SET_ARTIST = "mutation UpdateFeaturedFansArtistOptOutStatus(\$input: FeaturedFansUserOptOutUpdateInput!) { updateFeaturedFansArtistOptOutStatus(input: \$input) { optedOut } }"
        const val PRIVACY = "query me { me { userSettings { userPrivacy { ... on BooleanSetting { __typename name booleanValue } } } } }"
        const val SET_PRIVACY = "mutation UpdateSetting(\$input: UpdateSettingInput!) { updateSetting(input: \$input) { " +
            "... on UpdateSettingSuccess { setting { ... on BooleanSetting { __typename name booleanValue } } } ... on InternalError { errorMessage } } }"
    }
}

/** SoundCloud keeps the opposite, "opted out"; an account it has nothing about is shown, as its app reads it. */
internal fun JsonObject.shown(answer: String): Boolean? =
    child("data")?.child(answer)?.let { it.text("optedOut")?.toBooleanStrictOrNull() != true }

internal fun JsonObject.activitiesShown(): Boolean? = child("data")?.child("me")?.child("userSettings")?.rows("userPrivacy")
    ?.firstOrNull { it.text("name") == AccountSettingsSource.ACTIVITIES_NAME }?.text("booleanValue")?.toBooleanStrictOrNull()
