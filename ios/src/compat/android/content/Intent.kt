package android.content

import android.net.Uri
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIPasteboard
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

class ActivityNotFoundException(message: String? = null) : RuntimeException(message)

/** Opening a link or sharing something: the two things the shared code asks of other apps. */
class Intent(var action: String? = null, var data: Uri? = null) {
    constructor(context: Context, target: java.lang.Class<*>) : this() { service = target.name }
    constructor(action: String, uri: Uri?, context: Context, target: java.lang.Class<*>) : this(action, uri) { service = target.name }
    internal var service: String? = null
    /** Android grants access to a file this way; here the share sheet reads EXTRA_STREAM. */
    var clipData: ClipData? = null
    val extras = HashMap<String, Any?>()
    var type: String? = null
    var flags = 0
    internal var target: Intent? = null
    fun setData(uri: Uri?) = apply { data = uri }
    fun setType(type: String?) = apply { this.type = type }
    fun setDataAndType(uri: Uri?, type: String?) = apply { data = uri; this.type = type }
    fun putExtra(name: String, value: Any?) = apply { extras[name] = value }
    fun putParcelableArrayListExtra(name: String, value: ArrayList<Uri>) = putExtra(name, value)
    fun addFlags(flags: Int) = apply { this.flags = this.flags or flags }
    fun addCategory(category: String) = this
    fun setPackage(name: String?) = this
    val component: ComponentName? get() = null
    fun getStringExtra(name: String) = extras[name] as? String

    companion object {
        const val ACTION_VIEW = "android.intent.action.VIEW"
        const val ACTION_SEND = "android.intent.action.SEND"
        const val ACTION_SEND_MULTIPLE = "android.intent.action.SEND_MULTIPLE"
        const val ACTION_SENDTO = "android.intent.action.SENDTO"
        const val EXTRA_TEXT = "android.intent.extra.TEXT"
        const val EXTRA_SUBJECT = "android.intent.extra.SUBJECT"
        const val EXTRA_TITLE = "android.intent.extra.TITLE"
        const val EXTRA_STREAM = "android.intent.extra.STREAM"
        const val CATEGORY_BROWSABLE = "android.intent.category.BROWSABLE"
        const val FLAG_ACTIVITY_NEW_TASK = 0x10000000
        const val FLAG_ACTIVITY_CLEAR_TASK = 0x8000
        const val FLAG_ACTIVITY_CLEAR_TOP = 0x04000000
        const val FLAG_ACTIVITY_SINGLE_TOP = 0x20000000
        const val FLAG_GRANT_READ_URI_PERMISSION = 1
        const val FLAG_GRANT_WRITE_URI_PERMISSION = 2
        const val ACTION_MAIN = "android.intent.action.MAIN"
        const val URI_INTENT_SCHEME = 1
        fun makeRestartActivityTask(name: ComponentName?) = Intent().also { it.service = "MainActivity" }
        fun parseUri(uri: String, flags: Int) = Intent(ACTION_VIEW, Uri.parse(if (uri.startsWith("intent:")) uri.substringBefore("#Intent").replaceFirst("intent:", (Regex("scheme=([^;]+)").find(uri)?.groupValues?.get(1) ?: "https") + ":") else uri))
        fun createChooser(target: Intent, title: CharSequence?) = Intent().also { it.target = target }
    }
}

internal fun open(intent: Intent) {
    val i = intent.target ?: intent
    if (i.service?.endsWith("MainActivity") == true) { dispatch_async(dispatch_get_main_queue()) { android.app.Restarts.count.intValue++ }; return }
    if (i.action == Intent.ACTION_SEND || i.action == Intent.ACTION_SEND_MULTIPLE) {
        val items = listOfNotNull(i.extras[Intent.EXTRA_TEXT]) + when (val s = i.extras[Intent.EXTRA_STREAM]) { is List<*> -> s; null -> emptyList(); else -> listOf(s) }
            .filterIsInstance<Uri>().mapNotNull { NSURL.URLWithString(it.toString()) }
        dispatch_async(dispatch_get_main_queue()) { share(items) }
        return
    }
    val url = if (i.action.orEmpty().startsWith("android.settings.")) NSURL.URLWithString(platform.UIKit.UIApplicationOpenSettingsURLString)!! else i.data?.let { NSURL.URLWithString(it.toString()) } ?: throw ActivityNotFoundException("Nothing opens ${i.action}")
    dispatch_async(dispatch_get_main_queue()) { UIApplication.sharedApplication.openURL(url, emptyMap<Any?, Any>(), null) }
}

private fun share(items: List<Any>) {
    var top: UIViewController = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
    while (true) top = top.presentedViewController ?: break
    val sheet = UIActivityViewController(items, null)
    // An iPad refuses to show the sheet without a place to point at.
    sheet.popoverPresentationController?.let { it.sourceView = top.view; it.sourceRect = platform.CoreGraphics.CGRectMake(24.0, 80.0, 1.0, 1.0) }
    top.presentViewController(sheet, true, null)
}

class ClipData private constructor(internal val text: String) {
    class Item internal constructor(val text: CharSequence) { fun coerceToText(context: Context): CharSequence = text }
    fun getItemAt(index: Int) = Item(text)
    companion object { fun newUri(resolver: ContentResolver, label: CharSequence?, uri: Uri) = ClipData(uri.toString()); fun newRawUri(label: CharSequence?, uri: Uri) = ClipData(uri.toString()); fun newPlainText(label: CharSequence?, text: CharSequence?) = ClipData(text.toString()) }
}

class ClipboardManager {
    val primaryClip: ClipData? get() = text?.let { ClipData.newPlainText(null, it) }
    fun setPrimaryClip(clip: ClipData) { UIPasteboard.generalPasteboard.string = clip.text }
    val text: String? get() = UIPasteboard.generalPasteboard.string
}
