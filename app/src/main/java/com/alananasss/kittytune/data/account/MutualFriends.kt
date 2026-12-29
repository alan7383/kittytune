package com.alananasss.kittytune.data.account

import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.domain.GraphQlRequest
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.player.GRAPHQL
import com.alananasss.kittytune.ui.player.child
import com.alananasss.kittytune.ui.player.rows
import com.alananasss.kittytune.ui.player.text
import com.google.gson.JsonObject

/** The people one follows among someone's followers. On one's own account they are the ones who follow back. */
internal class MutualFriends(val users: List<User>, val total: Int, val cursor: String?)

private const val MUTUALS = "query fetchMutuals(\$urn: ID!, \$input: KnownFollowersInput) { user(urn: \$urn) { " +
    "knownFollowers(input: \$input) { users { urn avatarUrl username } total cursor } } }"

internal suspend fun SoundCloudApi.mutualFriends(userId: Long, cursor: String? = null, size: Int = 30): MutualFriends = postGraphQl(
    GRAPHQL,
    GraphQlRequest("fetchMutuals", MUTUALS, mapOf("urn" to "soundcloud:users:$userId", "input" to buildMap<String, Any> {
        cursor?.let { put("cursor", it) }
        put("pageSize", size)
    })),
).mutualFriends()

internal fun JsonObject.mutualFriends(): MutualFriends {
    val known = child("data")?.child("user")?.child("knownFollowers")
    val users = known?.rows("users").orEmpty().mapNotNull { row ->
        val urn = row.text("urn") ?: return@mapNotNull null
        val id = urn.substringAfterLast(':').toLongOrNull() ?: return@mapNotNull null
        User(id = id, username = row.text("username"), avatarUrl = row.text("avatarUrl"), urn = urn)
    }
    return MutualFriends(users, known?.text("total")?.toDoubleOrNull()?.toInt() ?: users.size, known?.text("cursor")?.ifBlank { null })
}
