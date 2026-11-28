package it.ervisio.files.vfs.archive

import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsError
import it.ervisio.files.vfs.VfsException
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream

enum class ArchiveFormat(val extensions: List<String>, val canCreate: Boolean, val supportsPassword: Boolean) {
    ZIP(listOf("zip", "jar", "cbz"), true, true),
    SEVEN_Z(listOf("7z", "cb7"), true, false),
    RAR(listOf("rar", "cbr"), false, false),
    TAR(listOf("tar"), false, false),
    TAR_GZ(listOf("tar.gz", "tgz"), true, false),
    TAR_BZ2(listOf("tar.bz2", "tbz2", "tbz"), false, false),
    TAR_XZ(listOf("tar.xz", "txz"), false, false),
    GZ(listOf("gz"), false, false),
    BZ2(listOf("bz2"), false, false),
    XZ(listOf("xz"), false, false);

    /** Main file extension used when creating an archive. */
    val primaryExtension get() = extensions.first()

    companion object {
        /** Detects the format from a file name (longest matching extension wins). */
        fun detect(name: String): ArchiveFormat? {
            val lower = name.lowercase()
            return entries.flatMap { f -> f.extensions.map { it to f } }
                .sortedByDescending { it.first.length }
                .firstOrNull { (ext, _) -> lower.endsWith(".$ext") }?.second
        }

        fun isArchive(name: String) = detect(name) != null
    }
}

/** One entry inside an archive. Paths are normalized ("/dir/file"). */
data class ArchiveItem(val path: String, val isDirectory: Boolean, val size: Long, val lastModified: Long)

/** Read access to an archive stored in a local file. */
interface ArchiveReader : Closeable {
    fun items(): List<ArchiveItem>
    fun open(path: String): InputStream
}

object ArchiveReaders {
    /** Opens [file]; throws [VfsException] with PASSWORD_REQUIRED / WRONG_PASSWORD when relevant. */
    fun open(file: File, format: ArchiveFormat, password: String?, rarFactory: ((File, String?) -> ArchiveReader)? = null): ArchiveReader =
        when (format) {
            ArchiveFormat.ZIP -> ZipReader(file, password)
            ArchiveFormat.SEVEN_Z -> SevenZReader(file, password)
            ArchiveFormat.TAR -> TarReader(file) { it }
            ArchiveFormat.TAR_GZ -> TarReader(file) { GzipCompressorInputStream(it, true) }
            ArchiveFormat.TAR_BZ2 -> TarReader(file) { BZip2CompressorInputStream(it, true) }
            ArchiveFormat.TAR_XZ -> TarReader(file) { XZCompressorInputStream(it, true) }
            ArchiveFormat.GZ -> SingleReader(file, ".gz") { GzipCompressorInputStream(it, true) }
            ArchiveFormat.BZ2 -> SingleReader(file, ".bz2") { BZip2CompressorInputStream(it, true) }
            ArchiveFormat.XZ -> SingleReader(file, ".xz") { XZCompressorInputStream(it, true) }
            ArchiveFormat.RAR -> rarFactory?.invoke(file, password)
                ?: throw VfsException(VfsError.UNSUPPORTED_ARCHIVE, "rar")
        }

    internal fun norm(name: String) = VPath.normalize(name)
}

private class ZipReader(file: File, password: String?) : ArchiveReader {
    private val zip = ZipFile(file).apply {
        if (!isValidZipFile) throw VfsException(VfsError.UNSUPPORTED_ARCHIVE, file.name)
        if (isEncrypted) {
            if (password.isNullOrEmpty()) throw VfsException(VfsError.PASSWORD_REQUIRED)
            setPassword(password.toCharArray())
        }
    }
    private val headers by lazy { zip.fileHeaders }

    override fun items() = headers.map {
        ArchiveItem(ArchiveReaders.norm(it.fileName), it.isDirectory, it.uncompressedSize, it.lastModifiedTimeEpoch)
    }

