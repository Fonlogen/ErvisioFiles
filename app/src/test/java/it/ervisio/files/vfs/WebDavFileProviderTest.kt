package it.ervisio.files.vfs

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WebDavFileProviderTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer(); server.start() }
    @After fun tearDown() = server.shutdown()

    private fun provider() = WebDavFileProvider(
        NetworkConnection(
            id = "w", name = "Dav", protocol = Protocol.WEBDAV, host = server.hostName, port = server.port,
            path = "/dav", username = "mario", password = "pw", useTls = false,
        ),
        tmp.newFolder(),
    )

    private val listing = """<?xml version="1.0" encoding="utf-8"?>
<d:multistatus xmlns:d="DAV:">
  <d:response><d:href>/dav/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
  <d:response><d:href>/dav/Foto%20Estate/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype><d:getlastmodified>Tue, 01 Oct 2024 10:00:00 GMT</d:getlastmodified></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
  <d:response><d:href>http://server/dav/note+1.txt</d:href><d:propstat><d:prop><d:resourcetype/><d:getcontentlength>42</d:getcontentlength><d:getlastmodified>Wed, 02 Oct 2024 08:30:00 GMT</d:getlastmodified></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat>
  <d:propstat><d:prop><d:displayname/></d:prop><d:status>HTTP/1.1 404 Not Found</d:status></d:propstat></d:response>
</d:multistatus>"""

    @Test fun listParsesMultistatusAndSendsAuth() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(207).setBody(listing))
        val entries = provider().list("/dav")
        assertEquals(listOf("Foto Estate", "note+1.txt"), entries.map { it.name })
        assertTrue(entries[0].isDirectory)
        assertEquals("/dav/Foto Estate", entries[0].path)
        assertEquals(42L, entries[1].size)
        assertTrue(entries[1].lastModified > 0)
        val req = server.takeRequest()
        assertEquals("PROPFIND", req.method)
        assertEquals("1", req.getHeader("Depth"))
        assertTrue(req.getHeader("Authorization")!!.startsWith("Basic "))
    }

    @Test fun readWriteAndCommands() = runBlocking {
        val p = provider()
        server.enqueue(MockResponse().setBody("contenuto"))
        assertEquals("contenuto", p.openRead("/dav/a b.txt").use { String(it.readBytes()) })
        assertEquals("/dav/a%20b.txt", server.takeRequest().path)

        server.enqueue(MockResponse().setResponseCode(201))
        p.openWrite("/dav/up.bin").use { it.write(ByteArray(1000) { 7 }) }
        val put = server.takeRequest()
        assertEquals("PUT", put.method)
        assertEquals(1000L, put.bodySize)

        server.enqueue(MockResponse().setResponseCode(201))
        p.mkdir("/dav/new")
        assertEquals("MKCOL", server.takeRequest().method)

        server.enqueue(MockResponse().setResponseCode(201))
        p.rename("/dav/up.bin", "/dav/new/up.bin")
        val move = server.takeRequest()
        assertEquals("MOVE", move.method)
        assertTrue(move.getHeader("Destination")!!.endsWith("/dav/new/up.bin"))
        assertEquals("F", move.getHeader("Overwrite"))

        server.enqueue(MockResponse().setResponseCode(204))
        p.delete("/dav/new")
        assertEquals("DELETE", server.takeRequest().method)
    }

    @Test fun statMissingIsNull() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        assertNull(provider().stat("/dav/nope"))
    }

    @Test fun unauthorizedIsReported() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        try { provider().list("/dav"); fail() } catch (e: VfsException) { assertEquals("Autenticazione non riuscita", e.message) }
    }
}
