package it.ervisio.files.vfs.archive

import it.ervisio.files.vfs.FileProvider
import it.ervisio.files.vfs.VfsError
import it.ervisio.files.vfs.VfsException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.util.Date
import kotlin.coroutines.coroutineContext

/** Creates zip (optionally AES-256 encrypted), 7z and tar.gz archives from any provider. */
object ArchiveWriter {

    suspend fun create(
        src: FileProvider, paths: List<String>, dst: FileProvider, archivePath: String,
        format: ArchiveFormat, password: String? = null, tempDir: File,
        onProgress: (String) -> Unit = {},
    ): Int = withContext(Dispatchers.IO) {
        if (!format.canCreate) throw VfsException(VfsError.UNSUPPORTED_ARCHIVE, format.name)
        if (!password.isNullOrEmpty() && !format.supportsPassword) throw VfsException(VfsError.UNSUPPORTED_ARCHIVE, format.name)
        val files = mutableListOf<Pair<String, it.ervisio.files.vfs.VfsEntry>>() // entry name -> source
        suspend fun walk(path: String, name: String) {
            coroutineContext.ensureActive()
            val st = src.stat(path) ?: return
            files += name to st
            if (st.isDirectory) for (c in src.list(path)) walk(c.path, "$name/${c.name}")
        }
        for (p in paths) walk(p, it.ervisio.files.vfs.VPath.name(p))
        when (format) {
            ArchiveFormat.ZIP -> writeZip(src, files, dst, archivePath, password, onProgress)
            ArchiveFormat.TAR_GZ -> writeTarGz(src, files, dst, archivePath, onProgress)
            ArchiveFormat.SEVEN_Z -> write7z(src, files, dst, archivePath, tempDir, onProgress)
            else -> throw VfsException(VfsError.UNSUPPORTED_ARCHIVE, format.name)
        }
        files.count { !it.second.isDirectory }
    }

    private suspend fun writeZip(
        src: FileProvider, files: List<Pair<String, it.ervisio.files.vfs.VfsEntry>>, dst: FileProvider, target: String,
        password: String?, onProgress: (String) -> Unit,
    ) {
        val out = ZipOutputStream(BufferedOutputStream(dst.openWrite(target)), password?.takeIf { it.isNotEmpty() }?.toCharArray())
        out.use { zip ->
            for ((name, e) in files) {
                coroutineContext.ensureActive()
                val params = ZipParameters().apply {
                    fileNameInZip = if (e.isDirectory) "$name/" else name
                    if (e.lastModified > 0) lastModifiedFileTime = e.lastModified
                    if (!password.isNullOrEmpty() && !e.isDirectory) {
                        isEncryptFiles = true
                        encryptionMethod = EncryptionMethod.AES
                        aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                    }
                }
                zip.putNextEntry(params)
                if (!e.isDirectory) {
                    onProgress(name)
                    BufferedInputStream(src.openRead(e.path)).use { it.copyTo(zip) }
                }
                zip.closeEntry()
            }
        }
    }

    private suspend fun writeTarGz(
        src: FileProvider, files: List<Pair<String, it.ervisio.files.vfs.VfsEntry>>, dst: FileProvider, target: String,
        onProgress: (String) -> Unit,
    ) {
        TarArchiveOutputStream(GzipCompressorOutputStream(BufferedOutputStream(dst.openWrite(target)))).use { tar ->
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            tar.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
            for ((name, e) in files) {
                coroutineContext.ensureActive()
                val entry = TarArchiveEntry(if (e.isDirectory) "$name/" else name).apply {
                    if (!e.isDirectory) size = e.size
                    if (e.lastModified > 0) setModTime(e.lastModified)
                }
                tar.putArchiveEntry(entry)
                if (!e.isDirectory) {
                    onProgress(name)
                    BufferedInputStream(src.openRead(e.path)).use { it.copyTo(tar) }
                }
                tar.closeArchiveEntry()
            }
        }
    }

    private suspend fun write7z(
        src: FileProvider, files: List<Pair<String, it.ervisio.files.vfs.VfsEntry>>, dst: FileProvider, target: String,
        tempDir: File, onProgress: (String) -> Unit,
    ) {
        tempDir.mkdirs()
        // 7z needs random access while writing: build it in a temp file, then copy.
        val tmp = File.createTempFile("archive", ".7z", tempDir)
        try {
            SevenZOutputFile(tmp).use { z ->
                for ((name, e) in files) {
                    coroutineContext.ensureActive()
                    val entry = z.createArchiveEntry(tmp, name).apply {
                        isDirectory = e.isDirectory
                        if (e.lastModified > 0) lastModifiedDate = Date(e.lastModified) else setHasLastModifiedDate(false)
                    }
                    z.putArchiveEntry(entry)
                    if (!e.isDirectory) {
                        onProgress(name)
                        BufferedInputStream(src.openRead(e.path)).use { input ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                z.write(buf, 0, n)
                            }
                        }
                    }
                    z.closeArchiveEntry()
                }
            }
            tmp.inputStream().use { input -> dst.openWrite(target).use { input.copyTo(it) } }
        } finally {
            tmp.delete()
        }
    }
}
