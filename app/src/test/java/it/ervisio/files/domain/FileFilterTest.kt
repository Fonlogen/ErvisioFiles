package it.ervisio.files.domain

import it.ervisio.files.vfs.VfsEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileFilterTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 3600 * 1000
    private val entries = listOf(
        VfsEntry("Vacanze", "/Vacanze", true, 0, now - 2 * day),
        VfsEntry("mare.jpg", "/mare.jpg", false, 3L shl 20, now - 3 * 3600 * 1000),
        VfsEntry("film.mkv", "/film.mkv", false, 2L shl 30, now - 400 * day),
        VfsEntry("nota.txt", "/nota.txt", false, 500, now - 20 * day),
        VfsEntry("backup.zip", "/backup.zip", false, 200L shl 20, now - 6 * day),
    )

    private fun names(f: FileFilter) = f.apply(entries, now).map { it.name }

    @Test fun byType() {
        assertEquals(listOf("Vacanze"), names(FileFilter(type = TypeFilter.FOLDERS)))
        assertEquals(listOf("mare.jpg"), names(FileFilter(type = TypeFilter.IMAGES)))
        assertEquals(listOf("nota.txt"), names(FileFilter(type = TypeFilter.DOCUMENTS)))
        assertEquals(listOf("backup.zip"), names(FileFilter(type = TypeFilter.ARCHIVES)))
    }

    @Test fun byModifiedDate() {
        assertEquals(listOf("mare.jpg"), names(FileFilter(date = DateFilter.TODAY)))
        assertEquals(listOf("Vacanze", "mare.jpg", "backup.zip"), names(FileFilter(date = DateFilter.WEEK)))
        assertEquals(listOf("film.mkv"), names(FileFilter(date = DateFilter.OLDER_THAN_YEAR)))
    }

    @Test fun bySize() {
        assertEquals(listOf("nota.txt"), names(FileFilter(size = SizeFilter.SMALL)))
        assertEquals(listOf("mare.jpg"), names(FileFilter(size = SizeFilter.MEDIUM)))
        assertEquals(listOf("backup.zip"), names(FileFilter(size = SizeFilter.LARGE)))
        assertEquals(listOf("film.mkv"), names(FileFilter(size = SizeFilter.HUGE)))
    }

    @Test fun byNameAndCombined() {
        assertEquals(listOf("mare.jpg"), names(FileFilter(text = "MARE")))
        assertEquals(emptyList<String>(), names(FileFilter(text = "mare", date = DateFilter.OLDER_THAN_YEAR)))
        assertFalse(FileFilter().isActive)
        assertTrue(FileFilter(size = SizeFilter.SMALL).isActive)
    }

    @Test fun templates() {
        assertEquals("note.txt", FileTemplate.TEXT.fileName("note"))
        assertEquals("script.sh", FileTemplate.TEXT.fileName("script.sh"))
        assertEquals("README.md", FileTemplate.MARKDOWN.fileName("README"))
        assertEquals("a.md", FileTemplate.MARKDOWN.fileName("a.md"))
        assertEquals("Makefile", FileTemplate.EMPTY.fileName("Makefile"))
    }

    @Test fun displayNameHidesExtension() {
        val f = VfsEntry("Relazione.final.pdf", "/r", false, 1, 1)
        assertEquals("Relazione.final", it.ervisio.files.ui.components.displayName(f, false))
        assertEquals("Relazione.final.pdf", it.ervisio.files.ui.components.displayName(f, true))
        assertEquals(".nomedia", it.ervisio.files.ui.components.displayName(VfsEntry(".nomedia", "/n", false, 0, 0), false))
        assertEquals("cartella.v2", it.ervisio.files.ui.components.displayName(VfsEntry("cartella.v2", "/c", true, 0, 0), false))
    }
}
