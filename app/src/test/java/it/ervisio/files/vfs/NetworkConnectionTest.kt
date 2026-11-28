package it.ervisio.files.vfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NetworkConnectionTest {
    @Test fun parsesSftpUrl() {
        val c = NetworkConnection.fromUrl("sftp://mario:segreta@vps.example.com:2222/home/mario")!!
        assertEquals(Protocol.SFTP, c.protocol)
        assertEquals("vps.example.com", c.host)
        assertEquals(2222, c.port)
        assertEquals("mario", c.username)
        assertEquals("segreta", c.password)
        assertEquals("/home/mario", c.path)
    }

    @Test fun parsesSmbUrlWithShare() {
        val c = NetworkConnection.fromUrl("smb://192.168.1.20/media/Film")!!
        assertEquals(Protocol.SMB, c.protocol)
        assertEquals(445, c.port)
        assertEquals("media", c.share)
        assertEquals("/Film", c.path)
        assertEquals("smb://192.168.1.20/media/Film", c.uri)
    }

    @Test fun parsesWebDav() {
        val https = NetworkConnection.fromUrl("https://cloud.example.com/remote.php/dav/files/mario/")!!
        assertEquals(Protocol.WEBDAV, https.protocol)
        assertEquals(443, https.port)
        assertEquals(true, https.useTls)
        val http = NetworkConnection.fromUrl("http://nas.local:8080/dav")!!
        assertEquals(false, http.useTls)
        assertEquals(8080, http.port)
        assertEquals("http://nas.local:8080/dav", http.uri)
    }

    @Test fun rejectsGarbage() {
        assertNull(NetworkConnection.fromUrl("not a url"))
        assertNull(NetworkConnection.fromUrl("ftp://host"))
    }

    @Test fun validation() {
        val base = NetworkConnection("", "NAS", Protocol.SMB, "nas")
        assertEquals(NetworkConnection.Invalid.SHARE, base.validate())
        assertNull(base.copy(share = "media").validate())
        assertEquals(NetworkConnection.Invalid.PORT, base.copy(share = "media", port = 0).validate())
        assertEquals(NetworkConnection.Invalid.USERNAME, NetworkConnection("", "x", Protocol.SFTP, "h").validate())
        assertEquals(NetworkConnection.Invalid.HOST_FORMAT, base.copy(share = "m", host = "a/b").validate())
    }
}
