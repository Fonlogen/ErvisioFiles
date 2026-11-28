package it.ervisio.files.vfs.archive

import it.ervisio.files.vfs.FileProvider
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import it.ervisio.files.vfs.VfsError
import it.ervisio.files.vfs.VfsException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/**
 * Read-only view of an archive as a folder tree. Entries can be opened, copied out (= extracted)
 * and previewed like normal files.
 */
class ArchiveFileProvider(
    override val id: String,
    override val displayName: String,
    private val reader: ArchiveReader,
) : FileProvider {
    override val rootPath = "/"
    override val isRemote = false
    override val readOnly = true

    private val mutex = Mutex()
    private var tree: Map<String, List<VfsEntry>>? = null
    private var all: Map<String, VfsEntry> = emptyMap()

    /** Builds the directory tree, adding folders that only appear implicitly in entry paths. */
    private suspend fun index(): Map<String, List<VfsEntry>> = mutex.withLock {
        tree ?: withContext(Dispatchers.IO) {
            val entries = linkedMapOf<String, VfsEntry>()
            fun addDir(path: String) {
                if (path == "/" || entries[path]?.isDirectory == true) return
                addDir(VPath.parent(path))
                entries[path] = VfsEntry(VPath.name(path), path, true, 0, 0)
            }
            for (item in reader.items()) {
                if (item.path == "/") continue
                if (item.isDirectory) {
                    addDir(item.path)
                    entries[item.path] = entries.getValue(item.path).copy(lastModified = item.lastModified)
                } else {
                    addDir(VPath.parent(item.path))
                    entries[item.path] = VfsEntry(VPath.name(item.path), item.path, false, item.size.coerceAtLeast(0), item.lastModified)
                }
            }
            all = entries
            entries.values.groupBy { VPath.parent(it.path) }.also { tree = it }
        }
    }

    override suspend fun list(path: String): List<VfsEntry> {
        val p = VPath.normalize(path)
        val t = index()
        if (p != "/" && all[p]?.isDirectory != true) throw VfsException(VfsError.NOT_FOUND, p)
        return t[p].orEmpty()
    }

    override suspend fun stat(path: String): VfsEntry? {
        val p = VPath.normalize(path)
        index()
        return if (p == "/") VfsEntry(displayName, "/", true, 0, 0) else all[p]
    }

    override suspend fun openRead(path: String): InputStream = withContext(Dispatchers.IO) {
        index()
        reader.open(VPath.normalize(path))
    }

    private fun readOnly(): Nothing = throw VfsException(VfsError.READ_ONLY)
    override suspend fun openWrite(path: String): OutputStream = readOnly()
    override suspend fun mkdir(path: String) = readOnly()
    override suspend fun delete(path: String) = readOnly()
    override suspend fun rename(from: String, to: String) = readOnly()

    override fun close() = runCatching { reader.close() }.let { }
}
