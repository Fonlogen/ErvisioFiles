package it.ervisio.files.data

import it.ervisio.files.vfs.NetworkConnection
import it.ervisio.files.vfs.Protocol
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ConnectionRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Reversible fake cipher so we can check that secrets are not stored in clear text. */
    private class Rot : SecretBox {
        override fun encrypt(plain: String) = "enc:" + plain.reversed()
        override fun decrypt(cipherText: String) = cipherText.removePrefix("enc:").reversed()
    }

    @Test fun saveLoadUpdateDelete() = runBlocking {
        val f = File(tmp.root, "connections.json")
        val repo = ConnectionRepository(f, Rot())
        val saved = repo.save(NetworkConnection("", "NAS", Protocol.SMB, "nas", share = "media", username = "u", password = "s3greta"))
        assertTrue(saved.id.startsWith("net-"))
        val raw = f.readText()
        assertFalse("password must be encrypted on disk", raw.contains("s3greta"))
        assertTrue(raw.contains("enc:"))

        val reloaded = ConnectionRepository(f, Rot())
        assertEquals("s3greta", reloaded.get(saved.id)!!.password)

        reloaded.save(saved.copy(name = "NAS 2"))
        assertEquals(1, reloaded.connections.value.size)
        assertEquals("NAS 2", ConnectionRepository(f, Rot()).connections.value.single().name)

        reloaded.updateFingerprint(saved.id, "ab:cd")
        assertEquals("ab:cd", reloaded.get(saved.id)!!.hostKeyFingerprint)

        reloaded.delete(saved.id)
        assertTrue(ConnectionRepository(f, Rot()).connections.value.isEmpty())
    }

    @Test fun corruptFileYieldsEmptyList() {
        val f = File(tmp.root, "c.json").apply { writeText("{not json") }
        assertTrue(ConnectionRepository(f, Rot()).connections.value.isEmpty())
    }

    @Test fun pinHashing() {
        val salt = PinHasher.newSalt()
        val h = PinHasher.hash("1234", salt)
        assertTrue(PinHasher.verify("1234", salt, h))
        assertFalse(PinHasher.verify("1235", salt, h))
    }
}
