package com.airbnb.lottie.compose

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import com.airbnb.lottie.LottieProperty
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Rect
import org.jetbrains.skia.skottie.Animation

class LottieComposition internal constructor(internal val json: String)
sealed class LottieCompositionSpec { class RawRes(val resId: Int) : LottieCompositionSpec() }
object LottieConstants { const val IterateForever = Int.MAX_VALUE }
class LottieDynamicProperty internal constructor(internal val property: Int, internal val value: Int, internal val keyPath: List<String>)
class LottieDynamicProperties internal constructor(internal val all: List<LottieDynamicProperty>)

@Composable
fun rememberLottieComposition(spec: LottieCompositionSpec): State<LottieComposition?> = produceState<LottieComposition?>(null) {
    value = withContext(Dispatchers.Default) { LottieComposition(android.content.res.Resources.openRawResource((spec as LottieCompositionSpec.RawRes).resId).readBytes().decodeToString()) }
}
@Composable
fun rememberLottieDynamicProperty(property: Int, value: Int, vararg keyPath: String): LottieDynamicProperty = remember(property, value, keyPath.toList()) { LottieDynamicProperty(property, value, keyPath.toList()) }
@Composable
fun rememberLottieDynamicProperties(vararg properties: LottieDynamicProperty): LottieDynamicProperties = remember(properties.toList()) { LottieDynamicProperties(properties.toList()) }

/** Drawn by Skia's own Lottie player; colours are written into the file, for everything under a name. */
@Composable
fun LottieAnimation(composition: LottieComposition?, iterations: Int = 1, dynamicProperties: LottieDynamicProperties? = null, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Fit) {
    val animation by produceState<Animation?>(null, composition, dynamicProperties) {
        value = composition?.let { withContext(Dispatchers.Default) { runCatching { Animation.makeFromString(coloured(it.json, dynamicProperties?.all.orEmpty())) }.onFailure { e -> android.util.Log.w("Lottie", "Not drawn", e) }.getOrNull() } }
    }
    var time by remember { mutableLongStateOf(0L) }
    androidx.compose.runtime.LaunchedEffect(Unit) { val start = withFrameNanos { it }; while (true) withFrameNanos { time = it - start } }
    Canvas(modifier.clipToBounds()) {
        val a = animation ?: return@Canvas; val seconds = time / 1e9f
        a.seekFrameTime(if (iterations == LottieConstants.IterateForever) seconds % a.duration else minOf(seconds, a.duration))
        val from = Size(a.width, a.height); val s = contentScale.computeScaleFactor(from, size); val w = from.width * s.scaleX; val h = from.height * s.scaleY
        drawIntoCanvas { a.render(it.nativeCanvas, Rect.makeXYWH((size.width - w) / 2, (size.height - h) / 2, w, h)) }
    }
}
private fun coloured(json: String, changes: List<LottieDynamicProperty>): String {
    if (changes.isEmpty()) return json
    val root = JsonParser.parseString(json); walk(root, changes, emptyList()); return root.toString()
}
private fun walk(at: JsonElement, changes: List<LottieDynamicProperty>, inside: List<LottieDynamicProperty>) {
    if (at is JsonArray) { at.forEach { walk(it, changes, inside) }; return }
    val o = at as? JsonObject ?: return
    val name = o.get("nm")?.takeIf { it.isJsonPrimitive }?.asString
    val mine = inside + changes.filter { c -> c.keyPath.any { it == name } }
    val kind = o.get("ty")?.takeIf { it.isJsonPrimitive }?.asString
    if (kind == "fl" || kind == "st") mine.forEach { c ->
        fun still(value: JsonElement) = JsonObject().also { it.add("a", JsonPrimitive(0)); it.add("k", value) }
        if (c.property == LottieProperty.COLOR) o.add("c", still(JsonArray().also { a -> listOf(16, 8, 0).forEach { a.add(JsonPrimitive((c.value shr it and 0xff) / 255.0)) }; a.add(JsonPrimitive(1)) }))
        else o.add("o", still(JsonPrimitive(c.value)))
    }
    o.entrySet().toList().forEach { walk(it.value, changes, mine) }
}
