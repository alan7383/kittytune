package app.rive.runtime.kotlin.core

import android.content.Context
import app.rive.runtime.kotlin.RiveBridge
import app.rive.runtime.kotlin.RiveScene
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.toNSData

object Rive { fun init(context: Context) = Unit; fun setFallbackFont(bytes: ByteArray) = true }
enum class Fit { CONTAIN, COVER, FILL }
enum class Alignment { CENTER }
interface PlayableInstance
class RiveEvent internal constructor(val name: String) { val properties: Map<String, Any> get() = emptyMap() }

abstract class FileAsset { abstract val name: String }
class RiveRenderImage private constructor(internal val bytes: ByteArray) { companion object { fun fromEncoded(bytes: ByteArray) = RiveRenderImage(bytes) } }
class ImageAsset internal constructor(override val name: String, private val put: (String, ByteArray) -> Unit) : FileAsset() {
    var image: RiveRenderImage? = null
        set(value) { field = value; value?.let { put(name, it.bytes) } }
}
abstract class FileAssetLoader { abstract fun loadContents(asset: FileAsset, inBandBytes: ByteArray): Boolean }

class File(bytes: ByteArray, fileAssetLoader: FileAssetLoader) {
    // A picture may come before the file is done opening.
    private val early = ArrayList<Pair<String, ByteArray>>()
    private var opened: RiveScene? = null
    internal val scene: RiveScene
    init {
        val host = RiveBridge.host ?: error("Rive is not available")
        val made = host.load(bytes.toNSData()) { name -> fileAssetLoader.loadContents(ImageAsset(name) { n, b -> opened?.setImage(n, b.toNSData()) ?: early.add(n to b) }, ByteArray(0)) } ?: error("Not a Rive file")
        opened = made; scene = made
        early.forEach { (name, picture) -> made.setImage(name, picture.toNSData()) }
    }
    fun defaultViewModelForArtboard(artboard: Artboard) = ViewModel(scene)
}
class ViewModel internal constructor(private val scene: RiveScene) { fun createDefaultInstance() = ViewModelInstance(scene, "") }
class Artboard internal constructor(var viewModelInstance: ViewModelInstance?)
class StateMachineInstance internal constructor(private val scene: RiveScene) {
    val name = ""
    /** Unknown names are ignored on this side, so none has to be listed. */
    val inputNames = emptyList<String>()
    var viewModelInstance: ViewModelInstance?
        get() = ViewModelInstance(scene, ""); set(value) = Unit
}
/** A place in the file's data, named by the path that leads to it. */
class ViewModelInstance internal constructor(private val scene: RiveScene, private val at: String) {
    fun getInstanceProperty(name: String) = ViewModelInstance(scene, "$at$name/")
    fun getBooleanProperty(name: String) = Property<Boolean> { if (!scene.setBoolean(at + name, it)) scene.setInput(name, it) }
    fun getStringProperty(name: String) = Property<String> { scene.setString(at + name, it) }
    fun getTriggerProperty(name: String): TriggerProperty { if (!scene.hasTrigger(at + name)) error("No trigger $at$name"); return TriggerProperty(scene, at + name) }
}
class Property<T : Any> internal constructor(private val put: (T) -> Unit) { var value: T
    get() = error("Only written"); set(value) = put(value) }
class TriggerProperty internal constructor(scene: RiveScene, path: String) {
    private val count = MutableStateFlow(0)
    val valueFlow: Flow<Int> get() = count
    init { scene.onTrigger(path) { count.value++ } }
}
