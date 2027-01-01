package compat

import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.IntSize
import com.alananasss.kittytune.ui.modifiers.blurOf
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.StringReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the shared code of 3.4.0 and the calmer drawing lean on. */
class MainMergeTest {
    @Test fun readsNestedJsonPieceByPiece() {
        val r = JsonReader(StringReader("""[{"tag":"v1","assets":[{"n":1},{"n":2}],"skip":{"deep":[1,2]},"last":null},{"tag":"v2"}]"""))
        val tags = ArrayList<String>(); val numbers = ArrayList<Int>()
        r.beginArray()
        while (r.hasNext()) {
            r.beginObject()
            while (r.hasNext()) when (r.nextName()) {
                "tag" -> tags += r.nextString()
                "assets" -> { r.beginArray(); while (r.hasNext()) { r.beginObject(); r.nextName(); numbers += r.nextInt(); r.endObject() }; r.endArray() }
                "last" -> { assertEquals(JsonToken.NULL, r.peek()); r.nextNull() }
                else -> r.skipValue()
            }
            assertEquals(JsonToken.END_OBJECT, r.peek()); r.endObject()
        }
        r.endArray(); assertEquals(JsonToken.END_DOCUMENT, r.peek())
        assertEquals(listOf("v1", "v2"), tags); assertEquals(listOf(1, 2), numbers)
    }

    @Test fun countsMoney() {
        val price = "12.50".toBigDecimalOrNull()!!
        assertEquals(2, price.scale()); assertEquals(1250, price.movePointRight(2).toInt())
        assertTrue(price > 12.toBigDecimal() && price < 13.toBigDecimal())
        assertEquals(700, "7".toBigDecimalOrNull()!!.movePointRight(2).toInt())
        assertNull("1,5".toBigDecimalOrNull()); assertNull("".toBigDecimalOrNull())
    }

    /** Small inside, the right size outside, and no darker at its edges than in its middle. */
    @Test fun blursAPictureOnce() {
        val made = blurOf(IntSize(1200, 2600), 200f) { canvas, _, _, _, _ -> canvas.clear(0xFF4080C0.toInt()) }!!
        assertTrue(made.width in 20..60 && made.height in 50..130, "${made.width} x ${made.height}")
        val pixels = made.toPixelMap()
        for ((x, y) in listOf(0 to 0, made.width - 1 to made.height - 1, made.width / 2 to made.height / 2)) {
            val c = pixels[x, y]; assertTrue(c.blue in 0.72f..0.78f && c.red in 0.22f..0.28f && c.alpha > 0.98f, "$x $y: $c")
        }
    }
}
