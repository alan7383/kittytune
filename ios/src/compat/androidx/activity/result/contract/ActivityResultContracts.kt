package androidx.activity.result.contract

import android.Manifest
import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest

abstract class ActivityResultContract<I, O> { internal abstract fun launch(input: I, done: (O) -> Unit) }

/** What Android asks its own screens for, asked of the iOS ones. A picked file is a copy the app may keep reading. */
object ActivityResultContracts {
    class PickVisualMedia : ActivityResultContract<PickVisualMediaRequest, Uri?>() {
        sealed interface VisualMediaType
        object ImageOnly : VisualMediaType
        object VideoOnly : VisualMediaType
        object ImageAndVideo : VisualMediaType
        class SingleMimeType(val mimeType: String) : VisualMediaType
        override fun launch(input: PickVisualMediaRequest, done: (Uri?) -> Unit) = Pickers.photo(input.mediaType, done)
    }
    /** Only asked for what iOS has no screen for: the answer is always no. */
    class StartActivityForResult : ActivityResultContract<android.content.Intent, androidx.activity.result.ActivityResult>() { override fun launch(input: android.content.Intent, done: (androidx.activity.result.ActivityResult) -> Unit) = done(androidx.activity.result.ActivityResult(android.app.Activity.RESULT_CANCELED, null)) }
    class GetContent : ActivityResultContract<String, Uri?>() { override fun launch(input: String, done: (Uri?) -> Unit) = Pickers.file(listOf(input), done) }
    class GetMultipleContents : ActivityResultContract<String, List<Uri>>() { override fun launch(input: String, done: (List<Uri>) -> Unit) = Pickers.files(listOf(input), done) }
    class OpenDocument : ActivityResultContract<Array<String>, Uri?>() { override fun launch(input: Array<String>, done: (Uri?) -> Unit) = Pickers.file(input.toList(), done) }
    class OpenDocumentTree : ActivityResultContract<Uri?, Uri?>() { override fun launch(input: Uri?, done: (Uri?) -> Unit) = Pickers.folder(done) }
    class CreateDocument(private val mimeType: String) : ActivityResultContract<String, Uri?>() { override fun launch(input: String, done: (Uri?) -> Unit) = Pickers.create(input, done) }
    class TakePicture : ActivityResultContract<Uri, Boolean>() { override fun launch(input: Uri, done: (Boolean) -> Unit) = Pickers.camera(input, done) }
    class RequestPermission : ActivityResultContract<String, Boolean>() { override fun launch(input: String, done: (Boolean) -> Unit) = Manifest.request(input, done) }
    class RequestMultiplePermissions : ActivityResultContract<Array<String>, Map<String, Boolean>>() {
        override fun launch(input: Array<String>, done: (Map<String, Boolean>) -> Unit) = next(input.toList(), emptyMap(), done)
        private fun next(left: List<String>, known: Map<String, Boolean>, done: (Map<String, Boolean>) -> Unit) {
            val name = left.firstOrNull() ?: return done(known)
            Manifest.request(name) { next(left.drop(1), known + (name to it), done) }
        }
    }
}
