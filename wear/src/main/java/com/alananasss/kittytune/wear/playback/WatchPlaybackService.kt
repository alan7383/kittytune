package com.alananasss.kittytune.wear.playback

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.ui.WearUnsuitableOutputPlaybackSuppressionResolverListener
import com.alananasss.kittytune.wear.KittyTuneWearApp
import com.alananasss.kittytune.wear.common.WearQueue
import com.alananasss.kittytune.wear.common.WearStream
import com.alananasss.kittytune.wear.presentation.MainActivity
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Plays music on the watch itself, to its own headphones, with the songs the phone points it to. */
@OptIn(UnstableApi::class)
class WatchPlaybackService : MediaSessionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val disk = Executors.newSingleThreadExecutor()
    private val phone by lazy { KittyTuneWearApp.of(this).phone }
    private val streams by lazy { StreamDirectory(phone) }
    private val store by lazy { WatchQueueStore(filesDir) }
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer

    /** The watch's keys and a change of headphones move the volume too: the player must not stay turned down for them. */
    private val volumeMoved = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            player.volume = KittyTuneWearApp.of(context).volume.gain
        }
    }

    override fun onCreate() {
        super.onCreate()
        val mediaSources = object : MediaSource.Factory by DefaultMediaSourceFactory(this) {
            override fun createMediaSource(mediaItem: MediaItem): MediaSource =
                PhoneMediaSource(mediaItem, streams, scope, ::sourceFor)
        }
        player = ExoPlayer.Builder(this, mediaSources)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true
            )
            .setHandleAudioBecomingNoisy(true)
            .setDeviceVolumeControlEnabled(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSuppressPlaybackOnUnsuitableOutput(needsHeadphones)
            .build()
        // Without headphones, the system's own output picker comes up instead of a silent player.
        if (needsHeadphones) player.addListener(WearUnsuitableOutputPlaybackSuppressionResolverListener(this))
        player.addListener(Keeper())
        player.volume = KittyTuneWearApp.of(this).volume.gain
        ContextCompat.registerReceiver(this, volumeMoved, IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction("android.media.STREAM_DEVICES_CHANGED_ACTION")
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        store.read()?.let { player.setMediaItems(it.tracks.map { track -> track.toMediaItem() }, it.index, it.positionMs) }
        session = MediaSession.Builder(this, player)
            .setCallback(Callback())
            .setSessionActivity(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        unregisterReceiver(volumeMoved)
        save()
        disk.shutdown()
        scope.cancel()
        session?.release()
        session = null
        player.release()
        super.onDestroy()
    }

    private fun save() {
        val count = player.mediaItemCount
        val queue = WearQueue(
            List(count) { player.getMediaItemAt(it).toWearTrack() }, player.currentMediaItemIndex, player.currentPosition
        )
        if (count > 0) runCatching { disk.execute { store.write(queue) } }
    }

    // =============================================================================================================
    // Audio
    // =============================================================================================================

    private fun sourceFor(item: MediaItem, stream: WearStream): MediaSource {
        val direct = stream.url
        val address = direct ?: PhoneDataSource.address(stream.relayId).toString()
        val playable = item.buildUpon().setUri(address).setMimeType(stream.mimeType).build()
        val http = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(stream.headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) })
            .setUserAgent(stream.headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value)
            .setAllowCrossProtocolRedirects(true)
        val isPlaylist = stream.mimeType == MimeTypes.APPLICATION_M3U8 || stream.mimeType == MimeTypes.APPLICATION_MPD
        val secondChance = if (isPlaylist || direct == null) null else PhoneDataSource.address(stream.relayId)
        val reader = DataSource.Factory { StreamDataSource(http.createDataSource(), PhoneDataSource(phone), secondChance) }
        val cached = CacheDataSource.Factory()
            .setCache(cache(this))
            .setUpstreamDataSourceFactory(reader)
            .setCacheKeyFactory(if (isPlaylist) PIECE_KEY else CacheKeyFactory { stream.relayId })
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val drm = if (stream.isDrm) {
            DefaultDrmSessionManager.Builder()
                .setUuidAndExoMediaDrmProvider(C.WIDEVINE_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                .setMultiSession(true)
                .build(PhoneDrmCallback(phone, stream.relayId, http))
        } else {
            DrmSessionManager.DRM_UNSUPPORTED
        }
        return when (stream.mimeType) {
            // A manifest names pieces for a limited time: only the pieces themselves are worth keeping.
            MimeTypes.APPLICATION_M3U8 -> HlsMediaSource.Factory { type ->
                if (type == C.DATA_TYPE_MANIFEST) reader.createDataSource() else cached.createDataSource()
            }.setDrmSessionManagerProvider { drm }.setAllowChunklessPreparation(true).createMediaSource(playable)
            MimeTypes.APPLICATION_MPD -> DashMediaSource.Factory(
                androidx.media3.exoplayer.dash.DefaultDashChunkSource.Factory(cached), reader
            ).setDrmSessionManagerProvider { drm }.createMediaSource(playable)
            else -> ProgressiveMediaSource.Factory(cached).createMediaSource(playable)
        }
    }

    // =============================================================================================================
    // Queue
    // =============================================================================================================

    /** Saves the queue as it moves, keeps shuffle fair, and gets past a song that cannot be played. */
    private inner class Keeper : Player.Listener {
        private var failed = 0
        private var retried: String? = null

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = save()

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                failed = 0
                retried = null
            }
            save()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = shuffleFromHere()

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                shuffleFromHere()
                save()
            }
        }

        /** The player's own order puts the current song anywhere, and never plays those that fall before it. */
        private fun shuffleFromHere() {
            val count = player.mediaItemCount
            if (!player.shuffleModeEnabled || count < 2) return
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(currentFirst(count, player.currentMediaItemIndex), System.nanoTime()))
        }

        override fun onPlayerError(error: PlaybackException) {
            val item = player.currentMediaItem ?: return
            val track = item.toWearTrack()
            streams.forget(track.ref)
            if (retried != item.mediaId) {
                // Its address may simply have expired during a long pause.
                retried = item.mediaId
                player.prepare()
            } else if (++failed < MAX_FAILED && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
            }
        }
    }

    private inner class Callback : MediaSession.Callback {
        /** This app, the system's media controls and the headphones; no other app has a say. */
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            if (controller.packageName == packageName || controller.isTrusted) super.onConnect(session, controller)
            else MediaSession.ConnectionResult.reject()

        // The default drops songs without an address, which is all of them.
        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(mediaItems)

        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val queue = store.read() ?: return Futures.immediateFailedFuture(IllegalStateException("Nothing to resume"))
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(queue.tracks.map { it.toMediaItem() }, queue.index, queue.positionMs)
            )
        }
    }

    companion object {
        private const val MAX_FAILED = 3
        private const val CACHE_BYTES = 150L * 1024 * 1024

        /** Signatures change with every visit; the piece they protect does not. */
        private val PIECE_KEY = CacheKeyFactory { spec -> spec.key ?: spec.uri.buildUpon().clearQuery().build().toString() }

        /** An emulator has no headphones to connect. */
        @VisibleForTesting
        var needsHeadphones = true

        private var cache: SimpleCache? = null

        @Synchronized
        private fun cache(context: android.content.Context): SimpleCache = cache ?: SimpleCache(
            File(context.cacheDir, "songs"), LeastRecentlyUsedCacheEvictor(CACHE_BYTES),
            StandaloneDatabaseProvider(context.applicationContext),
        ).also { cache = it }

        /** [count] songs in a random order that starts with [current]. */
        internal fun currentFirst(count: Int, current: Int): IntArray =
            intArrayOf(current) + (0 until count).filter { it != current }.shuffled()
    }
}
