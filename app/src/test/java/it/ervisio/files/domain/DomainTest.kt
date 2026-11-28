package it.ervisio.files.domain

import it.ervisio.files.data.SortBy
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DomainTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun fileKinds() {
        assertEquals(FileKind.IMAGE, FileTypes.kindOf("a.JPG"))
        assertEquals(FileKind.VIDEO, FileTypes.kindOf("film.mkv"))
        assertEquals(FileKind.PDF, FileTypes.kindOf("doc.pdf"))
        assertEquals(FileKind.APK, FileTypes.kindOf("app.apk"))
        assertEquals(FileKind.FOLDER, FileTypes.kindOf("x.jpg", isDirectory = true))
        assertEquals(FileKind.OTHER, FileTypes.kindOf("noext"))
        assertEquals("image/jpeg", FileTypes.mimeOf("x.jpeg"))
        assertEquals("application/octet-stream", FileTypes.mimeOf("x.unknown"))
    }

    @Test fun formatSizes() {
        java.util.Locale.setDefault(java.util.Locale.ITALY)
        assertEquals("512 B", Format.size(512))
        assertEquals("1 KB", Format.size(1024))
        assertEquals("1,5 MB", Format.size(1536L * 1024))
        assertEquals("2 GB", Format.size(2L * 1024 * 1024 * 1024))
        java.util.Locale.setDefault(java.util.Locale.US)
        assertEquals("1.5 MB", Format.size(1536L * 1024))
    }

    @Test fun sorting() {
        val e = listOf(
            VfsEntry("b.txt", "/b.txt", false, 10, 3),
            VfsEntry("A", "/A", true, 0, 1),
            VfsEntry("c.txt", "/c.txt", false, 5, 2),
        )
        assertEquals(listOf("A", "b.txt", "c.txt"), Sorting.sort(e, SortBy.NAME, true).map { it.name })
        assertEquals(listOf("A", "c.txt", "b.txt"), Sorting.sort(e, SortBy.NAME, false).map { it.name })
        assertEquals(listOf("A", "c.txt", "b.txt"), Sorting.sort(e, SortBy.SIZE, true).map { it.name })
        assertEquals(listOf("b.txt", "c.txt", "A"), Sorting.sort(e, SortBy.DATE, false, foldersFirst = false).map { it.name })
    }

    @Test fun zipSlipStaysInsideDestination() = runBlocking {
        val zip = File(tmp.root, "evil.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("../../escaped.txt")); z.write("x".toByteArray()); z.closeEntry()
        }
        val reader = it.ervisio.files.vfs.archive.ArchiveReaders.open(zip, it.ervisio.files.vfs.archive.ArchiveFormat.ZIP, null)
        val arc = it.ervisio.files.vfs.archive.ArchiveFileProvider("arc", "evil.zip", reader)
        // Paths are normalized: the entry can only land inside the destination folder.
        assertEquals(listOf("/escaped.txt"), arc.list("/").map { it.path })
        assertFalse(File(tmp.root.parentFile, "escaped.txt").exists())
    }

    @Test fun cleanAnalyzerFindsSuggestions() = runBlocking {
        val root = tmp.newFolder("storage")
        val now = System.currentTimeMillis()
        val old = now - 100L * 24 * 3600 * 1000
        File(root, "Download").mkdirs()
        File(root, "Download/old.pdf").apply { writeText("old download"); setLastModified(old) }
        File(root, "Download/new.pdf").writeText("new download")
        File(root, "Pictures/Screenshots").mkdirs()
        File(root, "Pictures/Screenshots/s1.png").apply { writeText("shot"); setLastModified(old) }
        File(root, "DCIM").mkdirs()
        val content = ByteArray(4096) { 1 }
        File(root, "DCIM/a.jpg").apply { writeBytes(content); setLastModified(now - 1000) }
        File(root, "DCIM/a copy.jpg").writeBytes(content)
        File(root, "DCIM/different.jpg").writeBytes(ByteArray(4096) { 2 })
        File(root, "setup.apk").writeText("apk")
        File(root, "temp.tmp").writeText("t")
        File(root, "Empty/Nested").mkdirs()
        File(root, "big.bin").writeBytes(ByteArray(2048))

        val result = CleanAnalyzer(now = { now }, largeThreshold = 2048).analyze(root)
        val byType = result.associateBy { it.type }

        val dup = byType.getValue(SuggestionType.DUPLICATES)
        assertEquals(1, dup.groups.size)
        assertEquals("a.jpg", dup.groups[0].first().name) // oldest kept
        assertEquals(listOf("a copy.jpg"), dup.suggestedForDeletion.map { it.name })

        assertEquals(listOf("old.pdf"), byType.getValue(SuggestionType.OLD_DOWNLOADS).files.map { it.name })
        assertEquals(listOf("s1.png"), byType.getValue(SuggestionType.OLD_SCREENSHOTS).files.map { it.name })
        assertEquals(listOf("setup.apk"), byType.getValue(SuggestionType.APKS).files.map { it.name })
        assertTrue(byType.getValue(SuggestionType.JUNK).files.any { it.name == "temp.tmp" })
        assertEquals(listOf("Empty"), byType.getValue(SuggestionType.EMPTY_FOLDERS).files.map { it.name })
        assertTrue(byType.getValue(SuggestionType.LARGE).files.any { it.name == "big.bin" })
    }
}
