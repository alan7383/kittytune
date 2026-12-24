import android.content.Context
import com.alananasss.kittytune.data.QueueSnapshotCodec
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.LocalTrack
import com.alananasss.kittytune.data.lyrics.parsers.TTMLParser
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.google.gson.Gson
import com.mpatric.mp3agic.ID3v24Tag
import com.mpatric.mp3agic.Mp3File
import java.io.File
import java.text.BreakIterator
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.AccessOrderMap
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The libraries the shared code leans on, against published vectors or the JVM's own answers. */
class CoreTest {
    private val json = """{"id":9007199254740993,"title":"Été","artwork_url":null,"duration":61000,"user":{"id":7,"username":"ivy"},"user_favorite":true,"unknown":[1,{"a":2}]}"""

    @Test
    fun readsSoundCloudModels() {
        val track = Gson().fromJson(json, Track::class.java)
        assertEquals(9007199254740993, track.id)
        assertEquals(listOf<Any?>("Été", null, 61000L, "ivy", true), listOf(track.title, track.artworkUrl, track.durationMs, track.user?.username, track.isLiked))
        assertEquals(track, Gson().fromJson(Gson().toJson(track), Track::class.java))
        val playlist = Gson().fromJson("""{"id":5,"title":"mix","tracks":[$json,{"id":0}]}""", Playlist::class.java)
        assertEquals(9007199254740993, playlist.tracks?.first()?.id)
    }

    @Test
    fun keepsAQueue() {
        val tracks = List(200) { Gson().fromJson(json, Track::class.java).copy(id = it.toLong(), title = "é$it \uD83D\uDC31") }
        val codec = QueueSnapshotCodec(Gson())
        val text = codec.encode(tracks)
        val type = com.google.gson.reflect.typeToken<List<Track>>()
        assertEquals(tracks, codec.decode<List<Track>>(text, type))
        assertEquals(tracks, codec.decode<List<Track>>(Gson().toJson(tracks), type))
        assertEquals("a\uD800b", codec.decode<List<String>>(codec.encode(listOf("a\uD800b")), com.google.gson.reflect.typeToken<List<String>>())?.first())
    }

    @Test
    fun storesDownloads() = runBlocking {
        val dao = AppDatabase.getDatabase(Context.app).downloadDao()
        val track = LocalTrack(42, "Été", "ivy", "https://e.com/a.jpg", 61000, "/a.m4a", "/a.jpg", downloadedAt = 5)
        dao.insertTrack(track)
        assertTrue(track in dao.fileDownloads())
        dao.updateTrackLoudness(42, -9.5f, 0.98f)
        assertEquals(-9.5f, dao.fileDownloads().first { it.id == 42L }.lufs)
    }

