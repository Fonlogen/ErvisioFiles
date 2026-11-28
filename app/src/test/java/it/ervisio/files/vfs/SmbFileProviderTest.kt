package it.ervisio.files.vfs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Integration test against a real Samba server. Runs only when SMB_TEST_HOST is set
 * (the CI workflow starts a Samba server for it). Also reads SMB_TEST_SHARE, SMB_TEST_USER, SMB_TEST_PASSWORD.
 */
class SmbFileProviderTest {
    private val host = System.getenv("SMB_TEST_HOST")

    private fun provider() = SmbFileProvider(
        NetworkConnection(
            id = "smb", name = "Samba", protocol = Protocol.SMB, host = host!!,
            port = System.getenv("SMB_TEST_PORT")?.toIntOrNull() ?: 445,
            share = System.getenv("SMB_TEST_SHARE") ?: "test",
            username = System.getenv("SMB_TEST_USER") ?: "",
            password = System.getenv("SMB_TEST_PASSWORD") ?: "",
            path = "/",
        )
    )

    @Test fun fullRoundTrip() = runBlocking {
        assumeTrue("SMB_TEST_HOST not set", !host.isNullOrBlank())
        val p = provider()
        try {
            val base = "/ervisio-test-${System.nanoTime()}"
            p.mkdir(base)
            val data = ByteArray(2 * 1024 * 1024 + 123) { (it % 13).toByte() }
            p.openWrite("$base/file.bin").use { it.write(data) }
            val listed = p.list(base)
            assertEquals(listOf("file.bin"), listed.map { it.name })
            assertEquals(data.size.toLong(), listed[0].size)
            assertTrue(data.contentEquals(p.openRead("$base/file.bin").use { it.readBytes() }))
            p.mkdir("$base/sub")
            p.rename("$base/file.bin", "$base/sub/moved.bin")
            assertEquals(true, p.stat("$base/sub/moved.bin")?.isDirectory?.not())
            assertEquals(true, p.stat("$base/sub")?.isDirectory)
            p.rename("$base/sub", "$base/sub2")
            assertTrue(p.exists("$base/sub2/moved.bin"))
            p.delete(base)
            assertFalse(p.exists(base))
        } finally {
            p.close()
        }
    }

    @Test fun wrongShareIsReported() = runBlocking {
        assumeTrue("SMB_TEST_HOST not set", !host.isNullOrBlank())
        val p = SmbFileProvider(
            NetworkConnection(
                id = "smb", name = "Samba", protocol = Protocol.SMB, host = host!!,
                port = System.getenv("SMB_TEST_PORT")?.toIntOrNull() ?: 445, share = "doesnotexist",
                username = System.getenv("SMB_TEST_USER") ?: "", password = System.getenv("SMB_TEST_PASSWORD") ?: "",
            )
        )
        try {
            p.list("/")
            org.junit.Assert.fail("expected failure")
        } catch (e: VfsException) {
            assertTrue(e.error == VfsError.SHARE_NOT_FOUND || e.error == VfsError.PERMISSION_DENIED)
        } finally { p.close() }
    }
}
