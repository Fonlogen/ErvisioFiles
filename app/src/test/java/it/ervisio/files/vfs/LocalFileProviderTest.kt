package it.ervisio.files.vfs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalFileProviderTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun basicOperations() = runBlocking {
        val root = tmp.root.absolutePath
        val p = LocalFileProvider(rootPath = root)
        p.mkdir("$root/dir")
        p.openWrite("$root/dir/a.txt").use { it.write("ciao".toByteArray()) }
        val list = p.list("$root/dir")
        assertEquals(listOf("a.txt"), list.map { it.name })
        assertEquals(4, list[0].size)
        p.rename("$root/dir/a.txt", "$root/dir/b.txt")
        assertNull(p.stat("$root/dir/a.txt"))
        assertEquals("ciao", p.openRead("$root/dir/b.txt").use { String(it.readBytes()) })
        p.delete("$root/dir")
        assertFalse(p.exists("$root/dir"))
    }

    @Test(expected = VfsException::class)
    fun mkdirExistingFails() = runBlocking {
        val root = tmp.root.absolutePath
        val p = LocalFileProvider(rootPath = root)
        p.mkdir("$root/x"); p.mkdir("$root/x")
    }

    @Test fun hiddenFilesFlagged() = runBlocking {
        tmp.newFile(".nomedia")
        val p = LocalFileProvider(rootPath = tmp.root.absolutePath)
        assertTrue(p.list(tmp.root.absolutePath).single().isHidden)
    }
}
