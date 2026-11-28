package it.ervisio.files.vfs

import kotlinx.coroutines.runBlocking
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.auth.password.PasswordAuthenticator
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.apache.sshd.sftp.server.SftpSubsystemFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Integration tests against an embedded Apache MINA SSHD server. */
class SftpFileProviderTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var server: SshServer
    private lateinit var root: File

    @Before fun start() {
        root = tmp.newFolder("sftp-root")
        server = SftpTestServer.start(root, File(tmp.root, "hostkey.ser"))
    }

    @After fun stop() = server.stop(true)

    private fun conn(password: String = "secret", fp: String = "") = NetworkConnection(
        id = "s1", name = "Test", protocol = Protocol.SFTP, host = "127.0.0.1", port = server.port,
        username = "test", password = password, path = "/", hostKeyFingerprint = fp,
    )

    @Test fun listReadWriteRenameDelete() = runBlocking {
        File(root, "docs").mkdirs()
        File(root, "docs/hello.txt").writeText("ciao mondo")
        var seen: String? = null
        val p = SftpFileProvider(conn(), onNewHostKey = { seen = it })
        try {
            val top = p.list("/")
            assertEquals(listOf("docs"), top.map { it.name })
            assertTrue(top[0].isDirectory)
            assertNotNull("TOFU callback must receive the fingerprint", seen)

            val docs = p.list("/docs")
            assertEquals("hello.txt", docs.single().name)
            assertEquals(10L, docs.single().size)
            assertEquals("ciao mondo", p.openRead("/docs/hello.txt").use { String(it.readBytes()) })

            val big = ByteArray(3 * 1024 * 1024) { (it % 251).toByte() }
            p.openWrite("/docs/big.bin").use { it.write(big) }
            assertTrue(big.contentEquals(File(root, "docs/big.bin").readBytes()))

            p.mkdir("/docs/sub")
            p.openWrite("/docs/sub/x.txt").use { it.write("x".toByteArray()) }
            p.rename("/docs/hello.txt", "/docs/sub/renamed.txt")
            assertTrue(File(root, "docs/sub/renamed.txt").exists())
            assertEquals(true, p.stat("/docs/sub")?.isDirectory)
            assertEquals(null, p.stat("/missing"))

            p.delete("/docs")
            assertFalse(File(root, "docs").exists())
        } finally {
            p.close()
        }
    }

    @Test fun wrongPasswordGivesFriendlyError() = runBlocking {
        val p = SftpFileProvider(conn(password = "wrong"))
        try {
            p.list("/")
            fail("expected failure")
        } catch (e: VfsException) {
            assertEquals("Autenticazione non riuscita", e.message)
        } finally { p.close() }
    }

    @Test fun changedHostKeyIsRejected() = runBlocking {
        val p = SftpFileProvider(conn(fp = "00:11:22:33:44:55:66:77:88:99:aa:bb:cc:dd:ee:ff"))
        try {
            p.list("/")
            fail("expected host key failure")
        } catch (e: VfsException) {
            // expected
        } finally { p.close() }
    }

    @Test fun trustedHostKeyIsAccepted() = runBlocking {
        var fp = ""
        SftpFileProvider(conn(), onNewHostKey = { fp = it }).use { it.list("/") }
        SftpFileProvider(conn(fp = fp), onNewHostKey = { fail("should not ask again") }).use { assertEquals(0, it.list("/").size) }
    }
}

object SftpTestServer {
    fun start(root: File, hostKey: File): SshServer {
        val s = SshServer.setUpDefaultServer()
        s.host = "127.0.0.1"
        s.port = 0
        s.keyPairProvider = SimpleGeneratorHostKeyProvider(hostKey.toPath())
        s.passwordAuthenticator = PasswordAuthenticator { u, pw, _ -> u == "test" && pw == "secret" }
        s.subsystemFactories = listOf(SftpSubsystemFactory())
        s.fileSystemFactory = VirtualFileSystemFactory(root.toPath())
        s.start()
        return s
    }
}
