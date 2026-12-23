package androidx.media3.common

import android.net.Uri
import java.util.UUID

class MediaMetadata private constructor(val title: CharSequence?, val artist: CharSequence?, val albumTitle: CharSequence?, val artworkUri: Uri?, val artworkData: ByteArray?, val isPlayable: Boolean?, val isBrowsable: Boolean?, val mediaType: Int?, val extras: android.os.Bundle?, val subtitle: CharSequence?, val userRating: Rating?) {
    fun buildUpon() = Builder().also { b -> b.title = title; b.artist = artist; b.album = albumTitle; b.art = artworkUri; b.data = artworkData; b.playable = isPlayable; b.browsable = isBrowsable; b.type = mediaType; b.extras = extras; b.subtitle = subtitle; b.rating = userRating }
    class Builder {
        internal var title: CharSequence? = null; internal var artist: CharSequence? = null; internal var album: CharSequence? = null; internal var art: Uri? = null; internal var data: ByteArray? = null
        internal var playable: Boolean? = null; internal var browsable: Boolean? = null; internal var type: Int? = null; internal var extras: android.os.Bundle? = null; internal var subtitle: CharSequence? = null; internal var rating: Rating? = null
        fun setTitle(v: CharSequence?) = apply { title = v }
        fun setDisplayTitle(v: CharSequence?) = this
        fun setSubtitle(v: CharSequence?) = apply { subtitle = v }
        fun setArtist(v: CharSequence?) = apply { artist = v }
        fun setAlbumTitle(v: CharSequence?) = apply { album = v }
        fun setArtworkUri(v: Uri?) = apply { art = v }
        fun setArtworkData(v: ByteArray?, type: Int?) = apply { data = v }
        fun setIsPlayable(v: Boolean?) = apply { playable = v }
        fun setIsBrowsable(v: Boolean?) = apply { browsable = v }
        fun setMediaType(v: Int?) = apply { type = v }
        fun setUserRating(v: Rating?) = apply { rating = v }
        fun setExtras(v: android.os.Bundle?) = apply { extras = v }
        fun setDurationMs(v: Long?) = this
        fun build() = MediaMetadata(title, artist, album, art, data, playable, browsable, type, extras, subtitle, rating)
    }
    companion object {
        val EMPTY = Builder().build()
        const val MEDIA_TYPE_MUSIC = 1; const val MEDIA_TYPE_PLAYLIST = 13; const val MEDIA_TYPE_FOLDER_MIXED = 20; const val MEDIA_TYPE_FOLDER_PLAYLISTS = 23; const val PICTURE_TYPE_FRONT_COVER = 3
    }
}
abstract class Rating
class HeartRating(val isHeart: Boolean = false) : Rating()

class MediaItem private constructor(val mediaId: String, val localConfiguration: LocalConfiguration?, val mediaMetadata: MediaMetadata, val clippingConfiguration: ClippingConfiguration) {
    class LocalConfiguration(val uri: Uri, val mimeType: String?, val drmConfiguration: DrmConfiguration?, val tag: Any?, val customCacheKey: String?)
    class DrmConfiguration private constructor(val scheme: UUID, val licenseUri: Uri?, val keySetId: ByteArray?, val multiSession: Boolean) {
        class Builder(private val scheme: UUID) {
            private var license: Uri? = null; private var keySetId: ByteArray? = null; private var multi = false
            fun setLicenseUri(v: String?) = apply { license = v?.let(Uri::parse) }
            fun setKeySetId(v: ByteArray?) = apply { keySetId = v }
            fun setMultiSession(v: Boolean) = apply { multi = v }
            fun setForceDefaultLicenseUri(v: Boolean) = this
            fun build() = DrmConfiguration(scheme, license, keySetId, multi)
        }
    }
    class ClippingConfiguration private constructor(val startPositionMs: Long, val endPositionMs: Long) {
        class Builder { private var start = 0L; private var end = Long.MIN_VALUE
            fun setStartPositionMs(v: Long) = apply { start = v }
            fun setEndPositionMs(v: Long) = apply { end = v }
            fun build() = ClippingConfiguration(start, end) }
        companion object { val UNSET = Builder().build() }
    }
    /** What a controller in another process asked for; there is none here. */
    val requestMetadata: RequestMetadata get() = RequestMetadata(null)
    class RequestMetadata(val mediaUri: Uri?)
    fun buildUpon() = Builder().also { b -> b.id = mediaId; b.metadata = mediaMetadata; b.clip = clippingConfiguration
        localConfiguration?.let { c -> b.uri = c.uri; b.mime = c.mimeType; b.drm = c.drmConfiguration; b.tag = c.tag; b.key = c.customCacheKey } }
    override fun equals(other: Any?) = this === other || other is MediaItem && other.mediaId == mediaId && other.localConfiguration?.uri?.toString() == localConfiguration?.uri?.toString()
    override fun hashCode() = mediaId.hashCode()

    class Builder {
        internal var id = ""; internal var uri: Uri? = null; internal var mime: String? = null; internal var drm: DrmConfiguration? = null; internal var tag: Any? = null; internal var key: String? = null
        internal var metadata = MediaMetadata.EMPTY; internal var clip = ClippingConfiguration.UNSET
        fun setMediaId(v: String) = apply { id = v }
        fun setUri(v: Uri?) = apply { uri = v }
        fun setUri(v: String?) = apply { uri = v?.let(Uri::parse) }
        fun setMimeType(v: String?) = apply { mime = v }
        fun setDrmConfiguration(v: DrmConfiguration?) = apply { drm = v }
        fun setTag(v: Any?) = apply { tag = v }
        fun setCustomCacheKey(v: String?) = apply { key = v }
        fun setMediaMetadata(v: MediaMetadata) = apply { metadata = v }
        fun setClippingConfiguration(v: ClippingConfiguration) = apply { clip = v }
        fun build() = MediaItem(id, uri?.let { LocalConfiguration(it, mime, drm, tag, key) }, metadata, clip)
    }
    companion object {
        val EMPTY = Builder().build()
        fun fromUri(uri: String) = Builder().setUri(uri).build()
        fun fromUri(uri: Uri) = Builder().setUri(uri).build()
    }
}
