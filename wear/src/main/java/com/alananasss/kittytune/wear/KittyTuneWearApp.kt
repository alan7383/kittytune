package com.alananasss.kittytune.wear

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.AudioManager
import android.net.Uri
import androidx.annotation.VisibleForTesting
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.Fetcher
import com.alananasss.kittytune.wear.common.WearConstants
import com.alananasss.kittytune.wear.data.DataLayerPhoneLink
import com.alananasss.kittytune.wear.data.PhoneLink
import com.alananasss.kittytune.wear.data.PhoneRequests
import com.alananasss.kittytune.wear.library.LibraryRepository
import com.alananasss.kittytune.wear.playback.AudioManagerVolume
import com.alananasss.kittytune.wear.playback.WatchVolume

/** The few things the screens and the playback service share. */
class KittyTuneWearApp : Application(), ImageLoaderFactory {

    /** Replaced by tests that stand in for the phone. */
    @VisibleForTesting
    var linkOverride: PhoneLink? = null

    private val dataLayer by lazy { DataLayerPhoneLink(this) }

    val phoneLink: PhoneLink = object : PhoneLink {
        private val current get() = linkOverride ?: dataLayer
        override suspend fun phone(): String? = current.phone()
        override suspend fun request(path: String, payload: ByteArray, timeoutMs: Long): ByteArray =
            current.request(path, payload, timeoutMs)
    }

    val phone by lazy { PhoneRequests(phoneLink) }
    val library by lazy { LibraryRepository(phone, filesDir) }
    val volume by lazy { WatchVolume(AudioManagerVolume(getSystemService(AudioManager::class.java))) }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components { add(PhoneArtworkFetcher.Factory(phone)) }
        .build()

    companion object {
        fun of(context: Context): KittyTuneWearApp = context.applicationContext as KittyTuneWearApp
    }
}

/** Covers that are files on the phone: Coil asks for them over the same link as everything else. */
private class PhoneArtworkFetcher(
    private val address: String, private val phone: PhoneRequests, private val context: Context,
) : Fetcher {
    override suspend fun fetch(): DrawableResult {
        val bytes = phone.artwork(address)
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)) { "Unreadable cover" }
        return DrawableResult(BitmapDrawable(context.resources, bitmap), isSampled = false, dataSource = DataSource.NETWORK)
    }

    class Factory(private val phone: PhoneRequests) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: coil.request.Options, imageLoader: ImageLoader): Fetcher? =
            if (data.scheme == WearConstants.ARTWORK_SCHEME) PhoneArtworkFetcher(data.toString(), phone, options.context) else null
    }
}
