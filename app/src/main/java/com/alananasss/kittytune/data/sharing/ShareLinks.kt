package com.alananasss.kittytune.data.sharing

import android.util.Log
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.network.ProxyManager
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.domain.User
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.UUID

/**
 * SoundCloud share links, done the way the official Android app does them (com.soundcloud.android
 * 2026.12.04: `sharing/ShareLinkBuilder`, `sharing/shrinklink`, `sharing/LinkResolver`, `sharer`).
 *
 * - A shared link is the item's web url, plus its secret token as a path segment when it is private,
 *   plus `ref` (where it was shared: `clipboard` for Copy Link), `p=a` (Android), `c` (1 when the
 *   sharer owns the item) and `si`, a fresh sharing id.
 * - Shortening goes through `shrinklink.soundcloud.com`: `POST /create {"longLink"}` answers
 *   `{"shortLink":"https://on.soundcloud.com/…"}` and `GET /resolve?shortLink=` answers
 *   `{"longLink"}`. The shortener adds the `utm_*` campaign parameters first, as the app does.
 * - The sharing id is what puts a name on a link: once the sharer's app reports the share (the
 *   `share` click on the telemetry pipeline), `POST /sharer-id/identify-sharer {"token": si}` on
 *   api-mobile tells whoever opens the link who sent it.
 */
object ShareLinks {
    private const val SHRINKLINK = "https://shrinklink.soundcloud.com/"
    private const val USER_AGENT = "SoundCloud/2026.12.04-beta (Android 14; Pixel 8)"
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val gson = Gson()

    /** Hosts whose links only stand for another SoundCloud link (LinkResolver). */
    private val SHORT_HOSTS = setOf("on.soundcloud.com", "soundcloud.app.goo.gl")

    /** Every host the official app opens itself (its deep-link intent filters). */
    val APP_HOSTS = setOf(
        "soundcloud.com", "www.soundcloud.com", "m.soundcloud.com", "on.soundcloud.com",
        "soundcloud.app.goo.gl", "sc.soundcloud.com", "ul.soundcloud.com",
    )

    enum class Kind(val urnType: String) { TRACK("tracks"), PLAYLIST("playlists"), USER("users") }

    /** What is being shared. [secretToken] is set for private tracks and playlists. */
    data class Shareable(
        val kind: Kind,
        val id: Long,
        val webUrl: String,
        val ownerId: Long?,
        val secretToken: String? = null,
        /** For the optional "Listen to … on #SoundCloud" text (ShareTextBuilder). */
        val title: String? = null,
        val artist: String? = null,
        val isAlbum: Boolean = false,
    ) {
        val urn: String get() = "soundcloud:${kind.urnType}:$id"
    }

    /** A link as it will be copied, before and after shortening. */
    data class Built(val longUrl: String, val sharingId: String?)

    fun isShortLink(url: String): Boolean = hostOf(url) in SHORT_HOSTS

