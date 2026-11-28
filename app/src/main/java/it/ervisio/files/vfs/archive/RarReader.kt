package it.ervisio.files.vfs.archive

import it.ervisio.files.vfs.VfsError
import it.ervisio.files.vfs.VfsException
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer

/** RAR 4/5 reader backed by libarchive (native, Android only). */
class RarReader(private val file: File, private val password: String?) : ArchiveReader {

    private fun openArchive(): Long {
        val a = Archive.readNew()
        try {
            Archive.readSupportFilterAll(a)
            Archive.readSupportFormatRar(a)
            Archive.readSupportFormatRar5(a)
            if (!password.isNullOrEmpty()) Archive.readAddPassphrase(a, password.toByteArray())
            Archive.readOpenFileName(a, file.absolutePath.toByteArray(), 64 * 1024)
        } catch (e: ArchiveException) {
            runCatching { Archive.readFree(a) }
            throw VfsException(VfsError.UNSUPPORTED_ARCHIVE, e.message, e)
        }
        return a
    }

    private val cached: List<ArchiveItem> by lazy {
        val a = openArchive()
        val list = mutableListOf<ArchiveItem>()
        try {
            while (true) {
                val e = Archive.readNextHeader(a)
                if (e == 0L) break
                if (ArchiveEntry.isEncrypted(e) && password.isNullOrEmpty()) throw VfsException(VfsError.PASSWORD_REQUIRED)
                val name = ArchiveEntry.pathnameUtf8(e) ?: String(ArchiveEntry.pathname(e) ?: ByteArray(0))
                val isDir = ArchiveEntry.filetype(e) == ArchiveEntry.AE_IFDIR
                list += ArchiveItem(ArchiveReaders.norm(name), isDir, ArchiveEntry.size(e), ArchiveEntry.mtime(e) * 1000)
                Archive.readDataSkip(a)
            }
        } catch (e: ArchiveException) {
            throw mapError(e)
        } finally {
            runCatching { Archive.readFree(a) }
        }
        list
    }

    private fun mapError(e: ArchiveException): VfsException {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("passphrase", true) || msg.contains("password", true) || msg.contains("encrypt", true) ->
                VfsException(if (password.isNullOrEmpty()) VfsError.PASSWORD_REQUIRED else VfsError.WRONG_PASSWORD, null, e)
            else -> VfsException(VfsError.GENERIC, msg, e)
        }
    }

    override fun items() = cached

    override fun open(path: String): InputStream {
        val a = openArchive()
        try {
            while (true) {
                val e = Archive.readNextHeader(a)
                if (e == 0L) break
                val name = ArchiveEntry.pathnameUtf8(e) ?: String(ArchiveEntry.pathname(e) ?: ByteArray(0))
                if (ArchiveReaders.norm(name) == path && ArchiveEntry.filetype(e) != ArchiveEntry.AE_IFDIR) {
                    return LibArchiveStream(a) { mapError(it) }
                }
                Archive.readDataSkip(a)
            }
        } catch (e: ArchiveException) {
            runCatching { Archive.readFree(a) }
            throw mapError(e)
        }
        runCatching { Archive.readFree(a) }
        throw VfsException(VfsError.NOT_FOUND, path)
    }

    override fun close() {}

    private class LibArchiveStream(private val archive: Long, private val map: (ArchiveException) -> VfsException) : InputStream() {
        private val buffer: ByteBuffer = ByteBuffer.allocateDirect(64 * 1024).apply { limit(0) }
        private var eof = false
        private var closed = false

        private fun fill(): Boolean {
            if (eof) return false
            buffer.clear()
            try {
                Archive.readData(archive, buffer)
            } catch (e: ArchiveException) {
                throw map(e)
            }
            buffer.flip()
            if (!buffer.hasRemaining()) { eof = true; return false }
            return true
        }

        override fun read(): Int {
            if (!buffer.hasRemaining() && !fill()) return -1
            return buffer.get().toInt() and 0xff
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (!buffer.hasRemaining() && !fill()) return -1
            val n = minOf(len, buffer.remaining())
            buffer.get(b, off, n)
            return n
        }

        override fun close() {
            if (closed) return
            closed = true
            runCatching { Archive.readFree(archive) }
        }
    }
}
