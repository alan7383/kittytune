package androidx.media3.datasource

import android.net.Uri

/** Media3's contract for where bytes come from; the iOS player reads custom schemes through it. */
interface DataSource {
    fun interface Factory { fun createDataSource(): DataSource }
    fun addTransferListener(transferListener: TransferListener)
    fun open(dataSpec: DataSpec): Long
    fun read(buffer: ByteArray, offset: Int, length: Int): Int
    fun getUri(): Uri?
    fun getResponseHeaders(): Map<String, List<String>> = emptyMap()
    fun close()
}

interface TransferListener

class DataSpec(val uri: Uri, val position: Long = 0, val length: Long = -1, val key: String? = null) {
    fun buildUpon() = Builder().setUri(uri).setPosition(position).setLength(length).setKey(key)
    class Builder {
        private var uri: Uri? = null; private var position = 0L; private var length = -1L; private var key: String? = null
        fun setUri(value: Uri) = apply { uri = value }
        fun setUri(value: String) = apply { uri = Uri.parse(value) }
        fun setPosition(value: Long) = apply { position = value }
        fun setLength(value: Long) = apply { length = value }
        fun setKey(value: String?) = apply { key = value }
        fun build() = DataSpec(uri ?: error("The uri must be set."), position, length, key)
    }
}

abstract class BaseDataSource(isNetwork: Boolean) : DataSource {
    override fun addTransferListener(transferListener: TransferListener) = Unit
    protected fun transferInitializing(dataSpec: DataSpec) = Unit
    protected fun transferStarted(dataSpec: DataSpec) = Unit
    protected fun bytesTransferred(count: Int) = Unit
    protected fun transferEnded() = Unit
}
