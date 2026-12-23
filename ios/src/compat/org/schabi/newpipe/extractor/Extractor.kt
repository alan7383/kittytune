package org.schabi.newpipe.extractor

import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.services.youtube.YoutubeService

open class InfoItem(val url: String, val name: String, val thumbnails: List<Image>)
class Image(val url: String, val height: Int, val width: Int)
class Page(val url: String?, val id: String?)
class InfoItemsPage<T : InfoItem>(val items: List<T>, val nextPage: Page?) { fun hasNextPage() = nextPage != null }
enum class MediaFormat(val mimeType: String) { MPEG_4("video/mp4"), WEBM("video/webm"), M4A("audio/mp4"), WEBMA("audio/webm") }

/** The part of NewPipe the app uses, on YouTube's own interface. Its client gives plain links, so no script is run. */
object NewPipe {
    private var downloader: Downloader? = null
    fun init(downloader: Downloader) { this.downloader = downloader }
    fun getDownloader(): Downloader = downloader ?: error("NewPipe is not initialised")
}
object ServiceList { val YouTube = YoutubeService() }
