package androidx.activity.result.contract

import android.net.Uri
import android.util.Log
import java.io.File
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSURLBookmarkResolutionWithoutUI
import platform.Foundation.NSUserDefaults
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeAudio
import platform.UniformTypeIdentifiers.UTTypeFolder
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.UniformTypeIdentifiers.UTTypeMovie
import platform.UniformTypeIdentifiers.UTTypeText
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

internal object Pickers {
    /** UIKit only keeps delegates weakly. */
    private var delegate: Any? = null

    private fun show(screen: UIViewController, keep: Any) {
        var top = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
        while (true) top = top.presentedViewController ?: break
        delegate = keep
        top.presentViewController(screen, true, null)
    }
    private fun main(work: () -> Unit) = dispatch_async(dispatch_get_main_queue(), work)

    fun photo(type: ActivityResultContracts.PickVisualMedia.VisualMediaType, done: (Uri?) -> Unit) = main {
        val movies = type === ActivityResultContracts.PickVisualMedia.VideoOnly
        val setup = PHPickerConfiguration()
        setup.selectionLimit = 1
        setup.filter = when {
            movies -> PHPickerFilter.videosFilter
            type === ActivityResultContracts.PickVisualMedia.ImageAndVideo -> null
            else -> PHPickerFilter.imagesFilter
        }
        val answer = object : NSObject(), PHPickerViewControllerDelegateProtocol {
            override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
                picker.dismissViewControllerAnimated(true, null); delegate = null
                val item = (didFinishPicking.firstOrNull() as? PHPickerResult)?.itemProvider ?: return done(null)
                val kind = if (item.hasItemConformingToTypeIdentifier(UTTypeMovie.identifier)) UTTypeMovie else UTTypeImage
                // The file is only there during the call.
                item.loadFileRepresentationForTypeIdentifier(kind.identifier) { url, error ->
                    if (error != null) Log.w("Pickers", "Could not read the photo: ${error.localizedDescription}")
                    val copy = url?.let(::keep)
                    main { done(copy) }
                }
            }
        }
        show(PHPickerViewController(setup).also { it.delegate = answer }, answer)
    }

    private class Documents(private val done: (List<NSURL>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) { delegate = null; done(didPickDocumentsAtURLs.filterIsInstance<NSURL>()) }
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { delegate = null; done(emptyList()) }
    }

    private fun types(mimeTypes: List<String>) = mimeTypes.map { m -> when (m) { "image/*" -> UTTypeImage; "audio/*" -> UTTypeAudio; "video/*" -> UTTypeMovie; "text/*" -> UTTypeText; "*/*" -> UTTypeItem; else -> UTType.typeWithMIMEType(m) ?: UTTypeItem } }.distinct()

    fun file(mimeTypes: List<String>, done: (Uri?) -> Unit) = main {
        val answer = Documents { urls -> done(urls.firstOrNull()?.let(::keep)) }
        show(UIDocumentPickerViewController(forOpeningContentTypes = types(mimeTypes), asCopy = true).also { it.delegate = answer }, answer)
    }

    fun files(mimeTypes: List<String>, done: (List<Uri>) -> Unit) = main {
        val answer = Documents { urls -> done(urls.mapNotNull(::keep)) }
        show(UIDocumentPickerViewController(forOpeningContentTypes = types(mimeTypes), asCopy = true).also { it.delegate = answer; it.allowsMultipleSelection = true }, answer)
    }

    fun folder(done: (Uri?) -> Unit) = main {
        val answer = Documents { urls -> val url = urls.firstOrNull(); url?.let(Folders::remember); done(url?.path?.let { Uri.fromFile(File(it)) }) }
        show(UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeFolder), asCopy = false).also { it.delegate = answer }, answer)
    }

    /** The empty file is placed where the user says, and the app then writes into it. */
    fun create(name: String, done: (Uri?) -> Unit) = main {
        val empty = File(fresh(), name.replace('/', '-')).apply { writeBytes(ByteArray(0)) }
        val answer = Documents { urls -> val url = urls.firstOrNull(); url?.startAccessingSecurityScopedResource(); done(url?.path?.let { Uri.fromFile(File(it)) }) }
        show(UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(empty.path)), asCopy = true).also { it.delegate = answer }, answer)
    }

    fun camera(into: Uri, done: (Boolean) -> Unit) = main {
        val source = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
        if (!UIImagePickerController.isSourceTypeAvailable(source)) return@main done(false)
        val answer = object : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
            override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
                picker.dismissViewControllerAnimated(true, null); delegate = null
                val photo = (didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage)?.let { UIImageJPEGRepresentation(it, 0.92) }
                done(photo != null && NSFileManager.defaultManager.createFileAtPath(into.path.orEmpty(), photo, null))
            }
            override fun imagePickerControllerDidCancel(picker: UIImagePickerController) { picker.dismissViewControllerAnimated(true, null); delegate = null; done(false) }
        }
        show(UIImagePickerController().also { it.sourceType = source; it.delegate = answer }, answer)
    }

    private fun fresh() = File(android.content.Context.app.cacheDir, "picked/${java.util.UUID.randomUUID()}").apply { mkdirs() }
    private fun keep(url: NSURL): Uri? {
        val copy = File(fresh(), url.lastPathComponent ?: "file")
        return if (NSFileManager.defaultManager.copyItemAtPath(url.path ?: return null, copy.path, null)) Uri.fromFile(copy) else null
    }
}

/** Folders outside the app: iOS only opens them again with the bookmark it gave when they were picked. */
object Folders {
    private const val KEY = "picked_folders"
    private fun saved(): Map<Any?, *> = NSUserDefaults.standardUserDefaults.dictionaryForKey(KEY).orEmpty()

    internal fun remember(url: NSURL) {
        url.startAccessingSecurityScopedResource()
        val bookmark = url.bookmarkDataWithOptions(0u, null, null, null) ?: return
        NSUserDefaults.standardUserDefaults.setObject(saved() + (url.path to bookmark), KEY)
    }

    /** Once per start, before anything scans or writes there. */
    fun reopen() = saved().values.forEach { mark ->
        NSURL.URLByResolvingBookmarkData(mark as? NSData ?: return@forEach, NSURLBookmarkResolutionWithoutUI, null, null, null)?.startAccessingSecurityScopedResource()
    }
}
