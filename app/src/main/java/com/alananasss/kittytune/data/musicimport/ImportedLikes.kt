package com.alananasss.kittytune.data.musicimport

import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.domain.GraphQlRequest
import com.alananasss.kittytune.ui.player.child
import com.alananasss.kittytune.ui.player.text
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException

/** The likes an earlier import brought in from a service: how many are left, or null when SoundCloud did not say. */
internal fun JsonObject.importedLikes(): Int? {
    val answer = child("data")?.child("canRemoveImportedLikes") ?: return null
    // Nothing was ever imported from there.
    if (answer.text("__typename") == "NotFoundError") return 0
    val count = answer.text("likesToBeRemoved")?.toDoubleOrNull()?.toInt() ?: return null
    return if (answer.text("canRemove") == "true") count else 0
}

internal fun JsonObject.likesWereRemoved(): Boolean =
    child("data")?.child("removeImportedLikes")?.let { it.text("likesToBeRemoved") != null && it.text("errorMessage") == null } == true

enum class ImportedLikesOutcome { REMOVED, MOVED, NOTHING_TO_MOVE, PLAYLIST_FAILED, FAILED }

/** Takes back the likes of an import, all at once, with the requests of SoundCloud's own app. */
internal class ImportedLikesSource(private val api: SoundCloudApi) {
    private val transfers = SoundCloudMusicImportRepository(api)

    suspend fun count(userPlatformUuid: String): Int? = ask("canRemoveImportedLikes", CAN_REMOVE, userPlatformUuid)?.importedLikes()

    suspend fun remove(userPlatformUuid: String): ImportedLikesOutcome =
        if (ask("removeImportedLikes", REMOVE, userPlatformUuid)?.likesWereRemoved() == true) ImportedLikesOutcome.REMOVED else ImportedLikesOutcome.FAILED

    /** The playlist is filled from the service, not from the likes: it must still have them before they are removed here. */
    suspend fun moveToPlaylist(userPlatformUuid: String): ImportedLikesOutcome {
        when (val there = transfers.externalLikedTracks(userPlatformUuid, limit = 1)) {
            is MusicImportResult.Success -> if ((there.data.pageInfo?.totalItems ?: there.data.tracks.orEmpty().size) == 0) return ImportedLikesOutcome.NOTHING_TO_MOVE
            else -> return ImportedLikesOutcome.FAILED
        }
        if (remove(userPlatformUuid) != ImportedLikesOutcome.REMOVED) return ImportedLikesOutcome.FAILED
        return if (transfers.startLikesSync(userPlatformUuid, importAsPlaylists = true) is MusicImportResult.Success) ImportedLikesOutcome.MOVED
        else ImportedLikesOutcome.PLAYLIST_FAILED
    }

    private suspend fun ask(name: String, query: String, userPlatformUuid: String): JsonObject? = try {
        api.postMusicImportGraphQl(GraphQlRequest(name, query, mapOf("input" to mapOf("userPlatformUuid" to userPlatformUuid))))
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val CAN_REMOVE = "query canRemoveImportedLikes(\$input: RemoveImportedLikesInput!) { canRemoveImportedLikes(input: \$input) { " +
            "... on CanRemoveImportedLikesStatus { canRemove likesToBeRemoved } ... on NotFoundError { __typename errorMessage } ... on ClientError { __typename errorMessage } } }"
        const val REMOVE = "mutation removeImportedLikes(\$input: RemoveImportedLikesInput!) { removeImportedLikes(input: \$input) { " +
            "... on RemoveImportedLikesResponse { likesToBeRemoved } ... on ClientError { __typename errorMessage } } }"
    }
}
