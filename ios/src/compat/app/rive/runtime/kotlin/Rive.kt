@file:OptIn(kotlin.experimental.ExperimentalObjCName::class)

package app.rive.runtime.kotlin

import android.content.Context
import android.view.MotionEvent
import android.view.View
import app.rive.runtime.kotlin.controllers.RiveFileController
import app.rive.runtime.kotlin.core.*
import okhttp3.toNSData
import platform.Foundation.NSData
import platform.UIKit.UIView

/** Rive's own player is a Swift library: the app's Swift side implements this and hands it over at start-up. */
@kotlin.native.ObjCName("RiveHost", exact = true)
interface RiveHost {
    /** [asset] is told the name of each picture in the file and answers whether the app will supply it. */
    fun load(bytes: NSData, asset: (String) -> Boolean): RiveScene?
}
@kotlin.native.ObjCName("RiveScene", exact = true)
interface RiveScene {
    fun view(): UIView
    fun show(artboard: String)
    fun play()
    fun pause()
    fun setImage(name: String, bytes: NSData)
    fun setText(name: String, value: String): Boolean
    fun setString(path: String, value: String): Boolean
    fun setBoolean(path: String, value: Boolean): Boolean
    fun setInput(name: String, value: Boolean): Boolean
    fun hasTrigger(path: String): Boolean
    /** Fires each time the trigger at [path] does, until another artboard is shown. */
    fun onTrigger(path: String, fired: () -> Unit)
    fun listen(event: (String) -> Unit, state: (String) -> Unit)
    /** 0 down, 1 up, 3 cancelled, in points of the view. */
    fun touch(action: Int, x: Double, y: Double)
}
object RiveBridge { var host: RiveHost? = null }

class RiveAnimationView(context: Context) : View(context) {
    private var scene: RiveScene? = null
    override val native: UIView? get() = scene?.view()
    var fit = Fit.CONTAIN
    var alignment = Alignment.CENTER
    var artboardName: String? = null
        set(value) { field = value; if (value != null) scene?.show(value) }
    inner class Controller { val file: File? get() = null; val activeArtboard: Artboard? get() = scene?.let { Artboard(ViewModelInstance(it, "")) } }
    val controller = Controller()
    val stateMachines: List<StateMachineInstance> get() = scene?.let { listOf(StateMachineInstance(it)) }.orEmpty()
    fun setRiveFile(file: File, fit: Fit = Fit.CONTAIN, alignment: Alignment = Alignment.CENTER) {
        scene = file.scene; file.scene.listen({ name -> events.toList().forEach { it.notifyEvent(RiveEvent(name)) } }, { state -> listeners.toList().forEach { it.notifyStateChanged("", state) } })
    }
    fun play() { scene?.play() }
    fun pause() { scene?.pause() }
    fun setTextRunValue(name: String, value: String) { scene?.setText(name, value) }
    fun setBooleanState(machine: String, input: String, value: Boolean) { scene?.setInput(input, value) }
    private val events = LinkedHashSet<RiveFileController.RiveEventListener>()
    private val listeners = LinkedHashSet<RiveFileController.Listener>()
    fun addEventListener(v: RiveFileController.RiveEventListener) { events += v }
    fun removeEventListener(v: RiveFileController.RiveEventListener) { events -= v }
    fun registerListener(v: RiveFileController.Listener) { listeners += v }
    fun unregisterListener(v: RiveFileController.Listener) { listeners -= v }
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val scale = native?.contentScaleFactor ?: return false
        scene?.touch(event.action, event.x / scale, event.y / scale); return true
    }
}
