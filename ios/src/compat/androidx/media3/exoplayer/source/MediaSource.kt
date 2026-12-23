package androidx.media3.exoplayer.source

import android.content.Context
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.drm.DefaultDrmSessionManagerProvider
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider

interface MediaSource { class MediaPeriodId(val periodUid: Any) }

class DefaultMediaSourceFactory(context: Context) {
    internal var data: DataSource.Factory = DefaultDataSource.Factory(context); private set
    internal var drm: DrmSessionManagerProvider = DefaultDrmSessionManagerProvider(); private set
    fun setDataSourceFactory(value: DataSource.Factory) = apply { data = value }
    fun setDrmSessionManagerProvider(value: DrmSessionManagerProvider) = apply { drm = value }
}
