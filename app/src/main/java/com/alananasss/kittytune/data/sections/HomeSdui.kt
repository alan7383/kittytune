package com.alananasss.kittytune.data.sections

import android.content.Context
import android.util.Log
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.SessionManager
import com.alananasss.kittytune.data.SoundCloudSelectionLabels
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.network.ProxyManager
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.player.emojiCounts
import com.alananasss.kittytune.ui.player.emojiOfReaction
import com.alananasss.kittytune.ui.home.HomeFilter
import com.alananasss.kittytune.ui.home.HomeItemNote
import com.alananasss.kittytune.ui.home.HomeLayout
import com.alananasss.kittytune.ui.home.HomeLink
import com.alananasss.kittytune.ui.home.HomePromo
import com.alananasss.kittytune.ui.home.HomeSection
import com.alananasss.kittytune.ui.home.SectionType
import com.alananasss.kittytune.utils.LocaleUtils
import com.alananasss.kittytune.utils.SoundCloudLocalizationUtils
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * SoundCloud's own GraphQL SDUI home page (`graph.soundcloud.com/graphql`, `HomeSduiQuery`).
 *
 * Returns server-driven sections (reposts from people followed, "Hot for you", "Your discoveries",
 * "Your favorites", "Liked by people you follow", latest uploads with badges, genre content wall,
 * quick shortcuts) while preserving `mixed-selections` as the signed-in fallback and guest flow.
 */
object HomeSdui {

    private const val TAG = "HomeSdui"
    private const val ENDPOINT = "https://graph.soundcloud.com/graphql"
    private const val PAGE_SIZE = 30
    private const val MAX_PAGES = 3
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient
        get() = ProxyManager.getOkHttpClient(KittyTuneApp.instance)
            .newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()

    private fun locContext(): Context {
        val base = KittyTuneApp.instance
        return runCatching { LocaleUtils.updateBaseContextLocale(base) }.getOrDefault(base)
    }

    suspend fun fetch(): List<HomeSection>? = withContext(Dispatchers.IO) {
        val ctx = locContext()
        val all = mutableListOf<HomeSection>()
        val seenCursors = HashSet<String>()
        var cursor: String? = null
        var page = 0
        while (page < MAX_PAGES) {
            val data = post(actionParams = null, after = cursor) ?: if (page == 0) return@withContext null else break
            all += parsePage(data, ctx)
            val pageInfo = data.obj("pageInfo")
            val next = pageInfo?.str("nextCursor")?.takeIf { it.isNotBlank() }
            if (pageInfo?.bool("hasNextPage") != true || next == null || !seenCursors.add(next)) break
            cursor = next
            page++
        }
        all.distinctBy { it.key }.takeIf { it.isNotEmpty() }
    }

    internal fun parsePage(homeSdui: JsonObject, context: Context = locContext()): List<HomeSection> =
        homeSdui.arr("sections").orEmpty().mapNotNull { runCatching { parseSection(it.asJsonObject, context) }.getOrNull() }

    suspend fun replace(params: String): HomeSection? = withContext(Dispatchers.IO) {
        val data = post(actionParams = params) ?: return@withContext null
        val ctx = locContext()
        data.arr("sections")?.firstNotNullOfOrNull { runCatching { parseSection(it.asJsonObject, ctx) }.getOrNull() }
    }

