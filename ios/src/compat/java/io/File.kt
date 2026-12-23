package java.io

import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use

typealias IOException = okio.IOException
typealias FileNotFoundException = okio.FileNotFoundException

class File(path: String) : Comparable<File> {
    constructor(parent: File?, child: String) : this(if (parent == null) child else "${parent.path}/$child")
    constructor(parent: String?, child: String) : this(if (parent == null) child else "$parent/$child")

    private val p: Path = path.toPath(normalize = false)
    private val fs get() = FileSystem.SYSTEM
    private val meta get() = fs.metadataOrNull(p)

    val path: String get() = p.toString()
    val absolutePath: String get() = if (p.isAbsolute) path else fs.canonicalize(".".toPath()).resolve(p).toString()
    val name: String get() = p.name
    val nameWithoutExtension: String get() = name.substringBeforeLast('.')
    val extension: String get() = name.substringAfterLast('.', "")
    val parentFile: File? get() = p.parent?.let { File(it.toString()) }
    val parent: String? get() = p.parent?.toString()
    val isDirectory: Boolean get() = meta?.isDirectory == true
    val isFile: Boolean get() = meta?.isRegularFile == true
    fun exists() = fs.exists(p)
    fun canRead() = exists()
    fun length(): Long = meta?.size ?: 0L
    fun lastModified(): Long = meta?.lastModifiedAtMillis ?: 0L
    fun mkdirs(): Boolean = !exists() && runCatching { fs.createDirectories(p) }.isSuccess
    fun mkdir(): Boolean = !exists() && runCatching { fs.createDirectory(p) }.isSuccess
    fun delete(): Boolean = exists() && runCatching { fs.delete(p) }.isSuccess
    fun deleteRecursively(): Boolean = runCatching { fs.deleteRecursively(p) }.isSuccess
    fun renameTo(dest: File): Boolean = runCatching { fs.atomicMove(p, dest.p) }.isSuccess
    fun createNewFile(): Boolean = !exists() && runCatching { fs.write(p, mustCreate = true) {} }.isSuccess
    fun listFiles(): Array<File>? = fs.listOrNull(p)?.map { File(it.toString()) }?.toTypedArray()
    fun listFiles(accept: (File) -> Boolean): Array<File>? = listFiles()?.filter(accept)?.toTypedArray()
    fun list(): Array<String>? = fs.listOrNull(p)?.map { it.name }?.toTypedArray()
    fun resolve(child: String) = File(this, child)

    fun readBytes(): ByteArray = fs.read(p) { readByteArray() }
    fun readText(): String = fs.read(p) { readUtf8() }
    fun readLines(): List<String> = readText().lines().let { if (it.last().isEmpty()) it.dropLast(1) else it }
    fun writeBytes(bytes: ByteArray) { fs.write(p) { write(bytes) } }
    fun writeText(text: String) { fs.write(p) { writeUtf8(text) } }
    fun appendText(text: String) { fs.appendingSink(p).buffer().use { it.writeUtf8(text) } }
    fun copyTo(target: File, overwrite: Boolean = false): File {
        if (!overwrite && target.exists()) throw IOException("${target.path} already exists")
        target.parentFile?.mkdirs()
        fs.copy(p, target.p)
        return target
    }

    override fun compareTo(other: File) = path.compareTo(other.path)
    override fun equals(other: Any?) = other is File && other.path == path
    override fun hashCode() = path.hashCode()
    override fun toString() = path

    companion object { const val separator = "/" }
}
