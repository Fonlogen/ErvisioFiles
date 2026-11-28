package it.ervisio.files.share

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LanShareServerTest {
    @get:Rule val tmp = TemporaryFolder()
    private val http = OkHttpClient.Builder().proxy(java.net.Proxy.NO_PROXY).build()

    @Test fun servesFilesOnlyWithTokenAndReceivesUploads() {
        val shared = File(tmp.root, "Relazione <finale>.txt").apply { writeText("contenuto condiviso") }
        val inbox = File(tmp.root, "inbox")
        val received = mutableListOf<File>()
        val server = LanShareServer(listOf(shared), inbox, onReceived = { received += it })
        server.start(5000, false)
        try {
            val base = server.url("127.0.0.1")
            val index = http.newCall(Request.Builder().url(base).build()).execute().use { it.body!!.string() }
            assertTrue(index.contains("Relazione &lt;finale&gt;.txt"))

            val file = http.newCall(Request.Builder().url(base + "f/0/x").build()).execute().use { it.body!!.string() }
            assertEquals("contenuto condiviso", file)

            val forbidden = http.newCall(Request.Builder().url("http://127.0.0.1:${server.actualPort}/wrongtoken/f/0").build()).execute()
            assertEquals(403, forbidden.code); forbidden.close()

            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("file", "../../evil name.txt", "dati".toRequestBody("text/plain".toMediaType()))
                .build()
            http.newCall(Request.Builder().url(base + "upload").post(body).build()).execute().close()
            assertEquals(1, received.size)
            assertEquals(inbox, received[0].parentFile)
            assertEquals("dati", received[0].readText())
        } finally {
            server.stop()
        }
    }

    @Test fun qrMatrixIsSquare() {
        val m = Qr.matrix("http://192.168.1.5:1234/abc/", 100)
        assertEquals(m.size, m[0].size)
        assertTrue(m.any { row -> row.any { it } })
    }
}
