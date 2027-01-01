package androidx.media3.datasource.cache

import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

interface CacheEvictor { val maxBytes: Long }
class NoOpCacheEvictor : CacheEvictor { override val maxBytes get() = Long.MAX_VALUE }
class LeastRecentlyUsedCacheEvictor(override val maxBytes: Long) : CacheEvictor

class ContentMetadata internal constructor(private val length: Long) {
    companion object { fun getContentLength(of: ContentMetadata): Long = of.length }
}

/** Whole addresses, one file each, with the address beside it. A file only gets its name once complete. */
class SimpleCache(private val directory: File, private val evictor: CacheEvictor, database: StandaloneDatabaseProvider) {
    private val lock = Any()
    private var released = false
    private val index = LinkedHashMap<String, File>()

    init {
        directory.mkdirs()
        val files = directory.listFiles().orEmpty()
        files.filter { it.name.endsWith(PART) }.forEach { it.delete() }
        files.filter { it.name.endsWith(DATA) }.sortedBy { it.lastModified() }.forEach { data ->
            val name = File(directory, data.name.removeSuffix(DATA) + KEY)
            if (name.exists()) index[name.readText()] = data else data.delete()
        }
    }
    private fun check() { if (released) throw IllegalStateException("The cache is released") }

    val keys: Set<String> get() = synchronized(lock) { check(); index.keys.toSet() }
    val cacheSpace: Long get() = synchronized(lock) { index.values.sumOf { it.length() } }
    fun isCached(key: String, position: Long, length: Long): Boolean = synchronized(lock) { check(); index[key]?.let { it.exists() && it.length() >= position + length } == true }
    fun getContentMetadata(key: String) = ContentMetadata(synchronized(lock) { check(); index[key]?.takeIf { it.exists() }?.length() ?: -1L })
    fun removeResource(key: String) = synchronized(lock) { index.remove(key)?.let { it.delete(); File(directory, it.name.removeSuffix(DATA) + KEY).delete() }; Unit }
    fun release() = synchronized(lock) { released = true }

    internal fun file(key: String): File? = synchronized(lock) { check(); index.remove(key)?.takeIf { it.exists() }?.also { index[key] = it } }
    internal fun part(key: String) = File(directory, name(key) + "." + java.util.UUID.randomUUID().toString().take(8) + PART)
    internal fun commit(key: String, part: File) = synchronized(lock) {
        check()
        val name = name(key); val data = File(directory, name + DATA)
        if (data.exists()) data.delete()
        File(directory, name + KEY).writeText(key)
        if (!part.renameTo(data)) throw IOException("Cannot store $key")
        index.remove(key); index[key] = data
        if (evictor.maxBytes != Long.MAX_VALUE) {
            var size = index.values.sumOf { it.length() }
            for (old in index.keys.toList()) { if (size <= evictor.maxBytes || old == key) break; size -= index[old]?.length() ?: 0; removeResource(old) }
        }
    }
    private fun name(key: String) = java.security.MessageDigest.getInstance("SHA-1").digest(key.encodeToByteArray()).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    private companion object { const val DATA = ".data"; const val KEY = ".key"; const val PART = ".part" }
}

class CacheDataSource private constructor(private val cache: SimpleCache, private val upstream: DataSource?, private val writes: Boolean) : BaseDataSource(true) {
    constructor(cache: SimpleCache, upstream: DataSource?) : this(cache, upstream, true)
    private var active: DataSource? = null
    private var kept: Uri? = null
    private var part: File? = null
    private var out: FileOutputStream? = null
    private var key = ""
    private var expected = -1L
    private var written = 0L

    override fun open(dataSpec: DataSpec): Long {
        key = dataSpec.key ?: dataSpec.uri.toString()
        cache.file(key)?.let { file -> kept = dataSpec.uri; return FileDataSource().also { active = it }.open(DataSpec(Uri.fromFile(file), dataSpec.position, dataSpec.length)) }
        val network = upstream ?: throw IOException("Not in the cache: $key")
        active = network
        val length = network.open(dataSpec)
        // Only a read from the first byte to the last can be kept.
        if (writes && dataSpec.position == 0L && dataSpec.length < 0) runCatching { part = cache.part(key).also { out = FileOutputStream(it) } }
        expected = length; written = 0
        return length
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val n = active!!.read(buffer, offset, length)
        val file = out
        if (file != null) try {
            if (n > 0) { file.write(buffer, offset, n); written += n }
            if (n < 0 || written == expected) finish(n < 0 && expected < 0 || written == expected)
        } catch (_: IOException) { finish(false) }
        return n
    }
    private fun finish(complete: Boolean) {
        out?.close(); out = null
        part?.let { file -> if (complete) runCatching { cache.commit(key, file) }.onFailure { file.delete() } else file.delete() }
        part = null
    }
    // The address, not the file behind it: a playlist names its segments relative to that.
    override fun getUri() = kept ?: active?.getUri()
    override fun getResponseHeaders() = active?.getResponseHeaders().orEmpty()
    override fun close() { finish(false); active?.close(); active = null; kept = null }

    class Factory : DataSource.Factory {
        private var cache: SimpleCache? = null
        private var upstream: DataSource.Factory? = null
        private var writes = true
        fun setCache(value: SimpleCache) = apply { cache = value }
        fun setUpstreamDataSourceFactory(value: DataSource.Factory?) = apply { upstream = value }
        fun setCacheWriteDataSinkFactory(value: Nothing?) = apply { writes = false }
        fun setFlags(value: Int) = this
        override fun createDataSource() = CacheDataSource(cache ?: error("No cache"), upstream?.createDataSource(), writes)
    }
    companion object { const val FLAG_BLOCK_ON_CACHE = 1; const val FLAG_IGNORE_CACHE_ON_ERROR = 2 }
}
