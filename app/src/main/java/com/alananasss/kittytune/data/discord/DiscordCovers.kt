package com.alananasss.kittytune.data.discord

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Collections
import java.util.concurrent.TimeUnit

/** Has Discord itself take in a cover from the web, as its own apps do, with no service in between. */
internal class DiscordCovers(
    private val token: String,
    client: OkHttpClient,
    private val baseUrl: String = "https://discord.com/api/v9",
) {
    private val client = client.newBuilder().callTimeout(5, TimeUnit.SECONDS).build()

    /** An image Discord has taken in keeps its name, so each one is asked for once. */
    private val known = Collections.synchronizedMap(object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 200
    })

    /** What to call the image at [url] in a presence, or null when Discord did not take it. */
    suspend fun nameOf(url: String, applicationId: String): String? = known[url] ?: withContext(Dispatchers.IO) {
        val body = buildJsonObject { putJsonArray("urls") { add(url) } }.toString()
        val request = Request.Builder()
            .url("$baseUrl/applications/$applicationId/external-assets")
            .header("Authorization", token)
            .header("User-Agent", DiscordRemoteAuthManager.USER_AGENT)
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Discord did not take the cover: HTTP ${response.code}")
                    return@use null
                }
                Json.parseToJsonElement(response.body.string()).jsonArray.firstOrNull()?.jsonObject
                    ?.get("external_asset_path")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?.let { "mp:$it" }?.also { known[url] = it }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Discord did not take the cover: ${error.javaClass.simpleName}")
            null
        }
    }

    private companion object {
        const val TAG = "DiscordCovers"
    }
}
