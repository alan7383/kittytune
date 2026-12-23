package org.schabi.newpipe.extractor.services.youtube

import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.InfoItemsPage
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.linkhandler.LinkHandler
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream

private const val API = "https://www.youtube.com/youtubei/v1/"

private fun post(endpoint: String, body: JSONObject, headers: Map<String, List<String>>): JSONObject {
    val response = NewPipe.getDownloader().execute(Request("POST", endpoint, headers + ("Content-Type" to listOf("application/json")), body.toString().encodeToByteArray()))
    if (response.responseCode() != 200) throw ExtractionException("YouTube answered ${response.responseCode()}")
    return JSONObject(response.responseBody())
}

class InnertubeClientRequestInfo private constructor(val clientInfo: ClientInfo, val deviceInfo: DeviceInfo) {
    class ClientInfo(val clientName: String, val clientVersion: String, val clientId: String, val clientScreen: String)
    class DeviceInfo(val platform: String, val deviceMake: String, val deviceModel: String, val osName: String, val osVersion: String)

    internal fun context(localization: Localization, country: ContentCountry, visitorData: String?) = JSONObject().put("client", JSONObject().apply {
        put("clientName", clientInfo.clientName); put("clientVersion", clientInfo.clientVersion); put("clientScreen", clientInfo.clientScreen)
        put("platform", deviceInfo.platform); put("deviceMake", deviceInfo.deviceMake); put("deviceModel", deviceInfo.deviceModel)
        put("osName", deviceInfo.osName); put("osVersion", deviceInfo.osVersion)
        put("hl", localization.languageCode); put("gl", country.countryCode); put("utcOffsetMinutes", 0)
        if (visitorData != null) put("visitorData", visitorData)
    })

    companion object {
        /** The client NewPipe 0.27.2 uses: its links need neither a script nor a token. */
        fun ofVisionOsClient() = InnertubeClientRequestInfo(ClientInfo("VISIONOS", "1.04", "101", "WATCH"), DeviceInfo("MOBILE", "Apple", "RealityDevice17,1", "visionOS", "26.6.0.23O770"))
    }
}

object YoutubeParsingHelper {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private fun random(size: Int) = buildString { repeat(size) { append(ALPHABET.random()) } }
    fun generateContentPlaybackNonce() = random(16)
    fun generateTParameter() = random(12)
    fun isVisionOsStreamingUrl(url: String) = "&c=VISIONOS" in url
    fun getVisionOsUserAgent(localization: Localization?) =
        "com.google.visionos.youtube/1.04(RealityDevice17,1; U; CPU visionOS 26_6_0 like Mac OS X; ${(localization ?: Localization.DEFAULT).getCountryCode()})"
    fun getVisitorDataFromInnertube(info: InnertubeClientRequestInfo, localization: Localization, country: ContentCountry, headers: Map<String, List<String>>, url: String, embedUrl: String?, useGuide: Boolean): String =
        post(url + (if (useGuide) "guide" else "visitor_id") + "?prettyPrint=false", JSONObject().put("context", info.context(localization, country, null)), headers)
            .optJSONObject("responseContext")?.optString("visitorData")?.takeIf { it.isNotEmpty() } ?: throw ParsingException("No visitor data")
}

/** This client's links carry no throttling parameter; one that did would be handed back as it is. */
object YoutubeJavaScriptPlayerManager { fun getUrlWithThrottlingParameterDeobfuscated(videoId: String, url: String): String = url }

class StreamLinkHandlerFactory internal constructor() {
    fun fromUrl(url: String): LinkHandler = LinkHandler(url, ID.find(url)?.groupValues?.get(1) ?: throw ParsingException("No video in $url"))
    private companion object { val ID = Regex("(?:[?&]v=|youtu\\.be/|/(?:shorts|embed|live|v)/)([A-Za-z0-9_-]{11})") }
}
class SearchQueryHandlerFactory internal constructor() { fun fromQuery(query: String, filters: List<String>, sort: String) = SearchQueryHandler(query, filters, sort) }

