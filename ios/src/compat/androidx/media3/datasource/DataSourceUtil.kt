package androidx.media3.datasource

object DataSourceUtil {
    fun readToEnd(source: DataSource): ByteArray {
        val all = okio.Buffer(); val piece = ByteArray(16 * 1024)
        while (true) { val n = source.read(piece, 0, piece.size); if (n < 0) return all.readByteArray(); all.write(piece, 0, n) }
    }
}
