package it.ervisio.files.vfs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import javax.xml.parsers.DocumentBuilderFactory

class WebDavFileProvider(
    private val conn: NetworkConnection,
    private val tempDir: File = File(System.getProperty("java.io.tmpdir") ?: "/tmp"),
    baseClient: OkHttpClient? = null,
) : FileProvider {
    override val id = conn.id
    override val displayName = conn.name
    override val rootPath = VPath.normalize(conn.path)
    override val isRemote = true

    private val client: OkHttpClient = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .apply {
            if (conn.allowInsecureTls) {
                val trustAll = object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
                }
                val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(trustAll), SecureRandom()) }
                sslSocketFactory(ctx.socketFactory, trustAll)
                hostnameVerifier { _, _ -> true }
            }
        }
        .build()

    fun urlFor(path: String): HttpUrl {
        val b = HttpUrl.Builder()
            .scheme(if (conn.useTls) "https" else "http")
            .host(conn.host)
            .port(conn.port)
        val p = VPath.normalize(path)
        if (p == "/") b.addPathSegment("") else p.removePrefix("/").split('/').forEach { b.addPathSegment(it) }
        return b.build()
    }

    private fun Request.Builder.auth(): Request.Builder = apply {
        if (conn.username.isNotEmpty()) header("Authorization", Credentials.basic(conn.username, conn.password, Charsets.UTF_8))
    }

    private suspend fun execute(request: Request): Response = withContext(Dispatchers.IO) {
        try {
            client.newCall(request).execute()
        } catch (e: java.net.UnknownHostException) {
            throw VfsException("Host sconosciuto: ${conn.host}", e)
        } catch (e: java.net.SocketTimeoutException) {
            throw VfsException("Timeout di connessione", e)
        } catch (e: java.net.ConnectException) {
            throw VfsException("Connessione rifiutata", e)
        } catch (e: javax.net.ssl.SSLException) {
            throw VfsException("Errore TLS: certificato non valido o non attendibile", e)
        } catch (e: java.io.IOException) {
            throw VfsException(e.message ?: "Errore di rete", e)
        }
    }

    private fun check(r: Response, what: String) {
        if (r.isSuccessful) return
        val msg = when (r.code) {
            401 -> "Autenticazione non riuscita"
            403 -> "Permesso negato"
            404 -> "File non trovato"
            405 -> if (what == "mkdir") "Esiste già un elemento con questo nome" else "Operazione non consentita"
            409 -> "Conflitto: cartella superiore mancante"
            412 -> "Esiste già un elemento con questo nome"
            507 -> "Spazio esaurito sul server"
            else -> "Errore WebDAV ${r.code}"
        }
        r.close()
        throw VfsException(msg)
    }

    private val propfindBody = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/><d:displayname/></d:prop></d:propfind>"""

    private suspend fun propfind(path: String, depth: Int): List<VfsEntry>? {
        val req = Request.Builder().url(urlFor(path)).auth()
            .header("Depth", depth.toString())
            .method("PROPFIND", propfindBody.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .build()
        val r = execute(req)
        if (r.code == 404) { r.close(); return null }
        check(r, "list")
        val body = withContext(Dispatchers.IO) { r.use { it.body?.bytes() ?: ByteArray(0) } }
        return parseMultistatus(body)
    }

    override suspend fun list(path: String): List<VfsEntry> {
        val self = VPath.normalize(path)
        val all = propfind(self, 1) ?: throw VfsException("Cartella non trovata")
        return all.filter { it.path != self }
    }

    override suspend fun stat(path: String): VfsEntry? {
        val p = VPath.normalize(path)
        return propfind(p, 0)?.firstOrNull()?.let { if (p == "/") it.copy(name = "/") else it }
    }

    override suspend fun openRead(path: String): InputStream {
        val r = execute(Request.Builder().url(urlFor(path)).auth().get().build())
        check(r, "read")
        val body = r.body ?: run { r.close(); throw VfsException("Risposta vuota") }
        return object : FilterInputStream(body.byteStream()) {
            override fun close() {
                runCatching { super.close() }
                r.close()
            }
        }
    }

    override suspend fun openWrite(path: String): OutputStream = withContext(Dispatchers.IO) {
        tempDir.mkdirs()
        val tmp = File.createTempFile("upload", ".part", tempDir)
        object : FilterOutputStream(FileOutputStream(tmp)) {
            private var closed = false
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun close() {
                if (closed) return
                closed = true
                super.close()
                try {
                    val req = Request.Builder().url(urlFor(path)).auth()
                        .put(tmp.asRequestBody("application/octet-stream".toMediaType()))
                        .build()
                    val r = try {
                        client.newCall(req).execute()
                    } catch (e: java.io.IOException) {
                        throw VfsException(e.message ?: "Caricamento non riuscito", e)
                    }
                    check(r, "write")
                    r.close()
                } finally {
                    tmp.delete()
                }
            }
        }
    }

    override suspend fun mkdir(path: String) {
        val r = execute(Request.Builder().url(urlFor(path)).auth().method("MKCOL", null).build())
        check(r, "mkdir")
        r.close()
    }

    override suspend fun delete(path: String) {
        val r = execute(Request.Builder().url(urlFor(path)).auth().delete().build())
        if (r.code == 404) { r.close(); return }
        check(r, "delete")
        r.close()
    }

    override suspend fun rename(from: String, to: String) {
        val r = execute(
            Request.Builder().url(urlFor(from)).auth()
                .header("Destination", urlFor(to).toString())
                .header("Overwrite", "F")
                .method("MOVE", null).build()
        )
        check(r, "rename")
        r.close()
    }

    companion object {
        private val httpDate = ThreadLocal.withInitial {
            SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT") }
        }

        /** Parses a WebDAV multistatus response into entries. Paths are decoded URL paths. */
        fun parseMultistatus(xml: ByteArray): List<VfsEntry> {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setExpandEntityReferences(false) }
            }
            val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml))
            val responses = doc.getElementsByTagNameNS("DAV:", "response")
            val out = mutableListOf<VfsEntry>()
            for (i in 0 until responses.length) {
                val resp = responses.item(i) as Element
                val href = resp.firstText("href") ?: continue
                var rawPath = href
                if (rawPath.startsWith("http://") || rawPath.startsWith("https://")) {
                    rawPath = rawPath.substringAfter("://").let { s -> s.indexOf('/').let { if (it < 0) "/" else s.substring(it) } }
                }
                val decoded = runCatching { URLDecoder.decode(rawPath.replace("+", "%2B"), "UTF-8") }.getOrDefault(rawPath)
                val path = VPath.normalize(decoded)
                // Use the first propstat with a 200 status.
                val propstats = resp.getElementsByTagNameNS("DAV:", "propstat")
                var prop: Element? = null
                for (j in 0 until propstats.length) {
                    val ps = propstats.item(j) as Element
                    val status = ps.firstText("status") ?: ""
                    if (status.contains(" 200")) {
                        prop = ps.getElementsByTagNameNS("DAV:", "prop").item(0) as? Element
                        break
                    }
                }
                val isDir = prop?.getElementsByTagNameNS("DAV:", "collection")?.length?.let { it > 0 } ?: href.endsWith("/")
                val size = prop?.firstText("getcontentlength")?.trim()?.toLongOrNull() ?: 0L
                val modified = prop?.firstText("getlastmodified")?.let { s ->
                    runCatching { httpDate.get()!!.parse(s.trim())?.time }.getOrNull()
                } ?: 0L
                val name = if (path == "/") "/" else VPath.name(path)
                out += VfsEntry(name = name, path = path, isDirectory = isDir, size = if (isDir) 0 else size, lastModified = modified)
            }
            return out
        }

        private fun Element.firstText(local: String): String? {
            val nl = getElementsByTagNameNS("DAV:", local)
            return if (nl.length > 0) nl.item(0).textContent else null
        }
    }
}
