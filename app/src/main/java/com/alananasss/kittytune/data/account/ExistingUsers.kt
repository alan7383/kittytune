package com.alananasss.kittytune.data.account

import com.alananasss.kittytune.data.messages.MessageUser
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.domain.GraphQlRequest
import com.alananasss.kittytune.ui.player.GRAPHQL
import com.alananasss.kittytune.ui.player.child
import com.alananasss.kittytune.ui.player.text
import com.google.gson.JsonObject
import java.io.IOException

/** Who these accounts are, with null for one that no longer exists. Throws when SoundCloud gives no clear answer. */
internal suspend fun SoundCloudApi.lookUpUsers(ids: Collection<Long>): Map<Long, MessageUser?> =
    ids.chunked(40).fold(emptyMap()) { found, some ->
        found + postGraphQl(GRAPHQL, GraphQlRequest("Users", usersQuery(some), emptyMap<String, Any>())).existingUsers(some)
    }

internal fun usersQuery(ids: List<Long>): String =
    ids.joinToString(" ", "query Users { ", " }") { "u$it: user(urn: \"soundcloud:users:$it\") { username avatarUrl }" }

internal fun JsonObject.existingUsers(ids: List<Long>): Map<Long, MessageUser?> {
    val data = child("data")
    if (has("errors") || data == null || ids.any { !data.has("u$it") }) throw IOException("No clear answer about these accounts")
    return ids.associateWith { id ->
        data.child("u$id")?.let { MessageUser(id = id, username = it.text("username").orEmpty(), avatarUrl = it.text("avatarUrl"), permalink = null, verified = false, followersCount = 0) }
    }
}
