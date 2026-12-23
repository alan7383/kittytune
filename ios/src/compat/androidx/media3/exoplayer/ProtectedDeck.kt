@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package androidx.media3.exoplayer

import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.PlaybackKeys
import kotlinx.cinterop.useContents
import platform.AVFoundation.*
import platform.CoreMedia.*
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSURL

/** A FairPlay song. Only the system's player may hear it decrypted, so no effect applies, only volume and speed. */
internal class ProtectedDeck(url: String, factory: DataSource.Factory, manager: DefaultDrmSessionManager, startUs: Long) {
    @kotlin.concurrent.Volatile private var keyError: Exception? = null
    private val keys = PlaybackKeys(manager) { keyError = it }
    private val relayed = if (manager.offlineKey != null) Relay.open(url, factory) else null
    private val item: AVPlayerItem
    private val player: AVPlayer
    private var parameters = PlaybackParameters.DEFAULT
    private var playing = false
    private var wanted = startUs
    private var landed = false
    var ended = false; private set
    private val observer: Any
    init {
        val asset = AVURLAsset(uRL = NSURL(string = relayed?.second ?: url), options = null); keys.open(asset)
        item = AVPlayerItem(asset = asset); player = AVPlayer(playerItem = item)
        observer = NSNotificationCenter.defaultCenter.addObserverForName(AVPlayerItemDidPlayToEndTimeNotification, item, null) { ended = true }
    }
    private fun time(us: Long) = CMTimeMake(us, 1_000_000)
    private fun kotlinx.cinterop.CValue<CMTime>.us(): Long = CMTimeGetSeconds(this).let { if (it.isNaN() || it.isInfinite()) -1 else (it * 1e6).toLong() }

    val ready get() = item.status == AVPlayerItemStatusReadyToPlay && landed && (!playing || player.timeControlStatus != AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate)
    val positionUs get() = if (landed) player.currentTime().us().coerceAtLeast(0) else wanted
    val durationUs get() = item.duration.us()
    val bufferedUs: Long get() = (item.loadedTimeRanges.lastOrNull() as? platform.Foundation.NSValue)?.let { CMTimeRangeGetEnd(it.CMTimeRangeValue).us() } ?: positionUs
    val error: PlaybackException? get() {
        keyError?.let { return PlaybackException(it.message, it, PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED) }
        if (item.status != AVPlayerItemStatusFailed) return null
        val e = item.error; val network = e?.domain == "NSURLErrorDomain"
        return PlaybackException(e?.localizedDescription, java.io.IOException("${e?.domain} ${e?.code}"), if (network) PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED else PlaybackException.ERROR_CODE_DRM_SYSTEM_ERROR)
    }
    /** Called regularly: a seek is only accepted once the item is ready. */
    fun tick() {
        if (landed || item.status != AVPlayerItemStatusReadyToPlay) return
        if (wanted <= 0) landed = true
        else if (!seeking) { seeking = true; val target = wanted; player.seekToTime(time(target), CMTimeMake(0, 1), CMTimeMake(0, 1)) { seeking = false; if (target == wanted) landed = true } }
        apply()
    }
    @kotlin.concurrent.Volatile private var seeking = false
    fun seek(us: Long) { wanted = us; landed = false; ended = false; tick() }
    fun play(on: Boolean) { playing = on; apply() }
    fun tune(value: PlaybackParameters) { parameters = value
        item.audioTimePitchAlgorithm = if (value.pitch != 1f && value.pitch == value.speed) AVAudioTimePitchAlgorithmVarispeed else AVAudioTimePitchAlgorithmSpectral; apply() }
    fun volume(value: Float) { player.volume = value }
    private fun apply() { val rate = if (playing) parameters.speed else 0f; if (player.rate != rate) player.rate = rate }
    fun close() { NSNotificationCenter.defaultCenter.removeObserver(observer); player.pause(); player.replaceCurrentItemWithPlayerItem(null); keys.close(); relayed?.let { Relay.close(it.first) } }
}
