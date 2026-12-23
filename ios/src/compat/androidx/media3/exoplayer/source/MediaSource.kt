package androidx.media3.exoplayer.source

import android.content.Context
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.drm.DefaultDrmSessionManagerProvider
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider

open class MediaSource internal constructor(internal val item: androidx.media3.common.MediaItem) { class MediaPeriodId(val periodUid: Any) }

class DefaultMediaSourceFactory(context: Context) {
    constructor(source: DataSource.Factory) : this(Context.app) { data = source }
    internal var data: DataSource.Factory = DefaultDataSource.Factory(context); private set
    internal var drm: DrmSessionManagerProvider = DefaultDrmSessionManagerProvider(); private set
    fun setDataSourceFactory(value: DataSource.Factory) = apply { data = value }
    fun setDrmSessionManagerProvider(value: DrmSessionManagerProvider) = apply { drm = value }
}

class ProgressiveMediaSource private constructor(item: androidx.media3.common.MediaItem) : MediaSource(item) {
    class Factory(source: DataSource.Factory) { fun createMediaSource(item: androidx.media3.common.MediaItem) = ProgressiveMediaSource(item) }
}
/** Pictures from one address and sound from another. */
class MergingMediaSource(adjustPeriodTimeOffsets: Boolean, clipDurations: Boolean, video: MediaSource, sound: MediaSource) :
    MediaSource(video.item.buildUpon().setTag(SoundOf(sound.item.localConfiguration?.uri.toString())).build())
internal class SoundOf(val url: String)
