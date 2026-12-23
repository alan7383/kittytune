@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package androidx.media3.exoplayer

import android.content.Context
import androidx.media3.common.*
import androidx.media3.exoplayer.source.SoundOf
import kotlinx.cinterop.useContents
import platform.AVFoundation.*
import platform.CoreMedia.*
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSURL
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Asked for by the screens that show a video; [headers] are what an address needs to be served. */
class VideoRenderersFactory(context: Context, internal val headers: (String) -> Map<String, String>) : DefaultRenderersFactory(context)

class DefaultLoadControl private constructor() {
    class Builder { fun setBufferDurationsMs(min: Int, max: Int, start: Int, restart: Int) = this; fun build() = DefaultLoadControl() }
}

/** A video, played by the system. */
internal class VideoDeck(media: MediaItem, headers: (String) -> Map<String, String>, startUs: Long) : Deck {
    val player = AVPlayer()
    private var item: AVPlayerItem? = null
    private var observer: Any? = null
    private var closed = false
    private var failure: String? = null
    private var playing = false
    private var speed = 1f
    private var wanted = startUs
    private var landed = false
    private var seeking = false
    private val from = (media.clippingConfiguration.startPositionMs * 1000).coerceAtLeast(0)
    private val until = media.clippingConfiguration.endPositionMs.takeIf { it > 0 && it != C.TIME_END_OF_SOURCE }?.let { it * 1000 }
    override var ended = false; private set

    init {
        fun open(url: String): AVURLAsset {
            val address = if (url.startsWith("/")) NSURL.fileURLWithPath(url) else NSURL(string = url)
            return AVURLAsset(uRL = address, options = mapOf<Any?, Any>("AVURLAssetHTTPHeaderFieldsKey" to headers(url)))
        }
        val pictures = open(media.localConfiguration?.uri.toString())
        val sound = (media.localConfiguration?.tag as? SoundOf)?.let { open(it.url) }
        player.preventsDisplaySleepDuringVideoPlayback = false
        if (sound == null) show(pictures) else ready(pictures) { ready(sound) { join(pictures, sound) } }
    }
    private fun ready(asset: AVURLAsset, then: () -> Unit) = asset.loadValuesAsynchronouslyForKeys(listOf("tracks", "duration")) { dispatch_async(dispatch_get_main_queue()) { if (!closed) then() } }
    private fun join(pictures: AVURLAsset, sound: AVURLAsset) {
        val both = AVMutableComposition.composition()
        for ((asset, type) in listOf(pictures to AVMediaTypeVideo, sound to AVMediaTypeAudio)) {
            val track = asset.tracksWithMediaType(type).firstOrNull() as? AVAssetTrack
            val into = both.addMutableTrackWithMediaType(type, 0)
            if (track == null || into?.insertTimeRange(CMTimeRangeMake(CMTimeMake(0, 1), asset.duration), track, CMTimeMake(0, 1), null) != true) { failure = "This video cannot be read"; return }
        }
        show(both)
    }
    private fun show(asset: AVAsset) {
        val made = AVPlayerItem(asset = asset); item = made
        until?.let { made.forwardPlaybackEndTime = time(it) }
        observer = NSNotificationCenter.defaultCenter.addObserverForName(AVPlayerItemDidPlayToEndTimeNotification, made, null) { ended = true }
        player.replaceCurrentItemWithPlayerItem(made); apply()
    }
    private fun time(us: Long) = CMTimeMake(us, 1_000_000)
    private fun kotlinx.cinterop.CValue<CMTime>.us(): Long = CMTimeGetSeconds(this).let { if (it.isNaN() || it.isInfinite()) -1 else (it * 1e6).toLong() }

    val size: VideoSize get() = item?.presentationSize?.useContents { VideoSize(width.toInt(), height.toInt()) } ?: VideoSize.UNKNOWN
    override val ready get() = item?.status == AVPlayerItemStatusReadyToPlay && landed && (!playing || player.timeControlStatus != AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate)
    override val positionUs get() = if (landed) (player.currentTime().us() - from).coerceAtLeast(0) else wanted
    override val durationUs: Long get() { val whole = item?.duration?.us() ?: -1; val end = until?.let { if (whole > 0) minOf(it, whole) else it } ?: whole; return if (end < 0) -1 else end - from }
    override val bufferedUs: Long get() = (item?.loadedTimeRanges?.lastOrNull() as? platform.Foundation.NSValue)?.let { CMTimeRangeGetEnd(it.CMTimeRangeValue).us() - from } ?: positionUs
    override val error: PlaybackException? get() {
        failure?.let { return PlaybackException(it, null, PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) }
        val i = item ?: return null
        if (i.status != AVPlayerItemStatusFailed) return null
        return PlaybackException(i.error?.localizedDescription, java.io.IOException("${i.error?.domain} ${i.error?.code}"), PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
    }
    override fun tick() {
        if (landed || item?.status != AVPlayerItemStatusReadyToPlay) return
        if (wanted + from <= 0) landed = true
        else if (!seeking) { seeking = true; val target = wanted; player.seekToTime(time(target + from), CMTimeMake(0, 1), CMTimeMake(0, 1)) { dispatch_async(dispatch_get_main_queue()) { seeking = false; if (target == wanted) landed = true } } }
        apply()
    }
    override fun seek(us: Long) {
        ended = false; wanted = us
        // Back at the start of a loop: the seek itself is enough, and waiting for it would show.
        if (item?.status == AVPlayerItemStatusReadyToPlay && us == 0L) { player.seekToTime(time(from)); landed = true; apply() } else { landed = false; tick() }
    }
    override fun play(on: Boolean) { playing = on; apply() }
    override fun tune(value: PlaybackParameters) { speed = value.speed; apply() }
    override fun volume(value: Float) { player.volume = value }
    private fun apply() { val rate = if (playing && !ended) speed else 0f; if (player.rate != rate) player.rate = rate }
    override fun close() { closed = true; observer?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }; player.pause(); player.replaceCurrentItemWithPlayerItem(null) }
}
