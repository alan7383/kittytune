package coil

import android.content.Context
import coil.request.ImageRequest
import coil.request.ImageResult

class ImageLoader internal constructor() {
    private val now get() = coil3.SingletonImageLoader.get(coil3.PlatformContext.INSTANCE)
    suspend fun execute(request: ImageRequest): ImageResult = coil.request.load(request)
    fun enqueue(request: ImageRequest) { now.enqueue(request.now) }
    val memoryCache get() = now.memoryCache
    val diskCache get() = now.diskCache
}
private val shared = ImageLoader()
object Coil { fun imageLoader(context: Context) = shared }
val Context.imageLoader: ImageLoader get() = shared