    private fun post(actionParams: String?, after: String? = null): JsonObject? = runCatching {
        val context = KittyTuneApp.instance
        val tokenManager = TokenManager(context)
        if (tokenManager.isGuestMode()) return null
        var token = tokenManager.getAccessToken() ?: SessionManager.harvestStoredSession(context)
        if (token.isNullOrBlank()) return null
        if (tokenManager.shouldRefreshAccessToken()) {
            token = SessionManager.refreshSessionBlocking(context, staleToken = token, timeoutMs = 6_000L) ?: token
        }
        val input = JsonObject().apply {
            addProperty("useLiteLayout", true)
            addProperty("first", PAGE_SIZE)
            if (actionParams != null) addProperty("actionParams", actionParams)
            if (after != null) addProperty("after", after)
        }
        val body = JsonObject().apply {
            addProperty("operationName", "HomeSduiQuery")
            addProperty("query", QUERY)
            add("variables", JsonObject().apply { add("input", input) })
        }
        val bodyString = body.toString()
        val acceptLang = LocaleUtils.getAcceptLanguage(context)

        fun buildRequest(bearer: String): Request = Request.Builder()
            .url(ENDPOINT)
            .header("Accept", "application/json; charset=utf-8")
            .header("Authorization", "OAuth $bearer")
            .header("User-Agent", "SoundCloud-Android/2026.12.04-beta")
            .header("Accept-Language", acceptLang)
            .post(bodyString.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        fun executeCall(bearer: String): JsonObject? {
            return client.newCall(buildRequest(bearer)).execute().use { response ->
                if (response.code == 401 || response.code == 403) {
                    val refreshed = SessionManager.refreshSessionBlocking(context, staleToken = bearer, timeoutMs = 12_000L)
                    if (!refreshed.isNullOrBlank() && refreshed != bearer) {
                        return@use client.newCall(buildRequest(refreshed)).execute().use { retry ->
                            if (retry.code != 200) {
                                Log.e(TAG, "homeSdui retry answered ${retry.code}")
                                return@use null
                            }
                            val raw = retry.body.string()
                            if (raw.isBlank()) return@use null
                            JsonParser.parseString(raw).asJsonObject.obj("data")?.obj("homeSdui")
                        }
                    }
                }
                if (response.code != 200) {
                    Log.e(TAG, "homeSdui answered ${response.code}")
                    return@use null
                }
                val raw = response.body.string()
                if (raw.isBlank()) return@use null
                JsonParser.parseString(raw).asJsonObject.obj("data")?.obj("homeSdui")
            }
        }

        executeCall(token)
    }.onFailure { Log.e(TAG, "homeSdui failed: ${it.message}") }.getOrNull()

    // ── Parsing ────────────────────────────────────────────────────────────────────────────────

    private fun parseSection(s: JsonObject, ctx: Context): HomeSection? {
        val typename = s.str("__typename") ?: return null
        val urn = s.str("urn")
        val rawTitle = s.str("title")
        // "Mixed for alan" keeps the listener's name instead of collapsing to "Your moods".
        val labelled = if (rawTitle?.startsWith("Mixed for", ignoreCase = true) == true) {
            rawTitle
        } else {
            SoundCloudSelectionLabels.title(urn, rawTitle, ctx)
        }
        val title = labelled?.let { SoundCloudLocalizationUtils.localizeSectionTitle(it, ctx) }.orEmpty()
        val subtitle = localizeSubtitle(s.str("subtitle"), ctx)
            ?: SoundCloudSelectionLabels.subtitle(urn, null, ctx)

        return when (typename) {
            "CarouselSection" -> {
                val pairs = s.arr("results").orEmpty().mapNotNull { r ->
                    val o = r.asJsonObject
                    val item = entity(o.obj("result")) ?: return@mapNotNull null
                    item to HomeItemNote(text = localizeDescription(o.obj("metadata")?.str("description"), ctx))
                }
                build(title, subtitle, urn, HomeLayout.CAROUSEL, pairs)
            }
            "ContentWallSection" -> {
                val pairs = s.arr("results").orEmpty().mapNotNull { r ->
                    entity(r.asJsonObject.obj("result"))?.let { it to null }
                }
                val filters = s.arr("filters").orEmpty().mapNotNull { f ->
                    val o = f.asJsonObject
                    val params = o.obj("operation")?.str("params") ?: return@mapNotNull null
                    HomeFilter(o.str("caption").orEmpty(), o.bool("selected"), params, o.str("color"))
                }
                build(title, subtitle, urn, HomeLayout.CONTENT_WALL, pairs)?.copy(
                    rows = s.int("itemsPerColumn") ?: 3,
                    filters = filters.takeIf { it.isNotEmpty() },
                )
            }
            "PairSection" -> {
                val pairs = s.arr("results").orEmpty().mapNotNull { r ->
                    val o = r.asJsonObject
                    val item = entity(o.obj("result")) ?: return@mapNotNull null
                    val meta = o.obj("metadata")
                    val feature = (item as? Playlist)?.let { featureOf(it.urn) }
                    item to HomeItemNote(
                        text = feature?.let { describeFeature(it, ctx) } ?: meta?.str("description"),
                        image = meta?.str("backgroundImage"),
                    )
                }
                build(title, subtitle, urn, HomeLayout.PAIR, pairs)
            }
            "SuggestionsSection" -> {
                val pairs = s.arr("results").orEmpty().mapNotNull { r ->
                    val o = r.asJsonObject
                    val item = entity(o.obj("result")) ?: return@mapNotNull null
                    val reason = o.obj("metadata")?.obj("reason")
                    item to HomeItemNote(text = reason?.str("description"), image = reason?.str("icon"))
                }
                build(title, subtitle, urn, HomeLayout.SPOTLIGHT, pairs)
            }
            "RepostCarouselSection" -> {
                val pairs = s.arr("results").orEmpty().mapNotNull { r ->
                    val o = r.asJsonObject
                    val item = entity(o.obj("target")) ?: return@mapNotNull null
                    item to HomeItemNote(
                        text = o.str("caption")?.takeIf { it.isNotBlank() },
                        actor = user(o.obj("user")),
                        date = o.str("createdAt"),
                        repostUrn = o.str("urn"),
                        repostOf = o.obj("target")?.str("urn"),
                        reactions = o.obj("reactions")?.arr("reactionCounts").orEmpty().filter { it.isJsonObject }
                            .map { it.asJsonObject }.emojiCounts("reactionTypeValueUrn"),
                        myReactions = o.obj("reactions")?.arr("userInteractions").orEmpty()
                            .mapNotNull { emojiOfReaction(it.takeIf { v -> v.isJsonPrimitive }?.asString) },
                    )
                }
                build(title, subtitle, urn, HomeLayout.REPOSTS, pairs)
            }
            "UpdateCarouselSection" -> {
                val pairs = s.arr("results").orEmpty().mapNotNull { r ->
                    val o = r.asJsonObject
                    val item = entity(o.obj("result")) ?: return@mapNotNull null
                    val meta = o.obj("metadata")
                    item to HomeItemNote(
                        text = localizeCaption(meta?.str("caption"), ctx),
                        actor = user(meta?.obj("actor")),
                    )
                }
                build(title, subtitle, urn, HomeLayout.UPDATES, pairs)
            }
            "PromoCarouselSection" -> {
                val main = entity(s.obj("mainResult"))
                val rest = s.arr("results").orEmpty().mapNotNull { entity(it.asJsonObject) }
                val items = (listOfNotNull(main) + rest).distinctBy(::entityKey)
                val header = s.obj("header")
                build(title, subtitle, urn, HomeLayout.PROMO, items.map { it to null })?.copy(
                    promo = HomePromo(
                        headerImage = header?.str("image"),
                        headerText = header?.str("text"),
                        description = s.str("description"),
                        mainImage = s.str("mainImage"),
                        background = s.obj("backgroundImage")?.str("landscape"),
                        hasMain = main != null,
                    ),
                )
            }
            "ShortcutsSection" -> {
                val pairs = s.arr("results").orEmpty().mapNotNull { entity(it.asJsonObject)?.let { e -> e to null } }
                val action = s.obj("action")?.let { a ->
                    HomeLink(
                        caption = a.str("caption"),
                        url = a.obj("operation")?.str("url"),
                        icon = a.str("icon"),
                    )
                }
                build(title, subtitle, urn, HomeLayout.SHORTCUTS, pairs)?.copy(
                    rows = s.int("rows") ?: 2,
                    columns = s.int("columns") ?: 2,
                    action = action,
                )
            }
            "ListPreviewSection" -> {
                val main = entity(s.obj("main"))
                val tracks = s.arr("results").orEmpty().mapNotNull { entity(it.asJsonObject) }
                val items = (listOfNotNull(main) + tracks).distinctBy(::entityKey)
                build(title, subtitle, urn, HomeLayout.LIST_PREVIEW, items.map { it to null })
            }
            "SingleSection" -> build(
                title, subtitle, urn, HomeLayout.SPOTLIGHT,
                listOfNotNull(entity(s.obj("result"))?.let { it to null }),
            )
            "GallerySection", "SimpleListSection" -> build(
                title, subtitle, urn, HomeLayout.CAROUSEL,
                s.arr("results").orEmpty().mapNotNull { entity(it.asJsonObject)?.let { e -> e to null } },
            )
            else -> null
        }
    }

    private fun build(
        title: String,
        subtitle: String?,
        urn: String?,
        layout: HomeLayout,
        pairs: List<Pair<Any, HomeItemNote?>>,
    ): HomeSection? {
        if (pairs.isEmpty()) return null
        val content = pairs.map { it.first }
        val notes = pairs.map { it.second }.takeIf { list -> list.any { it != null } }
        val type = when {
            content.all { it is Track } -> SectionType.TRACKS_ROW
            content.all { it is User } -> SectionType.ARTISTS_ROW
            else -> SectionType.STATIONS_ROW
        }
        return HomeSection(
            title = title,
            subtitle = subtitle,
            content = content,
            type = type,
            id = urn,
            urn = urn,
            layout = layout,
            notes = notes,
        )
    }

    private fun entityKey(any: Any): String = when (any) {
        is Track -> "t${any.id}"
        is Playlist -> "p${any.urn ?: any.id}"
        is User -> "u${any.id}"
        else -> any.toString()
    }

    private fun entity(o: JsonObject?): Any? = when (o?.str("__typename")) {
        "Track" -> track(o)
        "Playlist" -> playlist(o)
        "User" -> user(o)
        else -> null
    }

    private fun track(o: JsonObject): Track? {
        val urn = o.str("urn") ?: return null
        val id = urn.substringAfterLast(':').toLongOrNull() ?: return null
        val counts = o.obj("counts")
        val auth = o.obj("authorization")
        return Track(
            id = id,
            title = o.str("trackTitle"),
            artworkUrl = sized(o.str("trackArtworkUrlTemplate")),
            durationMs = o.long("fullDuration"),
            user = user(o.obj("trackUser")),
            genre = o.str("genre")?.takeIf { it.isNotBlank() },
            permalinkUrl = o.str("trackPermalinkUrl"),
            createdAt = o.str("trackCreatedAt"),
            playbackCount = counts?.long("plays")?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt() ?: 0,
            likesCount = counts?.long("likes")?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt() ?: 0,
            monetizationModel = auth?.str("monetizationModel"),
        )
    }

    private fun playlist(o: JsonObject): Playlist? {
        val urn = o.str("urn") ?: return null
        val system = urn.startsWith("soundcloud:system-playlists:")
        val id = if (system) urn.hashCode().toLong() and 0x7fffffffL else urn.substringAfterLast(':').toLongOrNull() ?: return null
        val type = o.str("playlistType")
        val setType = type?.lowercase()?.takeIf { it in setOf("album", "ep", "single", "compilation") }
        return Playlist(
            id = id,
            title = o.str("playlistTitle"),
            artworkUrl = sized(o.str("playlistArtworkUrlTemplate")),
            calculatedArtworkUrl = null,
            trackCount = o.int("trackCount"),
            user = user(o.obj("playlistUser")),
            isAlbum = setType != null,
            permalinkUrl = o.str("playlistPermalinkUrl"),
            urn = urn,
            setType = setType,
            playlistType = setType,
            releaseDate = o.str("releaseDate")?.takeIf { it.isNotBlank() },
            likesCount = o.int("likesCount") ?: 0,
        )
    }

    private fun user(o: JsonObject?): User? {
        o ?: return null
        val urn = o.str("urn") ?: return null
        val id = urn.substringAfterLast(':').toLongOrNull() ?: return null
        return User(
            id = id,
            username = o.str("username"),
            avatarUrl = sized(o.str("userAvatarUrlTemplate")) ?: o.str("avatarUrl"),
            city = o.str("city")?.takeIf { it.isNotBlank() },
            country = o.str("country")?.takeIf { it.isNotBlank() },
            followersCount = o.int("followersCount") ?: 0,
            trackCount = o.int("tracksCount") ?: 0,
            permalinkUrl = o.str("userPermalinkUrl"),
            verified = o.bool("verified"),
            urn = urn,
        )
    }

    private fun sized(template: String?): String? =
        template?.takeIf { it.isNotBlank() }?.replace("{size}", "large")

    // ── Localization ─────────────────────────────────────────────────────────────────────────

    private fun featureOf(urn: String?): String? =
        urn?.takeIf { it.startsWith("soundcloud:system-playlists:") }?.removePrefix("soundcloud:system-playlists:")?.substringBefore(':')

    private fun describeFeature(feature: String, ctx: Context): String? = when (feature) {
        "deep-cuts" -> ctx.getString(R.string.sc_desc_deep_cuts)
        "forgotten-faves" -> ctx.getString(R.string.sc_desc_forgotten_faves)
        "heavy-rotation" -> ctx.getString(R.string.sc_desc_heavy_rotation)
        "always-on" -> ctx.getString(R.string.sc_desc_always_on)
        "new-for-you" -> ctx.getString(R.string.sc_desc_daily_drops)
        "weekly" -> ctx.getString(R.string.sc_desc_weekly_wave)
        "left-on-liked" -> ctx.getString(R.string.sc_desc_left_on_liked)
        "your-ride-or-dies" -> ctx.getString(R.string.sc_desc_ride_or_dies)
        else -> null
    }

    private fun localizeDescription(text: String?, ctx: Context): String? {
        if (text.isNullOrBlank()) return null
        val based = Regex("(?i)^Based on\\s+(.+)$").matchEntire(text.trim())
        return if (based != null) ctx.getString(R.string.sc_based_on, based.groupValues[1]) else text
    }

    private fun localizeSubtitle(text: String?, ctx: Context): String? = when {
        text.isNullOrBlank() -> null
        text.equals("today's pick", ignoreCase = true) -> ctx.getString(R.string.sc_selection_todays_pick)
        else -> text
    }

    private fun localizeCaption(text: String?, ctx: Context): String? = when (text?.uppercase()) {
        null -> null
        "NEW TRACK" -> ctx.getString(R.string.sc_update_new_track)
        "NEW PLAYLIST" -> ctx.getString(R.string.sc_update_new_playlist)
        "NEW ALBUM", "NEW EP" -> ctx.getString(R.string.sc_update_new_album)
        else -> text
    }

    // ── Json helpers ─────────────────────────────────────────────────────────────────────────

    private fun JsonObject.el(name: String): JsonElement? = get(name)?.takeUnless { it.isJsonNull }
    private fun JsonObject.obj(name: String): JsonObject? = el(name)?.takeIf { it.isJsonObject }?.asJsonObject
    private fun JsonObject.arr(name: String): JsonArray? = el(name)?.takeIf { it.isJsonArray }?.asJsonArray
    private fun JsonObject.str(name: String): String? = el(name)?.takeIf { it.isJsonPrimitive }?.asString
    private fun JsonObject.int(name: String): Int? = el(name)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() }
    private fun JsonObject.long(name: String): Long? = el(name)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asLong }.getOrNull() }
    private fun JsonObject.bool(name: String): Boolean = el(name)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asBoolean }.getOrNull() } ?: false
    private fun JsonArray?.orEmpty(): List<JsonElement> = this?.filter { !it.isJsonNull } ?: emptyList()

    private val QUERY = """
query HomeSduiQuery(${'$'}input: HomeSduiInput!) {
  homeSdui(input: ${'$'}input) {
    pageInfo { hasNextPage nextCursor }
    sections {
      __typename
      ... on BaseSection { urn title subtitle }
      ... on CarouselSection { carouselStyle results { metadata { description } result { ...Res } } }
      ... on UpdateCarouselSection { results { result { ...Res } metadata { caption actor { ...U } } } }
      ... on RepostCarouselSection { results { urn createdAt caption target { ...T ...P } user { ...U } reactions { reactionCounts { reactionTypeValueUrn count } userInteractions } } }
      ... on ContentWallSection { itemsPerColumn results { result { ...Res } } filters { ...Act color selected } }
      ... on ShortcutsSection { rows columns results { ...Res } action { ...Act icon } }
      ... on PairSection { results { metadata { description backgroundImage } result { ...Res } } }
      ... on PromoCarouselSection { header { text image } backgroundImage { landscape } mainResult { ...Res } mainImage description results { ...Res } }
      ... on ListPreviewSection { main { __typename ...P ...U } results { __typename ...T } }
      ... on SingleSection { result { ...Res } }
      ... on SuggestionsSection { results { metadata { reason { description icon } } result { ...Res } } }
      ... on GallerySection { results { ...Res } }
      ... on SimpleListSection { results { ...Res } }
    }
  }
}
fragment Act on BaseAction { __typename id caption operation { __typename ... on LinkOperation { url } ... on SduiNavigateOperation { params } ... on ReplaceOperation { target params } } }
fragment Res on SectionResult { __typename ...T ...P ...U }
fragment T on Track { __typename urn trackTitle: title genre fullDuration trackArtworkUrlTemplate: artworkUrlTemplate trackPermalinkUrl: permalinkUrl trackCreatedAt: createdAt counts { plays likes } authorization { policy monetizationModel snipped } trackUser: user { ...U } }
fragment P on Playlist { __typename urn playlistTitle: title playlistArtworkUrlTemplate: artworkUrlTemplate trackCount playlistType featureName releaseDate likesCount playlistPermalinkUrl: permalinkUrl playlistUser: user { ...U } }
fragment U on User { __typename urn username avatarUrl userAvatarUrlTemplate: avatarUrlTemplate userPermalinkUrl: permalinkUrl verified followersCount tracksCount city country }
""".trimIndent()
}
