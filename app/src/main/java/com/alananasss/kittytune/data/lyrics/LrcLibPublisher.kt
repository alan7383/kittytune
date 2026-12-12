package com.alananasss.kittytune.data.lyrics

import com.alananasss.kittytune.data.network.ProxyManager
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest

/**
 * Publishes lyrics to LRCLIB (tester's list, 29: "a Publish button"). LRCLIB is the open lyrics database this app
 * reads from, and the only one of the app's sources that takes submissions without an account.
 *
 * LRCLIB asks for a small proof of work instead of a login: it hands out a prefix and a target, and the client
 * finds a number that, after the prefix, hashes (SHA-256) to at most the target. The answer goes in the
 * X-Publish-Token header.
 */
object LrcLibPublisher {

    private const val BASE = "https://lrclib.net/api"
    private const val USER_AGENT = "KittyTune/1.0 (Android; https://github.com/alananasss/kittytune)"
    private val gson = Gson()
    private val json = "application/json".toMediaType()

    data class Submission(
        val trackName: String,
        val artistName: String,
        val albumName: String,
        val durationSeconds: Int,
        val plainLyrics: String,
        val syncedLyrics: String,
    )

    sealed interface Result {
        data object Published : Result
        data class Failed(val message: String) : Result
    }

    private val client get() = ProxyManager.getOkHttpClient()

    suspend fun publish(submission: Submission): Result = withContext(Dispatchers.IO) {
        runCatching {
            val challenge = client.newCall(
                Request.Builder().url("$BASE/request-challenge").header("User-Agent", USER_AGENT)
                    .post(ByteArray(0).toRequestBody(null)).build()
            ).execute().use { r ->
                if (!r.isSuccessful) return@withContext Result.Failed("challenge ${r.code}")
                gson.fromJson(r.body?.string(), JsonObject::class.java)
            }
            val prefix = challenge.get("prefix").asString
            val target = challenge.get("target").asString
            val nonce = solve(prefix, target) { ensureActive() }
            val body = JsonObject().apply {
                addProperty("trackName", submission.trackName)
                addProperty("artistName", submission.artistName)
                addProperty("albumName", submission.albumName)
                addProperty("duration", submission.durationSeconds)
                addProperty("plainLyrics", submission.plainLyrics)
                addProperty("syncedLyrics", submission.syncedLyrics)
            }
            client.newCall(
                Request.Builder().url("$BASE/publish")
                    .header("User-Agent", USER_AGENT)
                    .header("X-Publish-Token", "$prefix:$nonce")
                    .post(gson.toJson(body).toRequestBody(json)).build()
            ).execute().use { r ->
                if (r.isSuccessful) Result.Published else Result.Failed("publish ${r.code}: ${r.body?.string()?.take(200)}")
            }
        }.getOrElse { Result.Failed(it.message ?: it.javaClass.simpleName) }
    }

    /** The smallest number whose SHA-256, after [prefix], is at most [targetHex]. */
    fun solve(prefix: String, targetHex: String, checkCancelled: () -> Unit = {}): Long {
        val target = hexToBytes(targetHex)
        val digest = MessageDigest.getInstance("SHA-256")
        val prefixBytes = prefix.toByteArray()
        var nonce = 0L
        while (true) {
            if (nonce and 0xFFFF == 0L) checkCancelled()
            digest.reset()
            digest.update(prefixBytes)
            digest.update(nonce.toString().toByteArray())
            if (atMost(digest.digest(), target)) return nonce
            nonce++
        }
    }

    private fun atMost(hash: ByteArray, target: ByteArray): Boolean {
        for (i in hash.indices) {
            val a = hash[i].toInt() and 0xFF
            val b = target.getOrNull(i)?.toInt()?.and(0xFF) ?: 0
            if (a != b) return a < b
        }
        return true
    }

    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}
