package org.schabi.newpipe.extractor.stream

import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.localization.DateWrapper

enum class DeliveryMethod { PROGRESSIVE_HTTP, DASH, HLS }
enum class AudioTrackType { ORIGINAL, DUBBED, DESCRIPTIVE, SECONDARY }

class StreamInfoItem(
    url: String, name: String, thumbnails: List<Image>, val uploaderName: String?, val uploaderUrl: String?, val uploaderAvatars: List<Image>,
    /** Seconds, -1 for a live. */
    val duration: Long, val viewCount: Long, val textualUploadDate: String?,
) : InfoItem(url, name, thumbnails) {
    val uploadDate: DateWrapper? get() = null
}

abstract class Stream(val content: String, val format: MediaFormat?, val codec: String?, val bitrate: Int) {
    val isUrl get() = true
    val deliveryMethod get() = DeliveryMethod.PROGRESSIVE_HTTP
}
class AudioStream(content: String, format: MediaFormat?, codec: String?, bitrate: Int, val averageBitrate: Int, val audioTrackType: AudioTrackType?) : Stream(content, format, codec, bitrate)
class VideoStream(content: String, format: MediaFormat?, codec: String?, bitrate: Int, private val quality: String, private val videoOnly: Boolean) : Stream(content, format, codec, bitrate) {
    val resolution: String get() = quality
    fun getResolution() = quality
    fun isVideoOnly() = videoOnly
}
