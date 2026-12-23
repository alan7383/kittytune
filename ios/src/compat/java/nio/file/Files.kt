package java.nio.file

import java.io.File
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

interface CopyOption
enum class StandardCopyOption : CopyOption { REPLACE_EXISTING, COPY_ATTRIBUTES, ATOMIC_MOVE }
class AtomicMoveNotSupportedException(message: String?) : okio.IOException(message)
class NoSuchFileException(message: String?) : okio.IOException(message)

object Files {
    /** rename(2) replaces the target in one step, whatever the options ask. */
    fun move(from: Path, to: Path, vararg options: CopyOption): Path {
        if (StandardCopyOption.REPLACE_EXISTING !in options && StandardCopyOption.ATOMIC_MOVE !in options && exists(to)) throw okio.IOException("$to already exists")
        FileSystem.SYSTEM.atomicMove(from, to)
        return to
    }
    fun size(path: Path): Long = FileSystem.SYSTEM.metadata(path).size ?: 0
    fun exists(path: Path) = FileSystem.SYSTEM.exists(path)
    fun deleteIfExists(path: Path): Boolean = exists(path).also { if (it) FileSystem.SYSTEM.delete(path) }
}