class YoutubeService internal constructor() {
    val streamLHFactory = StreamLinkHandlerFactory()
    val searchQHFactory = SearchQueryHandlerFactory()
    fun getStreamExtractor(url: String) = StreamExtractor(streamLHFactory.fromUrl(url).id)
    fun getPlaylistExtractor(url: String) = PlaylistExtractor(url)

    internal fun search(handler: SearchQueryHandler, page: Page?): InfoItemsPage<InfoItem> {
        val body = JSONObject().put("context", web())
        if (page != null) body.put("continuation", page.id)
        else {
            body.put("query", handler.searchString)
            when (handler.contentFilters.firstOrNull()) { "videos" -> "EgIQAfABAQ=="; "channels" -> "EgIQAvABAQ=="; "playlists" -> "EgIQA/ABAQ=="; else -> null }?.let { body.put("params", it) }
        }
        val answer = post(API + "search?prettyPrint=false", body, WEB_HEADERS)
        val items = found(answer, "videoRenderer").mapNotNull(::item)
        // The other continuations of the page belong to its filter chips.
        val next = found(answer, "continuationItemRenderer").firstNotNullOfOrNull { it.optJSONObject("continuationEndpoint")?.optJSONObject("continuationCommand")?.optString("token")?.takeIf(String::isNotEmpty) }
        return InfoItemsPage(items, next?.let { Page(API + "search", it) })
    }
}

class PlaylistExtractor internal constructor(private val url: String) {
    private var page: InfoItemsPage<InfoItem>? = null
    val initialPage: InfoItemsPage<InfoItem> get() = page ?: error("Call fetchPage() first")