    override fun open(path: String): InputStream {
        val h = headers.firstOrNull { ArchiveReaders.norm(it.fileName) == path && !it.isDirectory }
            ?: throw VfsException(VfsError.NOT_FOUND, path)
        return try {
            val stream = zip.getInputStream(h)
            object : FilterInputStream(stream) {
                override fun read(b: ByteArray, off: Int, len: Int): Int = try {
                    super.read(b, off, len)
                } catch (e: ZipException) {
                    throw mapZip(e)
                }
            }
        } catch (e: ZipException) {
            throw mapZip(e)
        }
    }

    private fun mapZip(e: ZipException) = when (e.type) {
        ZipException.Type.WRONG_PASSWORD, ZipException.Type.CHECKSUM_MISMATCH -> VfsException(VfsError.WRONG_PASSWORD, null, e)
        else -> VfsException(VfsError.GENERIC, e.message, e)
    }

    override fun close() = zip.close()
}

private class SevenZReader(file: File, password: String?) : ArchiveReader {
    private val sevenZ: SevenZFile = try {
        SevenZFile.builder().setFile(file).apply { if (!password.isNullOrEmpty()) setPassword(password.toCharArray()) }.get()
    } catch (e: PasswordRequiredException) {
        throw VfsException(VfsError.PASSWORD_REQUIRED, null, e)
    } catch (e: java.io.IOException) {
        throw VfsException(if (password != null) VfsError.WRONG_PASSWORD else VfsError.UNSUPPORTED_ARCHIVE, e.message, e)
    }
    private val entries = sevenZ.entries.toList()

    override fun items() = entries.map {
        ArchiveItem(ArchiveReaders.norm(it.name), it.isDirectory, it.size, if (it.hasLastModifiedDate) it.lastModifiedDate.time else 0)
    }

    override fun open(path: String): InputStream {
        val e = entries.firstOrNull { ArchiveReaders.norm(it.name) == path && !it.isDirectory }
            ?: throw VfsException(VfsError.NOT_FOUND, path)
        return try {
            sevenZ.getInputStream(e)
        } catch (ex: PasswordRequiredException) {
            throw VfsException(VfsError.PASSWORD_REQUIRED, null, ex)
        }
    }

    override fun close() = sevenZ.close()
}

/** Sequential tar (optionally compressed): items are read once, entries re-scanned to open. */
private class TarReader(private val file: File, private val wrap: (InputStream) -> InputStream) : ArchiveReader {
    private fun stream(): TarArchiveInputStream =
        TarArchiveInputStream(wrap(BufferedInputStream(FileInputStream(file))))

    private val cached: List<ArchiveItem> by lazy {
        try {
            stream().use { tar ->
                generateSequence { tar.nextEntry }.map {
                    ArchiveItem(ArchiveReaders.norm(it.name), it.isDirectory, it.size, it.modTime.time)
                }.toList()
            }
        } catch (e: java.io.IOException) {
            throw VfsException(VfsError.UNSUPPORTED_ARCHIVE, e.message, e)
        }
    }

    override fun items() = cached

    override fun open(path: String): InputStream {
        val tar = stream()
        while (true) {
            val e = tar.nextEntry ?: break
            if (!e.isDirectory && ArchiveReaders.norm(e.name) == path) return tar
        }
        tar.close()
        throw VfsException(VfsError.NOT_FOUND, path)
    }

    override fun close() {}
}

/** A single compressed file (.gz, .bz2, .xz) seen as an archive with one entry. */
private class SingleReader(private val file: File, suffix: String, private val wrap: (InputStream) -> InputStream) : ArchiveReader {
    private val name = file.name.removeSuffix(suffix).removeSuffix(suffix.uppercase()).ifEmpty { "file" }
    override fun items() = listOf(ArchiveItem("/$name", false, 0, file.lastModified()))
    override fun open(path: String): InputStream {
        if (path != "/$name") throw VfsException(VfsError.NOT_FOUND, path)
        return try {
            wrap(BufferedInputStream(FileInputStream(file)))
        } catch (e: java.io.IOException) {
            throw VfsException(VfsError.UNSUPPORTED_ARCHIVE, e.message, e)
        }
    }
    override fun close() {}
}
