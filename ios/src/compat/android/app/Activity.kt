package android.app

import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.Window
import platform.UIKit.*

open class Activity : ContextWrapper(android.content.Context.app) {
    companion object { const val RESULT_OK = -1; const val RESULT_CANCELED = 0 }
    val window = Window()
    val isFinishing get() = false
    val isDestroyed get() = false
    fun finish() = Unit
    fun recreate() = Unit
    fun runOnUiThread(task: () -> Unit) = platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue(), task)
    fun shouldShowRequestPermissionRationale(permission: String) = false
    var requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        set(value) {
            field = value
            val scene = UIApplication.sharedApplication.connectedScenes.firstOrNull { it is UIWindowScene } as? UIWindowScene ?: return
            val mask = when (value) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE -> UIInterfaceOrientationMaskLandscape
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT -> UIInterfaceOrientationMaskPortrait
                else -> UIInterfaceOrientationMaskAllButUpsideDown
            }
            scene.requestGeometryUpdateWithPreferences(UIWindowSceneGeometryPreferencesIOS(interfaceOrientations = mask), null)
        }
}
