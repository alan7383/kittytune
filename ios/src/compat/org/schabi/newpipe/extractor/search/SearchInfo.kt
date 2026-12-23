package org.schabi.newpipe.extractor.search

import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.InfoItemsPage
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
import org.schabi.newpipe.extractor.services.youtube.YoutubeService

class SearchInfo private constructor(val relatedItems: List<InfoItem>, val nextPage: Page?) {
    fun hasNextPage() = nextPage != null
    companion object {
        fun getInfo(service: YoutubeService, handler: SearchQueryHandler): SearchInfo = service.search(handler, null).let { SearchInfo(it.items, it.nextPage) }
        fun getMoreItems(service: YoutubeService, handler: SearchQueryHandler, page: Page): InfoItemsPage<InfoItem> = service.search(handler, page)
    }
}
