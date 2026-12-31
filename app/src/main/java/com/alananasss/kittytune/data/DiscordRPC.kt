package com.alananasss.kittytune.data

import com.alananasss.kittytune.data.discord.DiscordCovers
import com.alananasss.kittytune.data.discord.DiscordGateway
import com.alananasss.kittytune.data.discord.DiscordPresenceActivity
import com.alananasss.kittytune.data.discord.discordPresence
import com.alananasss.kittytune.data.zapret.ZapretManager
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient

internal class DiscordRPC(
    val token: String,
    client: OkHttpClient = ZapretManager.newClient(),
    private val gateway: DiscordGateway = DiscordGateway(token, client),
    private val covers: DiscordCovers = DiscordCovers(token, client),
) {
    /** False when the presence, or only its cover, did not make it and is worth another try. */
    suspend fun updatePresence(activity: DiscordPresenceActivity): Boolean {
        val cover = activity.artworkUrl?.let { covers.nameOf(it, APPLICATION_ID) }
        val shown = gateway.show(discordPresence(discordActivityJson(activity, cover ?: LOGO_ASSET_ID)))
        return shown && (activity.artworkUrl == null || cover != null)
    }

    fun clearActivity() = gateway.clear()

    fun closeRPC() = gateway.close()

    companion object {
        const val APPLICATION_ID = "1473071817693331540"
        const val LOGO_ASSET_ID = "1473370878195794073"
    }
}

private const val LISTENING = 2

internal fun discordActivityJson(activity: DiscordPresenceActivity, image: String): JsonObject = buildJsonObject {
    put("application_id", DiscordRPC.APPLICATION_ID)
    put("type", LISTENING)
    put("name", activity.name)
    put("details", activity.details)
    put("state", activity.state)
    put("status_display_type", activity.statusDisplayType)
    if (activity.startMs != null || activity.endMs != null) putJsonObject("timestamps") {
        activity.startMs?.let { put("start", it) }
        activity.endMs?.let { put("end", it) }
    }
    putJsonObject("assets") {
        put("large_image", image)
        put("large_text", activity.artworkDescription)
    }
    if (activity.buttons.isNotEmpty()) {
        putJsonArray("buttons") { activity.buttons.forEach { add(it.first) } }
        putJsonObject("metadata") { putJsonArray("button_urls") { activity.buttons.forEach { add(it.second) } } }
    }
}
