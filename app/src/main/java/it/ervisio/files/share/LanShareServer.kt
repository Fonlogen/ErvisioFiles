package it.ervisio.files.share

import fi.iki.elonen.NanoHTTPD
import it.ervisio.files.domain.FileTypes
import it.ervisio.files.domain.Format
import java.io.File
import java.io.FileInputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom

/**
 * Small HTTP server to send files to (and receive files from) any device on the same Wi-Fi,
 * via a browser. Every URL contains a random token, so only people who scan the QR code can connect.
 */
class LanShareServer(
    private val files: List<File>,
    private val receiveDir: File,
    port: Int = 0,
    val token: String = newToken(),
    private val onReceived: (File) -> Unit = {},
) : NanoHTTPD(port) {

    val actualPort: Int get() = listeningPort

    fun url(host: String = localIpAddress() ?: "127.0.0.1") = "http://$host:$actualPort/$token/"

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        val prefix = "/$token/"
        if (!uri.startsWith(prefix) && uri != "/$token") return text(Response.Status.FORBIDDEN, "Link non valido")
        val rest = uri.removePrefix("/$token").removePrefix("/")
        return try {
            when {
                rest.isEmpty() && session.method == Method.GET -> html(index())
                rest == "upload" && session.method == Method.POST -> upload(session)
                rest.startsWith("f/") && session.method == Method.GET -> {
                    val idx = rest.removePrefix("f/").substringBefore('/').toIntOrNull()
                    val f = idx?.let { files.getOrNull(it) } ?: return text(Response.Status.NOT_FOUND, "File non trovato")
                    newFixedLengthResponse(Response.Status.OK, FileTypes.mimeOf(f.name), FileInputStream(f), f.length()).apply {
                        addHeader("Content-Disposition", "attachment; filename*=UTF-8''" + java.net.URLEncoder.encode(f.name, "UTF-8").replace("+", "%20"))
                    }
                }
                else -> text(Response.Status.NOT_FOUND, "Non trovato")
            }
        } catch (e: Exception) {
            text(Response.Status.INTERNAL_ERROR, e.message ?: "Errore")
        }
    }

    private fun upload(session: IHTTPSession): Response {
        val tmp = HashMap<String, String>()
        session.parseBody(tmp)
        receiveDir.mkdirs()
        var count = 0
        for ((key, tmpPath) in tmp) {
            val original = session.parameters[key]?.firstOrNull() ?: continue
            val safe = File(original).name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "file" }
            var target = File(receiveDir, safe)
            var i = 1
            while (target.exists()) {
                target = File(receiveDir, safe.substringBeforeLast('.', safe) + " ($i)" + (if (safe.contains('.')) "." + safe.substringAfterLast('.') else ""))
                i++
            }
            File(tmpPath).copyTo(target)
            onReceived(target)
            count++
        }
        return html(page("<p class=ok>Ricevuti $count file.</p><p><a href='/$token/'>Torna indietro</a></p>"))
    }

    private fun index(): String {
        val rows = files.mapIndexed { i, f ->
            "<li><a href='/$token/f/$i/${esc(f.name)}' download>${esc(f.name)}</a><span>${Format.size(f.length())}</span></li>"
        }.joinToString("")
        val list = if (files.isEmpty()) "<p>Nessun file condiviso.</p>" else "<ul>$rows</ul>"
        return page(
            """<h2>File condivisi</h2>$list
<h2>Invia file a questo telefono</h2>
<form method=post action='/$token/upload' enctype='multipart/form-data'>
<input type=file name=file multiple required><button type=submit>Invia</button></form>"""
        )
    }

    private fun page(body: String) = """<!doctype html><html lang=it><head><meta charset=utf-8>
<meta name=viewport content='width=device-width,initial-scale=1'><title>Ervisio Files</title>
<style>body{font-family:system-ui,sans-serif;background:#f7fbf1;color:#181d17;max-width:640px;margin:0 auto;padding:24px}
h1{font-weight:500}h2{font-size:16px;color:#424940;margin-top:32px}ul{list-style:none;padding:0;background:#fff;border-radius:20px;overflow:hidden}
li{display:flex;justify-content:space-between;gap:12px;padding:14px 18px;border-bottom:1px solid #eef2e8}a{color:#3b6939}
span{color:#424940;font-size:14px;white-space:nowrap}form{display:flex;gap:12px;flex-wrap:wrap;background:#fff;padding:18px;border-radius:20px}
button{background:#3b6939;color:#fff;border:0;border-radius:20px;padding:10px 22px;font-size:15px}.ok{background:#bcf0b4;padding:14px;border-radius:16px}</style>
</head><body><h1>Ervisio Files</h1>$body</body></html>"""

    private fun html(s: String) = newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", s)
    private fun text(status: Response.Status, s: String) = newFixedLengthResponse(status, "text/plain; charset=utf-8", s)

    companion object {
        fun newToken(): String {
            val bytes = ByteArray(9).also { SecureRandom().nextBytes(it) }
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;").replace("\"", "&quot;")

        fun localIpAddress(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
        }.getOrNull()
    }
}
