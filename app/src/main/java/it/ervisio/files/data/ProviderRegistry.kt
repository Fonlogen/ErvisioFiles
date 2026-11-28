package it.ervisio.files.data

import it.ervisio.files.vfs.FileProvider
import it.ervisio.files.vfs.LocalFileProvider
import it.ervisio.files.vfs.NetworkConnection
import it.ervisio.files.vfs.Protocol
import it.ervisio.files.vfs.SftpFileProvider
import it.ervisio.files.vfs.SmbFileProvider
import it.ervisio.files.vfs.VfsException
import it.ervisio.files.vfs.WebDavFileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Resolves a source id to a live [FileProvider], caching network sessions. */
class ProviderRegistry(
    private val connections: ConnectionRepository,
    private val externalRoot: File,
    private val safeRoot: File,
    private val cacheDir: File,
    private val scope: CoroutineScope,
) {
    val local = LocalFileProvider(rootPath = externalRoot.absolutePath)
    val safe = LocalFileProvider(id = SAFE_ID, displayName = "Cartella protetta", rootPath = safeRoot.absolutePath.also { safeRoot.mkdirs() })

    private val cache = ConcurrentHashMap<String, Pair<NetworkConnection, FileProvider>>()

    fun get(sourceId: String): FileProvider = when (sourceId) {
        LocalFileProvider.ID -> local
        SAFE_ID -> safe
        else -> {
            val conn = connections.get(sourceId) ?: throw VfsException("Percorso di rete non trovato")
            val cached = cache[sourceId]
            if (cached != null && cached.first == conn) cached.second
            else {
                cached?.second?.close()
                val p = create(conn)
                cache[sourceId] = conn to p
                p
            }
        }
    }

    fun create(conn: NetworkConnection, onFingerprint: ((String) -> Unit)? = null): FileProvider = when (conn.protocol) {
        Protocol.SFTP -> SftpFileProvider(conn, onNewHostKey = { fp ->
            onFingerprint?.invoke(fp)
            if (conn.id.isNotBlank()) scope.launch { connections.updateFingerprint(conn.id, fp) }
        })
        Protocol.SMB -> SmbFileProvider(conn)
        Protocol.WEBDAV -> WebDavFileProvider(conn, File(cacheDir, "webdav"))
    }

    fun invalidate(sourceId: String) {
        cache.remove(sourceId)?.second?.close()
    }

    fun displayName(sourceId: String): String = runCatching { get(sourceId).displayName }.getOrDefault(sourceId)

    companion object {
        const val SAFE_ID = "safe"
    }
}