    /** A mix has no page of its own: it is the queue beside its first video. */
    fun fetchPage() {
        val list = Regex("[?&]list=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1) ?: throw ParsingException("No playlist in $url")
        val body = JSONObject().put("context", web())
        page = if (list.startsWith("RD")) {
            val video = Regex("[?&]v=([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1) ?: list.takeLast(11)
            InfoItemsPage(found(post(API + "next?prettyPrint=false", body.put("videoId", video).put("playlistId", list), WEB_HEADERS), "playlistPanelVideoRenderer").mapNotNull(::item), null)
        } else InfoItemsPage(found(post(API + "browse?prettyPrint=false", body.put("browseId", "VL$list"), WEB_HEADERS), "playlistVideoRenderer").mapNotNull(::item), null)
    }
}

class StreamExtractor internal constructor(private val id: String) {
    private var streams: JSONObject? = null
    var length = 0L
        private set

    fun fetchPage() {
        val info = InnertubeClientRequestInfo.ofVisionOsClient()
        val headers = mapOf("User-Agent" to listOf(YoutubeParsingHelper.getVisionOsUserAgent(Localization.DEFAULT)), "X-Goog-Api-Format-Version" to listOf("2"))
        val visitor = YoutubeParsingHelper.getVisitorDataFromInnertube(info, Localization.DEFAULT, ContentCountry.DEFAULT, headers, API, null, false)
        val nonce = YoutubeParsingHelper.generateContentPlaybackNonce()
        val answer = post("${API}player?prettyPrint=false&t=${YoutubeParsingHelper.generateTParameter()}&id=$id", JSONObject()
            .put("context", info.context(Localization.DEFAULT, ContentCountry.DEFAULT, visitor)).put("videoId", id).put("cpn", nonce).put("contentCheckOk", true).put("racyCheckOk", true), headers)
        val state = answer.optJSONObject("playabilityStatus")
        if (state?.optString("status") != "OK") throw ContentNotAvailableException(state?.optString("reason")?.ifEmpty { null } ?: "The video cannot be played")
        cpn = nonce
        length = answer.optJSONObject("videoDetails")?.optString("lengthSeconds")?.toLongOrNull() ?: 0
        streams = answer.optJSONObject("streamingData")
    }

    private var cpn = ""
    private fun formats(list: String, kind: String) = streams?.optJSONArray(list).objects().filter { it.optString("mimeType").startsWith(kind) && it.optString("url").isNotEmpty() }
    private fun link(f: JSONObject) = f.optString("url") + "&cpn=" + cpn
    private fun codec(f: JSONObject) = f.optString("mimeType").substringAfter("codecs=\"", "").substringBefore('"').ifEmpty { null }
    private fun type(f: JSONObject) = f.optString("mimeType").substringBefore(';').let { t -> MediaFormat.entries.firstOrNull { it.mimeType == t } }

    val audioStreams: List<AudioStream> get() = formats("adaptiveFormats", "audio/").map { f ->
        val track = f.optJSONObject("audioTrack")?.optString("displayName").orEmpty().lowercase()
        val kind = when { track.isEmpty() -> null; "original" in track -> AudioTrackType.ORIGINAL; "descriptive" in track -> AudioTrackType.DESCRIPTIVE
            f.optJSONObject("audioTrack")?.optBoolean("audioIsDefault") == true -> AudioTrackType.ORIGINAL; else -> AudioTrackType.DUBBED }
        AudioStream(link(f), type(f), codec(f), f.optInt("bitrate"), f.optInt("averageBitrate", f.optInt("bitrate")) / 1000, kind)
    }
    val videoStreams: List<VideoStream> get() = video("formats", false)
    val videoOnlyStreams: List<VideoStream> get() = video("adaptiveFormats", true)
    private fun video(list: String, only: Boolean) = formats(list, "video/").map { VideoStream(link(it), type(it), codec(it), it.optInt("bitrate"), it.optString("qualityLabel"), only) }
}

private val WEB_HEADERS = mapOf("Origin" to listOf("https://www.youtube.com"), "Referer" to listOf("https://www.youtube.com"), "X-YouTube-Client-Name" to listOf("1"), "X-YouTube-Client-Version" to listOf("2.20260805.01.00"))
private fun web() = JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", "2.20260805.01.00").put("platform", "DESKTOP").put("hl", "en").put("gl", "GB"))

private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

/** Every object named [name], in the order of the page: the boxes around them change often. */
private fun found(root: Any?, name: String, into: MutableList<JSONObject> = ArrayList()): List<JSONObject> {
    when (root) {
        is JSONObject -> for (key in root.keys()) { val value = root.opt(key); if (key == name && value is JSONObject) into += value else found(value, name, into) }
        is JSONArray -> for (i in 0 until root.length()) found(root.opt(i), name, into)
    }
    return into
}

private fun JSONObject.text(name: String): String? = optJSONObject(name)?.let { t -> t.optString("simpleText").ifEmpty { t.optJSONArray("runs").objects().joinToString("") { it.optString("text") } } }?.ifEmpty { null }
private fun JSONObject.images(name: String) = optJSONObject(name)?.optJSONArray("thumbnails").objects().map { Image(it.optString("url").let { u -> if (u.startsWith("//")) "https:$u" else u }, it.optInt("height"), it.optInt("width")) }

private fun item(v: JSONObject): InfoItem? {
    val id = v.optString("videoId").ifEmpty { return null }; val title = v.text("title") ?: return null
    val owner = listOf("ownerText", "longBylineText", "shortBylineText").firstOrNull { v.has(it) }
    val channel = owner?.let { v.optJSONObject(it)?.optJSONArray("runs").objects().firstOrNull() }
    val path = channel?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")?.ifEmpty { null }
    val seconds = v.text("lengthText")?.split(':')?.fold(0L) { n, part -> n * 60 + (part.trim().toLongOrNull() ?: 0) } ?: -1
    return StreamInfoItem("https://www.youtube.com/watch?v=$id", title, v.images("thumbnail"), channel?.optString("text")?.ifEmpty { null }, path?.let { "https://www.youtube.com/channel/$it" },
        v.optJSONObject("channelThumbnailSupportedRenderers")?.optJSONObject("channelThumbnailWithLinkRenderer")?.images("thumbnail").orEmpty(),
        seconds, v.text("viewCountText")?.filter { it.isDigit() }?.toLongOrNull() ?: -1, v.text("publishedTimeText"))
}
