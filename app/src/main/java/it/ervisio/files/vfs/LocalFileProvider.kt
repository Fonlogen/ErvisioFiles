package it.ervisio.files.vfs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Local file system. Paths are absolute device paths, e.g. "/storage/emulated/0/Download".
 */
class LocalFileProvider(
    override val id: String = ID,
    override val displayName: String = "Internal storage",
    override val rootPath: String,
) : FileProvider {
    override val isRemote = false

    override fun localFile(path: String): File = File(VPath.normalize(path))

    private fun File.toEntry(): VfsEntry = VfsEntry(
        name = name,
        path = VPath.normalize(absolutePath),
        isDirectory = isDirectory,
        size = if (isDirectory) 0 else length(),
        lastModified = lastModified(),
        isHidden = isHidden || name.startsWith("."),
    )

    override suspend fun list(path: String): List<VfsEntry> = withContext(Dispatchers.IO) {
        val dir = localFile(path)
        if (!dir.isDirectory) throw VfsException(VfsError.NOT_FOUND, path)
        val files = dir.listFiles() ?: throw VfsException(VfsError.PERMISSION_DENIED, path)
        files.map { it.toEntry() }
    }

    override suspend fun stat(path: String): VfsEntry? = withContext(Dispatchers.IO) {
        val f = localFile(path)
        if (f.exists()) f.toEntry() else null
    }

    override suspend fun openRead(path: String): InputStream = withContext(Dispatchers.IO) {
        FileInputStream(localFile(path))
    }

    override suspend fun openWrite(path: String): OutputStream = withContext(Dispatchers.IO) {
        val f = localFile(path)
        f.parentFile?.mkdirs()
        FileOutputStream(f)
    }

    override suspend fun mkdir(path: String) = withContext(Dispatchers.IO) {
        val f = localFile(path)
        if (f.exists()) throw VfsException(VfsError.ALREADY_EXISTS, f.name)
        if (!f.mkdirs()) throw VfsException(VfsError.PERMISSION_DENIED, f.name)
    }

    override suspend fun delete(path: String) = withContext(Dispatchers.IO) {
        val f = localFile(path)
        if (!f.exists()) return@withContext
        if (!f.deleteRecursively()) throw VfsException(VfsError.PERMISSION_DENIED, f.name)
    }

    override suspend fun rename(from: String, to: String) = withContext(Dispatchers.IO) {
        val src = localFile(from)
        val dst = localFile(to)
        if (dst.exists()) throw VfsException(VfsError.ALREADY_EXISTS, dst.name)
        dst.parentFile?.mkdirs()
        if (!src.renameTo(dst)) {
            // Cross-volume move: copy then delete.
            if (src.isDirectory) src.copyRecursively(dst, overwrite = false) else src.copyTo(dst)
            src.deleteRecursively()
        }
    }

    companion object {
        const val ID = "local"
    }
}
