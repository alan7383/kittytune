package android.graphics

import android.content.ContentResolver
import android.net.Uri

class ImageDecoder private constructor() {
    class Source internal constructor(internal val read: () -> ByteArray)
    class ImageInfo internal constructor(val size: android.util.Size)
    class DecodeException(message: String) : okio.IOException(message)
    var allocator = ALLOCATOR_DEFAULT
    var isMutableRequired = false
    private var target: Pair<Int, Int>? = null
    fun setTargetSize(width: Int, height: Int) { target = width to height }
    private var sample = 1
    fun setTargetSampleSize(size: Int) { sample = size }

    companion object {
        const val ALLOCATOR_DEFAULT = 0
        const val ALLOCATOR_SOFTWARE = 1
        fun createSource(resolver: ContentResolver, uri: Uri) = Source { (resolver.openInputStream(uri) ?: throw java.io.FileNotFoundException(uri.toString())).readBytes() }
        fun createSource(file: java.io.File) = Source { file.readBytes() }
        fun decodeBitmap(source: Source) = decodeBitmap(source) { _, _, _ -> }
        fun decodeBitmap(source: Source, header: (ImageDecoder, ImageInfo, Source) -> Unit): Bitmap {
            val data = source.read()
            val full = BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw DecodeException("Not an image")
            val decoder = ImageDecoder()
            header(decoder, ImageInfo(android.util.Size(full.width, full.height)), source)
            val (w, h) = decoder.target ?: (full.width / decoder.sample to full.height / decoder.sample)
            return if (w == full.width && h == full.height) full else Bitmap.createScaledBitmap(full, w.coerceAtLeast(1), h.coerceAtLeast(1), true)
        }
    }
}
