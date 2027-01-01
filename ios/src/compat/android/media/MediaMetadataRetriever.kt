package android.media

import android.content.Context
import android.net.Uri
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFoundation.AVAsset
import platform.AVFoundation.AVMetadataCommonKeyAlbumName
import platform.AVFoundation.AVMetadataCommonKeyArtist
import platform.AVFoundation.AVMetadataCommonKeyArtwork
import platform.AVFoundation.AVMetadataCommonKeyCreationDate
import platform.AVFoundation.AVMetadataCommonKeyCreator
import platform.AVFoundation.AVMetadataCommonKeyTitle
import platform.AVFoundation.AVMetadataCommonKeyType
import platform.AVFoundation.AVMetadataItem
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.commonKey
import platform.AVFoundation.commonMetadata
import platform.AVFoundation.dataValue
import platform.AVFoundation.duration
import platform.AVFoundation.stringValue
import platform.CoreMedia.CMTimeGetSeconds
import platform.Foundation.NSURL

/** Tags and length of an audio file, as the system reads them. */
class MediaMetadataRetriever {
    private var asset: AVAsset? = null
    fun setDataSource(path: String) { asset = AVURLAsset(NSURL.fileURLWithPath(path), null) }
    fun setDataSource(context: Context, uri: Uri) = setDataSource(uri.path ?: throw IllegalArgumentException("No file: $uri"))
    private fun item(key: String?) = asset?.commonMetadata?.filterIsInstance<AVMetadataItem>()?.firstOrNull { it.commonKey == key }
    fun extractMetadata(key: Int): String? = when (key) {
        METADATA_KEY_TITLE -> item(AVMetadataCommonKeyTitle)?.stringValue
        METADATA_KEY_ARTIST -> item(AVMetadataCommonKeyArtist)?.stringValue
        METADATA_KEY_DURATION -> asset?.let { CMTimeGetSeconds(it.duration) }?.takeIf { it.isFinite() && it > 0 }?.let { (it * 1000).toLong().toString() }
        METADATA_KEY_ALBUM -> item(AVMetadataCommonKeyAlbumName)?.stringValue
        METADATA_KEY_GENRE -> item(AVMetadataCommonKeyType)?.stringValue
        METADATA_KEY_COMPOSER -> item(AVMetadataCommonKeyCreator)?.stringValue
        METADATA_KEY_YEAR -> item(AVMetadataCommonKeyCreationDate)?.stringValue?.take(4)
        else -> null
    }
    val embeddedPicture: ByteArray? get() = item(AVMetadataCommonKeyArtwork)?.dataValue?.let { d ->
        ByteArray(d.length.toInt()).also { b -> if (b.isNotEmpty()) b.usePinned { platform.posix.memcpy(it.addressOf(0), d.bytes, d.length) } }
    }
    fun release() { asset = null }
    companion object { const val METADATA_KEY_ALBUM = 1; const val METADATA_KEY_COMPOSER = 4; const val METADATA_KEY_GENRE = 6; const val METADATA_KEY_YEAR = 8; const val METADATA_KEY_ARTIST = 2; const val METADATA_KEY_TITLE = 7; const val METADATA_KEY_DURATION = 9 }
}
