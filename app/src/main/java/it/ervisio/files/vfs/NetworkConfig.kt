package it.ervisio.files.vfs

import kotlinx.serialization.Serializable

@Serializable
enum class Protocol(val label: String, val defaultPort: Int) {
    SFTP("SFTP", 22),
    SMB("SMB", 445),
    WEBDAV("WebDAV", 443),
}

/**
 * A saved network location. Secrets ([password], [privateKey]) are kept in memory in clear text
 * only; on disk they are encrypted by the repository.
 */
@Serializable
data class NetworkConnection(
    val id: String,
    val name: String,
    val protocol: Protocol,
    val host: String,
    val port: Int = protocol.defaultPort,
    /** SMB: share name. Unused for other protocols. */
    val share: String = "",
    /** Base path opened when browsing (SFTP/SMB path or WebDAV URL path). */
    val path: String = "/",
    val username: String = "",
    val password: String = "",
    /** SMB domain/workgroup. */
    val domain: String = "",
    /** SFTP private key in OpenSSH/PEM format (optional). */
    val privateKey: String = "",
    /** WebDAV: use https. */
    val useTls: Boolean = true,
    /** SFTP: trusted host key fingerprint (trust-on-first-use). */
    val hostKeyFingerprint: String = "",
    /** Accept self-signed TLS certificates (WebDAV). */
    val allowInsecureTls: Boolean = false,
    val showInBrowse: Boolean = true,
) {
    val uri: String
        get() = when (protocol) {
            Protocol.SFTP -> "sftp://$host${if (port != 22) ":$port" else ""}${VPath.normalize(path)}"
            Protocol.SMB -> "smb://$host${if (port != 445) ":$port" else ""}/$share${VPath.normalize(path).let { if (it == "/") "" else it }}"
            Protocol.WEBDAV -> "${if (useTls) "https" else "http"}://$host${if (port != (if (useTls) 443 else 80)) ":$port" else ""}${VPath.normalize(path)}"
        }

    enum class Invalid { NAME, HOST, HOST_FORMAT, PORT, SHARE, USERNAME }

    fun validate(): Invalid? = when {
        name.isBlank() -> Invalid.NAME
        host.isBlank() -> Invalid.HOST
        host.contains("/") || host.contains(" ") -> Invalid.HOST_FORMAT
        port !in 1..65535 -> Invalid.PORT
        protocol == Protocol.SMB && share.isBlank() -> Invalid.SHARE
        protocol == Protocol.SFTP && username.isBlank() -> Invalid.USERNAME
        else -> null
    }

    companion object {
        /** Parses a pasted URL like sftp://user@host:22/path into a partial connection. */
        fun fromUrl(url: String): NetworkConnection? {
            val m = Regex("^(sftp|smb|https?|webdavs?|davs?)://(?:([^:@/]+)(?::([^@/]*))?@)?([^:/]+)(?::(\\d+))?(/.*)?$", RegexOption.IGNORE_CASE)
                .matchEntire(url.trim()) ?: return null
            val scheme = m.groupValues[1].lowercase()
            val protocol = when (scheme) {
                "sftp" -> Protocol.SFTP
                "smb" -> Protocol.SMB
                else -> Protocol.WEBDAV
            }
            val tls = scheme in setOf("https", "webdavs", "davs")
            val port = m.groupValues[5].toIntOrNull() ?: when (protocol) {
                Protocol.WEBDAV -> if (tls) 443 else 80
                else -> protocol.defaultPort
            }
            var path = m.groupValues[6].ifEmpty { "/" }
            var share = ""
            if (protocol == Protocol.SMB) {
                val parts = path.trim('/').split('/', limit = 2)
                share = parts.getOrElse(0) { "" }
                path = "/" + parts.getOrElse(1) { "" }
            }
            return NetworkConnection(
                id = "",
                name = m.groupValues[4],
                protocol = protocol,
                host = m.groupValues[4],
                port = port,
                share = share,
                path = VPath.normalize(path),
                username = m.groupValues[2],
                password = m.groupValues[3],
                useTls = tls || protocol != Protocol.WEBDAV,
            )
        }
    }
}
