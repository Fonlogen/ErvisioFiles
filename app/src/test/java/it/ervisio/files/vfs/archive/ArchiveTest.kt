package it.ervisio.files.vfs.archive

import it.ervisio.files.vfs.LocalFileProvider
import it.ervisio.files.vfs.VfsError
import it.ervisio.files.vfs.VfsException
import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ArchiveTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun sampleTree(): File {
        val src = tmp.newFolder("src")
        File(src, "Foto/2024").mkdirs()
        File(src, "Foto/2024/mare.jpg").writeBytes(ByteArray(70_000) { (it % 251).toByte() })
        File(src, "note.txt").writeText("ciao archivio")
        File(src, "vuota").mkdirs()
        return src
    }

    private suspend fun create(format: ArchiveFormat, password: String? = null): File {
        val src = sampleTree()
        val local = LocalFileProvider(rootPath = tmp.root.absolutePath)
        val out = File(tmp.root, "out." + format.primaryExtension)
        val n = ArchiveWriter.create(local, listOf(File(src, "Foto").path, File(src, "note.txt").path, File(src, "vuota").path), local, out.path, format, password, tmp.newFolder())
        assertEquals(2, n)
        return out
    }

    private suspend fun verify(file: File, format: ArchiveFormat, password: String? = null) {
        val arc = ArchiveFileProvider("arc", file.name, ArchiveReaders.open(file, format, password))
        val root = arc.list("/").map { it.name }.toSet()
        assertEquals(setOf("Foto", "note.txt", "vuota"), root)
        assertTrue(arc.stat("/Foto")!!.isDirectory)
        assertEquals(listOf("2024"), arc.list("/Foto").map { it.name })
        val img = arc.list("/Foto/2024").single()
        assertEquals(70_000L, img.size)
        assertEquals("ciao archivio", arc.openRead("/note.txt").use { String(it.readBytes()) })
        assertTrue(ByteArray(70_000) { (it % 251).toByte() }.contentEquals(arc.openRead("/Foto/2024/mare.jpg").use { it.readBytes() }))
        assertNull(arc.stat("/missing"))
        try { arc.mkdir("/x"); fail("archives are read-only") } catch (e: VfsException) { assertEquals(VfsError.READ_ONLY, e.error) }
        arc.close()
    }

    @Test fun zipRoundTrip() = runBlocking { verify(create(ArchiveFormat.ZIP), ArchiveFormat.ZIP) }
    @Test fun sevenZipRoundTrip() = runBlocking { verify(create(ArchiveFormat.SEVEN_Z), ArchiveFormat.SEVEN_Z) }
    @Test fun tarGzRoundTrip() = runBlocking { verify(create(ArchiveFormat.TAR_GZ), ArchiveFormat.TAR_GZ) }

    @Test fun encryptedZipNeedsTheRightPassword() = runBlocking {
        val zip = create(ArchiveFormat.ZIP, password = "segreto")
        try { ArchiveReaders.open(zip, ArchiveFormat.ZIP, null); fail() } catch (e: VfsException) { assertEquals(VfsError.PASSWORD_REQUIRED, e.error) }
        val wrong = ArchiveFileProvider("a", "z", ArchiveReaders.open(zip, ArchiveFormat.ZIP, "sbagliata"))
        try {
            wrong.openRead("/note.txt").use { it.readBytes() }
            fail("wrong password must fail")
        } catch (e: VfsException) {
            assertEquals(VfsError.WRONG_PASSWORD, e.error)
        }
        verify(zip, ArchiveFormat.ZIP, "segreto")
    }

    @Test fun singleGzipFileIsOneEntry() = runBlocking {
        val gz = File(tmp.root, "report.csv.gz")
        GzipCompressorOutputStream(gz.outputStream()).use { it.write("a,b\n1,2\n".toByteArray()) }
        val arc = ArchiveFileProvider("g", gz.name, ArchiveReaders.open(gz, ArchiveFormat.GZ, null))
        assertEquals(listOf("report.csv"), arc.list("/").map { it.name })
        assertEquals("a,b\n1,2\n", arc.openRead("/report.csv").use { String(it.readBytes()) })
    }

    @Test fun formatDetection() {
        assertEquals(ArchiveFormat.TAR_GZ, ArchiveFormat.detect("backup.tar.gz"))
        assertEquals(ArchiveFormat.TAR_GZ, ArchiveFormat.detect("backup.TGZ"))
        assertEquals(ArchiveFormat.GZ, ArchiveFormat.detect("log.gz"))
        assertEquals(ArchiveFormat.SEVEN_Z, ArchiveFormat.detect("a.7z"))
        assertEquals(ArchiveFormat.RAR, ArchiveFormat.detect("film.rar"))
        assertEquals(ArchiveFormat.ZIP, ArchiveFormat.detect("x.zip"))
        assertNull(ArchiveFormat.detect("x.txt"))
        assertFalse(ArchiveFormat.isArchive("tarball"))
    }

    @Test fun rarWithoutNativeLibraryIsUnsupportedOnJvm() {
        val f = tmp.newFile("x.rar")
        try { ArchiveReaders.open(f, ArchiveFormat.RAR, null); fail() } catch (e: VfsException) { assertEquals(VfsError.UNSUPPORTED_ARCHIVE, e.error) }
    }
}