    /** NIST SP 800-38D, test case 4 (AES-128, additional data). */
    @Test
    fun opensAesGcm() {
        val key = "feffe9928665731c6d6a8f9467308308".hex(); val iv = "cafebabefacedbaddecaf888".hex()
        val plain = "d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a721c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b39".hex()
        val sealed = "42831ec2217774244b7221b784d0d49ce3aa212f2c02a4e035c17e2329aca12e21d514b25466931c7d8f6a5aac84aa051ba30b396a0aac973d58e0915bc94fbc3221a5db94fae95ae7121a47".hex()
        fun run(mode: Int, data: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)); updateAAD("feedfacedeadbeeffeedfacedeadbeefabaddad2".hex()); doFinal(data)
        }
        assertContentEquals(sealed, run(Cipher.ENCRYPT_MODE, plain))
        assertContentEquals(plain, run(Cipher.DECRYPT_MODE, sealed))
        assertFailsWith<Exception> { run(Cipher.DECRYPT_MODE, sealed.copyOf().also { it[3] = 0 }) }
    }

    @Test
    fun readsSyllableLyrics() {
        val ttml = """<?xml version="1.0"?><tt xmlns="http://www.w3.org/ns/ttml"><body dur="10s"><div><p begin="1.0" end="3.0"><span begin="1.0" end="1.5">Tom</span> <span begin="1.5" end="3.0">&amp; J&#233;</span></p></div></body></tt>"""
        val line = TTMLParser.parseTTML(ttml).single()
        assertEquals("Tom & Jé", line.text)
        assertEquals(1.0, line.startTime); assertEquals(2, line.words.size)
        assertTrue(TTMLParser.parseDocument("<!DOCTYPE x [<!ENTITY a \"b\">]><tt><body><p begin=\"1\" end=\"2\">&a;</p></body></tt>").isFailure)
    }

    @Test
    fun splitsText() {
        fun cut(it: BreakIterator, text: String): List<String> { it.setText(text); val out = ArrayList<String>(); var a = it.first(); var b = it.next(); while (b != BreakIterator.DONE) { out += text.substring(a, b); a = b; b = it.next() }; return out }
        assertEquals(listOf("e\u0301", "a", "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"), cut(BreakIterator.getCharacterInstance(), "e\u0301a\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"))
        assertEquals("two words", cut(BreakIterator.getLineInstance(), "two words").joinToString(""))
        assertEquals(2, cut(BreakIterator.getLineInstance(), "two words").size)
        assertEquals(listOf(0x61, 0x1F431), "a\uD83D\uDC31".codePoints().toArray().toList())
        assertEquals(Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.of('の'.code)); assertEquals(Character.UnicodeScript.HAN, Character.UnicodeScript.of('漢'.code))
        assertEquals(Character.UnicodeScript.CYRILLIC, Character.UnicodeScript.of('ж'.code)); assertEquals(Character.UnicodeScript.COMMON, Character.UnicodeScript.of('1'.code))
    }

    @Test
    fun writesToTheLog() {
        android.util.Log.w("Test", "100% \uD83D\uDC31 %@ %s", IllegalStateException("why"))
        assertTrue("W/Test: 100% \uD83D\uDC31 %@ %s" in android.util.Log.recentLines().last())
    }

    @Test
    fun knowsHowToMakeScreenModels() {
        val known = androidx.lifecycle.compat.screenModels.keys
        assertTrue(com.alananasss.kittytune.ui.home.HomeViewModel::class in known)
        assertTrue(com.alananasss.kittytune.ui.profile.EditProfileDraftViewModel::class in known)
    }

    @Test
    fun sortsNames() {
        val collator = java.text.Collator.getInstance(java.util.Locale.FRENCH)
        assertEquals(listOf("abricot", "Été", "zoo"), listOf("zoo", "Été", "abricot").sortedWith(collator))
        collator.strength = java.text.Collator.PRIMARY
        assertEquals(0, collator.compare("été", "ETE"))
    }

    @Test
    fun knowsTheCalendar() {
        assertEquals(29, YearMonth.of(2024, 2).lengthOfMonth())
        assertEquals("2026-02-28", LocalDate.of(2026, 1, 31).plusMonths(1).toString())
        assertEquals(YearMonth.of(2026, 12), YearMonth.from(Instant.ofEpochMilli(1_798_000_000_000).atZone(ZoneOffset.UTC)))
    }

    @Test
    fun dropsTheOldest() {
        val map = object : AccessOrderMap<String, Int>(4, 0.75f, true) { override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>) = size > 2 }
        map["a"] = 1; map["b"] = 2; map["a"]; map["c"] = 3
        assertEquals(setOf("a", "c"), map.keys.toSet()); assertNull(map["b"])
    }

    @Test
    fun tagsMp3Files() {
        val file = File.createTempFile("tag", ".mp3").apply { writeBytes(byteArrayOf(-1, -5, 1, 2, 3)) }
        val target = file.path + "2"
        Mp3File(file).apply { id3v2Tag = ID3v24Tag().apply { title = "Été"; lyrics = "la\nla" } }.save(target)
        assertEquals(listOf<String?>("Été", "la\nla", null), Mp3File(target).id3v2Tag.let { listOf(it.title, it.lyrics, it.artist) })
        assertContentEquals(file.readBytes(), File(target).readBytes().takeLast(5).toByteArray())
    }

    @Test
    fun streamsBase64() {
        val data = ByteArray(10_000) { (it * 31).toByte() }; val out = java.io.ByteArrayOutputStream()
        Base64.getEncoder().wrap(out).use { o -> data.toList().chunked(977).forEach { o.write(it.toByteArray()) } }
        assertContentEquals(data, Base64.getDecoder().decode(out.toByteArray()))
    }

    private fun String.hex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
