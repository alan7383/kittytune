package android.provider

import android.net.Uri

/** Folders picked on iOS are plain folders: the shared scanner takes its DocumentFile path when this declines. */
object DocumentsContract {
    const val EXTRA_LOADING = "loading"
    object Document { const val COLUMN_SIZE = "_size"; const val COLUMN_LAST_MODIFIED = "last_modified"; const val COLUMN_DOCUMENT_ID = "document_id"; const val COLUMN_DISPLAY_NAME = "_display_name"; const val COLUMN_MIME_TYPE = "mime_type"; const val MIME_TYPE_DIR = "vnd.android.document/directory" }
    fun getTreeDocumentId(uri: Uri): String = throw IllegalArgumentException("Not a document tree: $uri")
    fun buildChildDocumentsUriUsingTree(tree: Uri, parent: String): Uri = tree
    fun buildDocumentUriUsingTree(tree: Uri, id: String): Uri = tree
    fun deleteDocument(resolver: android.content.ContentResolver, uri: Uri): Boolean = uri.path?.let { java.io.File(it).delete() } == true
}
object OpenableColumns { const val DISPLAY_NAME = "_display_name"; const val SIZE = "_size" }
object MediaStore {
    const val AUTHORITY = "media"
    object MediaColumns { const val DISPLAY_NAME = "_display_name"; const val MIME_TYPE = "mime_type"; const val RELATIVE_PATH = "relative_path"; const val IS_PENDING = "is_pending" }
    object Audio { object Media { const val DISPLAY_NAME = "_display_name"; const val MIME_TYPE = "mime_type"; const val RELATIVE_PATH = "relative_path"; const val IS_PENDING = "is_pending"; const val TITLE = "title"; const val ARTIST = "artist"
        val EXTERNAL_CONTENT_URI: Uri = Uri.parse("content://media/external/audio/media") } }
    object Images { object Media { const val DISPLAY_NAME = "_display_name"; const val MIME_TYPE = "mime_type"; const val RELATIVE_PATH = "relative_path"; const val IS_PENDING = "is_pending"; const val DATA = "_data"
        fun getBitmap(resolver: android.content.ContentResolver, uri: Uri): android.graphics.Bitmap = resolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) } ?: throw java.io.IOException("Not a picture: $uri")
        val EXTERNAL_CONTENT_URI: Uri = Uri.parse("content://media/external/images/media") } }
}
internal fun toPhotos(file: java.io.File) {
    val url = platform.Foundation.NSURL.fileURLWithPath(file.path)
    platform.Photos.PHPhotoLibrary.sharedPhotoLibrary().performChanges({ platform.Photos.PHAssetChangeRequest.creationRequestForAssetFromImageAtFileURL(url) }) { done, error ->
        if (!done) android.util.Log.w("MediaStore", "Not saved to Photos: ${error?.localizedDescription}")
        file.delete()
    }
}