    fun isSoundCloudLink(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.startsWith("soundcloud://", ignoreCase = true)) return true
        return hostOf(trimmed) in APP_HOSTS
    }

    private fun hostOf(url: String): String? =
        parse(url)?.host?.lowercase(Locale.ROOT)

    private fun parse(url: String): HttpUrl? {
        val trimmed = url.trim()
        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) trimmed else "https://$trimmed"
        return withScheme.toHttpUrlOrNull()
    }

    /** A fresh sharing id: a UUID without dashes, like the app's DefaultSharingIdentifiers. */
    fun newSharingId(): String = UUID.randomUUID().toString().replace("-", "").uppercase(Locale.ROOT)

    /**
     * The long link the app would copy. [withSharingId] adds `si`, which only names the sharer once
     * [reportShare] has gone through; without it the link is anonymous.
     */
    fun build(item: Shareable, myUserId: Long?, withSharingId: Boolean, referrer: String? = "clipboard"): Built {
        val base = parse(item.webUrl) ?: return Built(item.webUrl, null)
        val builder = base.newBuilder()
        // Private items carry their secret token as a path segment, unless the url already has it.
        val token = item.secretToken?.takeIf { it.isNotBlank() }
        if (token != null && base.pathSegments.none { it == token } && base.queryParameter("secret_token") != token) {
            builder.addPathSegment(token)
        }
        val sharingId = if (withSharingId) newSharingId() else null
        // "Other options" (the system share sheet) has no referrer, as in the app.
        if (referrer != null) builder.addQueryParameter("ref", referrer)
        builder.addQueryParameter("p", "a")
        if (myUserId != null && myUserId > 0 && item.ownerId != null) {
            builder.addQueryParameter("c", if (item.ownerId == myUserId) "1" else "0")
        }
        if (sharingId != null) builder.addQueryParameter("si", sharingId)
        return Built(builder.build().toString(), sharingId)
    }

    /** The bare link: web url and secret token, nothing that tracks the share. */
    fun plain(item: Shareable): String {
        val base = parse(item.webUrl) ?: return item.webUrl
        val token = item.secretToken?.takeIf { it.isNotBlank() } ?: return base.toString()
        if (base.pathSegments.any { it == token }) return base.toString()
        return base.newBuilder().addPathSegment(token).build().toString()
    }

    /**
     * `on.soundcloud.com` link for [longUrl], with the app's campaign parameters. The official app
     * sends its OAuth token here; KittyTune only does when [authenticated] (a link signed with the
     * user's name anyway), so an anonymous short link is not tied to the account. Shrinklink
     * accepts both.
     */
    suspend fun shorten(
        longUrl: String,
        utmSource: String = "clipboard",
        utmMedium: String = "text",
        authenticated: Boolean = false,
    ): String =
        withContext(Dispatchers.IO) {
            val withCampaign = parse(longUrl)?.newBuilder()
                ?.addQueryParameter("utm_source", utmSource)
                ?.addQueryParameter("utm_medium", utmMedium)
                ?.addQueryParameter("utm_campaign", "social_sharing")
                ?.build()?.toString() ?: longUrl
            val body = JsonObject().apply { addProperty("longLink", withCampaign) }.toString()
            val request = shrinklinkRequest("create", authenticated).post(body.toRequestBody(JSON)).build()
            ProxyManager.getOkHttpClient(KittyTuneApp.instance).newCall(request).execute().use { response ->
                check(response.code < 400) { "shrinklink answered ${response.code}" }
                val json = JsonParser.parseString(response.body.string()).asJsonObject
                json.get("shortLink")?.asString?.takeIf { it.startsWith("http") }
                    ?: error("shrinklink answered without a shortLink")
            }
        }

    /**
     * The long link behind an on.soundcloud.com (or old soundcloud.app.goo.gl) link, or [url]
     * itself when it is not short or cannot be expanded.
     */
    suspend fun expand(url: String): String = withContext(Dispatchers.IO) {
        if (!isShortLink(url)) return@withContext url
        val normalized = parse(url)?.toString() ?: return@withContext url
        val viaShrinklink = runCatching {
            // Anonymous: opening a link someone sent does not need to tell SoundCloud who opened it.
            val request = shrinklinkRequest("resolve", authenticated = false) { addQueryParameter("shortLink", normalized) }.get().build()
            ProxyManager.getOkHttpClient(KittyTuneApp.instance).newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                JsonParser.parseString(response.body.string()).asJsonObject.get("longLink")?.asString
            }
        }.getOrNull()
        if (!viaShrinklink.isNullOrBlank()) return@withContext viaShrinklink
        // The short host also answers with a redirect to the same long link.
        runCatching {
            val client = ProxyManager.getOkHttpClient(KittyTuneApp.instance).newBuilder().followRedirects(false).build()
            client.newCall(Request.Builder().url(normalized).header("User-Agent", USER_AGENT).get().build()).execute()
                .use { it.header("Location") }
        }.getOrNull()?.takeIf { it.startsWith("http") } ?: url
    }

    private fun shrinklinkRequest(path: String, authenticated: Boolean, query: HttpUrl.Builder.() -> Unit = {}): Request.Builder {
        val url = SHRINKLINK.toHttpUrlOrNull()!!.newBuilder().addPathSegment(path).apply(query).build()
        return Request.Builder().url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .apply {
                if (!authenticated) return@apply
                val tokens = TokenManager(KittyTuneApp.instance)
                val token = tokens.getAccessToken()
                if (!tokens.isGuestMode() && !token.isNullOrBlank()) header("Authorization", "OAuth $token")
            }
    }

    private val APP_URI = Regex("""^soundcloud:(?://)?([a-z-]+)[/:]([^/?#]+)""", RegexOption.IGNORE_CASE)

    /**
     * `soundcloud://sounds:123`, `soundcloud://tracks/123`, `soundcloud:playlists:5`… (the app's own
     * scheme, LocalEntityUriResolver) as the `soundcloud:<type>:<id>` urn the search opens, or null.
     */
    fun appUriToUrn(uri: String): String? {
        val match = APP_URI.find(uri.trim()) ?: return null
        val type = when (match.groupValues[1].lowercase(Locale.ROOT)) {
            "sounds", "tracks" -> "tracks"
            "playlists", "sets" -> "playlists"
            "users" -> "users"
            else -> return null
        }
        val id = match.groupValues[2].takeIf { it.all(Char::isDigit) } ?: return null
        return "soundcloud:$type:$id"
    }

    /** The `si` sharing id of a SoundCloud link, if it has one. */
    fun sharingIdOf(url: String): String? =
        parse(url)?.queryParameter("si")?.trim()?.takeIf { it.length in 16..64 && it.all(Char::isLetterOrDigit) }

    /** Whether the link says its sharer owns the item (`c=1`). */
    fun sharedByOwner(url: String): Boolean = parse(url)?.queryParameter("c") == "1"

    /** Who shared a link, from its `si`; null when SoundCloud does not know the id. */
    suspend fun identifySharer(sharingId: String): User? = withContext(Dispatchers.IO) {
        try {
            val response = RetrofitClient.create().identifySharer(mapOf("token" to sharingId))
            if (!response.isSuccessful) return@withContext null
            val json = response.body()?.takeIf { it.isJsonObject } ?: return@withContext null
            gson.fromJson(json, User::class.java)?.takeIf { it.numericId > 0 }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ShareLinks", "identify-sharer failed", e)
            null
        }
    }
}
