package androidx.core.content

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import java.io.File
import java.util.concurrent.Executor
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

object ContextCompat {
    const val RECEIVER_NOT_EXPORTED = 4
    const val RECEIVER_EXPORTED = 2
    fun checkSelfPermission(context: Context, permission: String) = if (Manifest.has(permission)) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
    fun getDrawable(context: Context, id: Int) = android.graphics.drawable.drawableOf(id)
    fun getMainExecutor(context: Context) = Executor { dispatch_async(dispatch_get_main_queue(), it) }
    fun registerReceiver(context: Context, receiver: android.content.BroadcastReceiver?, filter: android.content.IntentFilter, flags: Int) = context.registerReceiver(receiver, filter, flags)
}

/** Files are handed to other apps by the share sheet, which reads them itself. */
object FileProvider { fun getUriForFile(context: Context, authority: String, file: File): Uri = Uri.fromFile(file) }
