package android.provider

import android.net.Uri

/** Folders picked on iOS are plain folders: the shared scanner takes its DocumentFile path when this declines. */
object DocumentsContract {
    const val EXTRA_LOADING = "loading"
    object Document { const val COLUMN_DOCUMENT_ID = "document_id"; const val COLUMN_DISPLAY_NAME = "_display_name"; const val COLUMN_MIME_TYPE = "mime_type"; const val MIME_TYPE_DIR = "vnd.android.document/directory" }
    fun getTreeDocumentId(uri: Uri): String = throw IllegalArgumentException("Not a document tree: $uri")
    fun buildChildDocumentsUriUsingTree(tree: Uri, parent: String): Uri = tree
    fun buildDocumentUriUsingTree(tree: Uri, id: String): Uri = tree
    fun deleteDocument(resolver: android.content.ContentResolver, uri: Uri): Boolean = uri.path?.let { java.io.File(it).delete() } == true
}
object MediaStore { const val AUTHORITY = "media" }
