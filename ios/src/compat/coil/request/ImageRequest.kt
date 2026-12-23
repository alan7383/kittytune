package coil.request

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import coil.size.Precision
import coil.size.Scale
import coil3.PlatformContext
import coil3.request.crossfade
import coil3.toBitmap

enum class CachePolicy { ENABLED, READ_ONLY, WRITE_ONLY, DISABLED;
    internal val now get() = coil3.request.CachePolicy.valueOf(name) }

/** Coil 2's request, carried out by Coil 3. */
class ImageRequest private constructor(internal val now: coil3.request.ImageRequest, val data: Any?) {
    class Builder(context: Context) {
        private val b = coil3.request.ImageRequest.Builder(PlatformContext.INSTANCE)
        private var data: Any? = null
        fun data(v: Any?) = apply { data = v; b.data(plain(v)) }
        fun size(side: Int) = apply { b.size(side) }
        fun size(width: Int, height: Int) = apply { b.size(width, height) }
        fun size(size: coil3.size.Size) = apply { b.size(size) }
        fun scale(v: Scale) = apply { b.scale(if (v == Scale.FIT) coil3.size.Scale.FIT else coil3.size.Scale.FILL) }
        fun precision(v: Precision) = apply { b.precision(coil3.size.Precision.valueOf(v.name)) }
        fun crossfade(v: Boolean) = apply { b.crossfade(v) }
        fun crossfade(ms: Int) = apply { b.crossfade(ms) }
        fun allowHardware(v: Boolean) = this
        fun bitmapConfig(v: Bitmap.Config) = this
        fun memoryCacheKey(v: String?) = apply { b.memoryCacheKey(v) }
        fun diskCacheKey(v: String?) = apply { b.diskCacheKey(v) }
        fun placeholderMemoryCacheKey(v: String?) = apply { b.placeholderMemoryCacheKey(v) }
        fun memoryCachePolicy(v: CachePolicy) = apply { b.memoryCachePolicy(v.now) }
        fun diskCachePolicy(v: CachePolicy) = apply { b.diskCachePolicy(v.now) }
        fun networkCachePolicy(v: CachePolicy) = apply { b.networkCachePolicy(v.now) }
        fun build() = ImageRequest(b.build(), data)
    }
}
internal fun plain(v: Any?): Any? = when (v) { is java.io.File -> v.path; is android.net.Uri -> v.toString(); else -> v }

sealed class ImageResult { abstract val drawable: Drawable? }
class SuccessResult internal constructor(override val drawable: Drawable) : ImageResult()
class ErrorResult internal constructor(val throwable: Throwable) : ImageResult() { override val drawable: Drawable? get() = null }

internal suspend fun load(request: ImageRequest): ImageResult {
    (request.data as? Int)?.let { id -> return android.graphics.BitmapFactory.decodeFile(androidx.compose.ui.res.drawableFile(id).path)?.let { SuccessResult(BitmapDrawable(null, it)) } ?: ErrorResult(IllegalArgumentException("Not a picture: $id")) }
    return when (val r = coil3.SingletonImageLoader.get(PlatformContext.INSTANCE).execute(request.now)) {
        is coil3.request.SuccessResult -> SuccessResult(BitmapDrawable(null, Bitmap(r.image.toBitmap())))
        is coil3.request.ErrorResult -> ErrorResult(r.throwable)
    }
}
