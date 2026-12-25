import android.content.Context
import android.net.Uri
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.json.JSONObject

/** The compat layer must answer what Android answers. Expected values are the JVM's. */
class CompatTest {
    /** Objects that shared a lock made the screen wait for work it had nothing to do with. */
    @Test
    fun locksEachObjectOnItsOwn() {
        val held = Any(); val taken = java.util.concurrent.CountDownLatch(1)
        synchronized(held) {
            Thread({ repeat(500) { synchronized(Any()) { } }; taken.countDown() }).start()
            assertTrue(taken.await(10, TimeUnit.SECONDS), "Another object's lock was not free")
        }
        var count = 0; val done = java.util.concurrent.CountDownLatch(4)
        repeat(4) { Thread({ repeat(5_000) { synchronized(held) { synchronized(held) { count++ } } }; done.countDown() }).start() }
        assertTrue(done.await(20, TimeUnit.SECONDS)); assertEquals(20_000, count)
    }

    @Test
    fun readsBuffersInBothOrders() {
        val b = java.nio.ByteBuffer.allocate(19); b.put(9)
        b.putShort(-2); b.putInt(0x01020304); b.putLong(0x1122334455667788); b.putFloat(1.5f)
        assertContentEquals(byteArrayOf(9, -1, -2, 1, 2, 3, 4, 0x11, 0x22), b.array().copyOf(9))
        b.flip(); b.get()
        assertEquals(listOf<Number>(-2, 0x01020304, 0x1122334455667788, 1.5f), listOf<Number>(b.getShort().toInt(), b.getInt(), b.getLong(), b.getFloat()))
        val part = java.nio.ByteBuffer.wrap(byteArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8)).also { it.position(1) }.slice().order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(listOf<Number>(0x0201, 0x04030201, 0x0807060504030201), listOf<Number>(part.getShort(0).toInt(), part.getInt(0), part.getLong(0)))
        part.putInt(4, 0x0a0b0c0d); assertContentEquals(byteArrayOf(4, 13, 12, 11, 10), part.array().copyOfRange(4, 9))
        runCatching { part.getInt(5) }.let { assertTrue(it.exceptionOrNull() is IndexOutOfBoundsException) }
    }

    @Test
    fun formatsLikeTheJvm() {
        assertEquals("3:07", "%d:%02d".format(3, 7))
        assertEquals("1.50", String.format(Locale.US, "%.2f", 1.5))
        assertEquals("0.13", String.format(Locale.US, "%.2f", 0.125))
        assertEquals("-05|  a|a  |ff|100%", "%03d|%3s|%-3s|%x|%d%%".format(-5, "a", "a", 255, 100))
        assertEquals("b a", "%2\$s %1\$s".format("a", "b"))
        assertEquals("1,234,567", String.format(Locale.US, "%,d", 1234567))
        assertEquals("ff", "%02x".format((-1).toByte()))
        assertEquals("+3 007 2.5 ABC\n", "%+d %03d %.1f %S%n".format(Locale.US, 3, 7, 2.5, "abc"))
        assertEquals("1.50 1.5", String.format(Locale.US, "%.2f %.1f", 1.5, 1.5))
        assertEquals("50 % é 100%", "50 % é %d%".format(100))
        assertEquals("", "".format())
    }

    @Test
    fun readsAddresses() {
        val uri = Uri.parse("https://api.example.com:8080/a%20b/c?x=1&y=a%26b&x=2#top")
        assertEquals(listOf("https", "api.example.com", "/a b/c", "top"), listOf(uri.scheme, uri.host, uri.path, uri.fragment))
        assertEquals(8080, uri.port)
        assertEquals("a&b", uri.getQueryParameter("y"))
        assertEquals(listOf("1", "2"), uri.getQueryParameters("x"))
        assertEquals("c", uri.lastPathSegment)
        assertEquals("https://e.com/p?q=%C3%A9%20%26#f", Uri.parse("https://e.com/p#f").buildUpon().appendQueryParameter("q", "é &").build().toString())
    }

    @Test
    fun readsAndWritesJson() {
        val json = JSONObject("""{"id":9007199254740993,"n":null,"s":"a\"b","f":1.5,"list":[1,{"k":true}]}""")
        assertEquals(9007199254740993, json.getLong("id"))
        assertTrue(json.isNull("n") && json.has("n"))
        assertEquals("a\"b", json.getString("s"))
        assertEquals("", json.optString("missing"))
        assertTrue(json.getJSONArray("list").getJSONObject(1).getBoolean("k"))
        assertEquals("""{"a":1}""", JSONObject().put("a", 1).put("b", null).toString())
    }

    @Test
    fun keepsPreferences() {
        val prefs = Context.app.getSharedPreferences("compat_test", Context.MODE_PRIVATE)
        prefs.edit().clear().putLong("l", Long.MAX_VALUE).putBoolean("b", false).putString("s", "é").putStringSet("set", setOf("a", "b")).apply()
        assertEquals(Long.MAX_VALUE, prefs.getLong("l", 0))
        assertFalse(prefs.getBoolean("b", true))
        assertEquals("é", prefs.getString("s", null))
        assertEquals(setOf("a", "b"), prefs.getStringSet("set", null))
        var changed: String? = null
        prefs.registerOnSharedPreferenceChangeListener { _, key -> changed = key }
        prefs.edit().remove("s").apply()
        assertEquals("s", changed)
        assertNull(prefs.getString("s", null))
    }

    @Test
    fun handlesFiles() {
        val folder = File(Context.app.cacheDir, "compat test/é").apply { deleteRecursively(); mkdirs() }
        val file = File(folder, "a.txt")
        file.writeText("one\n"); file.appendText("two\n")
        assertEquals(listOf("one", "two"), file.readLines())
        assertEquals(8L, file.length())
        assertContentEquals(arrayOf("a.txt"), folder.list())
        val copy = File(folder, "b.txt")
        assertTrue(file.renameTo(copy) && copy.isFile && !file.exists())
        assertTrue(folder.deleteRecursively() && !folder.exists())
    }

    @Test
    fun mapsAndUnits() {
        val map = ConcurrentHashMap<String, Int>()
        assertNull(map.putIfAbsent("a", 1))
        assertEquals(1, map.putIfAbsent("a", 2))
        map.keys.removeAll { it == "a" }
        assertTrue(map.isEmpty())
        assertEquals(90_000L, TimeUnit.SECONDS.toMillis(90))
        assertEquals(1L, TimeUnit.MILLISECONDS.toMinutes(119_000))
    }
}
