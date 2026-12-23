package android.content

import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue

abstract class BroadcastReceiver { internal val tokens = ArrayList<Any>(); abstract fun onReceive(context: Context, intent: Intent) }
class IntentFilter(vararg actions: String) {
    internal val actions = actions.toMutableList()
    fun addAction(action: String) { actions += action }
}
/** The Android broadcasts that have a counterpart here; any other is simply never sent. */
private fun names(action: String) = when (action) {
    "android.media.VOLUME_CHANGED_ACTION" -> listOf("SystemVolumeDidChange", "AVSystemController_SystemVolumeDidChangeNotification")
    else -> emptyList()
}
internal fun Context.listen(receiver: BroadcastReceiver?, filter: IntentFilter, flags: Int = 0): Intent? {
    for (action in filter.actions) for (name in names(action)) receiver?.tokens?.add(NSNotificationCenter.defaultCenter.addObserverForName(name, null, NSOperationQueue.mainQueue) { receiver.onReceive(this, Intent(action)) } as Any)
    return null
}
internal fun forget(receiver: BroadcastReceiver) { receiver.tokens.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) }; receiver.tokens.clear() }
