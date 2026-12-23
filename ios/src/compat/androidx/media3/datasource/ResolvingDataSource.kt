package androidx.media3.datasource

/** Asks its resolver what an address stands for just before opening it. */
class ResolvingDataSource(private val upstream: DataSource, private val resolver: Resolver) : BaseDataSource(true) {
    interface Resolver { fun resolveDataSpec(dataSpec: DataSpec): DataSpec }
    override fun open(dataSpec: DataSpec) = upstream.open(resolver.resolveDataSpec(dataSpec))
    override fun read(buffer: ByteArray, offset: Int, length: Int) = upstream.read(buffer, offset, length)
    override fun getUri() = upstream.getUri()
    override fun getResponseHeaders() = upstream.getResponseHeaders()
    override fun close() = upstream.close()
    class Factory(private val upstream: DataSource.Factory, private val resolver: Resolver) : DataSource.Factory { override fun createDataSource() = ResolvingDataSource(upstream.createDataSource(), resolver) }
}
