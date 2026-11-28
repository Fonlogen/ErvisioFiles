package it.ervisio.files.domain

import it.ervisio.files.data.ConnectionRepository
import it.ervisio.files.data.PlainSecretBox
import it.ervisio.files.data.ProviderRegistry
import it.ervisio.files.vfs.LocalFileProvider
import it.ervisio.files.vfs.NetworkConnection
import it.ervisio.files.vfs.Protocol
import it.ervisio.files.vfs.SftpTestServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TransferManagerTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun setup(): Triple<TransferManager, ProviderRegistry, File> {
        val ext = tmp.newFolder("ext")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val repo = ConnectionRepository(File(tmp.root, "c.json"), PlainSecretBox())
        val reg = ProviderRegistry(repo, ext, tmp.newFolder("safe"), tmp.newFolder("cache"), scope)
        return Triple(TransferManager(reg, scope), reg, ext)
    }

    private suspend fun TransferManager.await(id: Long): Operation =
        withTimeout(30_000) { this@await.await(id) }

    @Test fun copyFolderLocallyWithConflictRename() = runBlocking {
        val (tm, _, ext) = setup()
        File(ext, "src/inner").mkdirs()
        File(ext, "src/inner/a.txt").writeText("A")
        File(ext, "src/b.txt").writeText("BB")
        File(ext, "dst/src").mkdirs()
        val id = tm.copy(listOf(Location(LocalFileProvider.ID, "$ext/src")), Location(LocalFileProvider.ID, "$ext/dst"), move = false)
        val op = tm.await(id)
        assertNull(op.error)
        assertEquals(3L, op.totalBytes)
        assertEquals(2, op.totalItems)
        assertEquals("A", File(ext, "dst/src (1)/inner/a.txt").readText())
        assertTrue(File(ext, "src/b.txt").exists())
    }

    @Test fun moveWithinSameProviderUsesRename() = runBlocking {
        val (tm, _, ext) = setup()
        File(ext, "f.txt").writeText("x")
        File(ext, "d").mkdirs()
        val op = tm.await(tm.copy(listOf(Location("local", "$ext/f.txt")), Location("local", "$ext/d"), move = true))
        assertNull(op.error)
        assertFalse(File(ext, "f.txt").exists())
        assertEquals("x", File(ext, "d/f.txt").readText())
    }

    @Test fun refusesCopyIntoItself() = runBlocking {
        val (tm, _, ext) = setup()
        File(ext, "a/b").mkdirs()
        val op = tm.await(tm.copy(listOf(Location("local", "$ext/a")), Location("local", "$ext/a/b"), move = false))
        assertTrue(op.error != null)
    }

    @Test fun deleteAndZipRoundTrip() = runBlocking {
        val (tm, _, ext) = setup()
        File(ext, "p/q").mkdirs()
        File(ext, "p/q/r.txt").writeText("zip me")
        assertNull(tm.await(tm.compress(listOf(Location("local", "$ext/p")), Location("local", "$ext/p.zip"))).error)
        assertNull(tm.await(tm.extract(Location("local", "$ext/p.zip"), Location("local", "$ext/out"))).error)
        assertEquals("zip me", File(ext, "out/p/q/r.txt").readText())
        assertNull(tm.await(tm.delete(listOf(Location("local", "$ext/p"), Location("local", "$ext/out")))).error)
        assertFalse(File(ext, "p").exists())
        assertFalse(File(ext, "out").exists())
    }

    @Test fun copyBetweenLocalAndSftp() = runBlocking {
        val (tm, reg, ext) = setup()
        val remoteRoot = tmp.newFolder("remote")
        val server = SftpTestServer.start(remoteRoot, File(tmp.root, "hk.ser"))
        try {
            val repo = ConnectionRepository(File(tmp.root, "c.json"), PlainSecretBox())
            // The registry reads connections from the same file-backed repository instance it was given;
            // use reflection-free path: save through a registry built on a fresh repo.
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val saved = repo.save(NetworkConnection("", "VPS", Protocol.SFTP, "127.0.0.1", server.port, username = "test", password = "secret"))
            val reg2 = ProviderRegistry(repo, ext, tmp.newFolder("safe2"), tmp.newFolder("cache2"), scope)
            val tm2 = TransferManager(reg2, scope)

            File(ext, "up").mkdirs()
            File(ext, "up/photo.jpg").writeBytes(ByteArray(500_000) { it.toByte() })
            val up = tm2.await(tm2.copy(listOf(Location("local", "$ext/up")), Location(saved.id, "/"), move = false))
            assertNull(up.error)
            assertEquals(500_000L, File(remoteRoot, "up/photo.jpg").length())

            File(ext, "down").mkdirs()
            val down = tm2.await(tm2.copy(listOf(Location(saved.id, "/up/photo.jpg")), Location("local", "$ext/down"), move = true))
            assertNull(down.error)
            assertEquals(500_000L, File(ext, "down/photo.jpg").length())
            assertFalse("moved file must be removed from the server", File(remoteRoot, "up/photo.jpg").exists())

            val target = File(tmp.root, "dl/x.jpg")
            tm2.download(Location("local", "$ext/down/photo.jpg"), target)
            assertEquals(500_000L, target.length())
            reg2.invalidate(saved.id)
        } finally {
            server.stop(true)
        }
        Unit
    }
}
