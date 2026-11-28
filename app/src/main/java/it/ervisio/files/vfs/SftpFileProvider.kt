package it.ervisio.files.vfs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.SecurityUtils
import net.schmizz.sshj.sftp.FileMode
import net.schmizz.sshj.sftp.OpenMode
import net.schmizz.sshj.sftp.RemoteResourceInfo
import net.schmizz.sshj.sftp.Response
import net.schmizz.sshj.sftp.SFTPClient
import net.schmizz.sshj.sftp.SFTPException
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.PublicKey
import java.util.EnumSet

class SftpFileProvider(
    private val conn: NetworkConnection,
    /** Called when a host key is seen for the first time (trust on first use). */
    private val onNewHostKey: (fingerprint: String) -> Unit = {},
    private val timeoutMs: Int = 15_000,
) : FileProvider {
    override val id = conn.id
    override val displayName = conn.name
    override val rootPath = VPath.normalize(conn.path)
    override val isRemote = true

    private val mutex = Mutex()
    private var ssh: SSHClient? = null
    private var sftp: SFTPClient? = null

    private inner class TofuVerifier : HostKeyVerifier {
        override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
            val fp = SecurityUtils.getFingerprint(key)
            if (conn.hostKeyFingerprint.isBlank()) {
                onNewHostKey(fp)
                return true
            }
            return conn.hostKeyFingerprint.equals(fp, ignoreCase = true)
        }

        override fun findExistingAlgorithms(hostname: String, port: Int): List<String> = emptyList()
    }

    private suspend fun client(): SFTPClient = mutex.withLock {
        sftp?.let { s -> if (ssh?.isConnected == true && ssh?.isAuthenticated == true) return@withLock s }
        closeQuietly()
        withContext(Dispatchers.IO) {
            val c = SSHClient(DefaultConfig())
            c.connectTimeout = timeoutMs
            c.timeout = timeoutMs
            c.addHostKeyVerifier(TofuVerifier())
            try {
                c.connect(conn.host, conn.port)
                if (conn.privateKey.isNotBlank()) {
                    val kp = c.loadKeys(conn.privateKey, null, if (conn.password.isNotEmpty()) net.schmizz.sshj.userauth.password.PasswordUtils.createOneOff(conn.password.toCharArray()) else null)
                    c.authPublickey(conn.username, kp)
                } else {
                    c.authPassword(conn.username, conn.password)
                }
                val s = c.newSFTPClient()
                ssh = c
                sftp = s
                s
            } catch (e: Exception) {
                runCatching { c.disconnect() }
                throw friendly(e)
            }
        }
    }

    private fun friendly(e: Exception): VfsException {
        val msg = e.message ?: e.javaClass.simpleName
        val err = when {
            e is net.schmizz.sshj.transport.TransportException && msg.contains("HostKey", true) -> VfsError.HOST_KEY_CHANGED
            e is net.schmizz.sshj.userauth.UserAuthException -> VfsError.AUTH_FAILED
            e is java.net.UnknownHostException -> VfsError.UNKNOWN_HOST
            e is java.net.SocketTimeoutException -> VfsError.TIMEOUT
            e is java.net.ConnectException -> VfsError.CONNECTION_REFUSED
            else -> VfsError.GENERIC
        }
        return VfsException(err, if (err == VfsError.UNKNOWN_HOST) conn.host else if (err == VfsError.GENERIC) msg else null, e)
    }

    private suspend fun <T> io(block: (SFTPClient) -> T): T {
        val c = client()
        return withContext(Dispatchers.IO) {
            try {
                block(c)
            } catch (e: SFTPException) {
                throw when (e.statusCode) {
                    Response.StatusCode.NO_SUCH_FILE -> VfsException(VfsError.NOT_FOUND, null, e)
                    Response.StatusCode.PERMISSION_DENIED -> VfsException(VfsError.PERMISSION_DENIED, null, e)
                    else -> VfsException(VfsError.GENERIC, e.message ?: "SFTP", e)
                }
            } catch (e: java.io.IOException) {
                closeQuietly()
                throw friendly(e)
            }
        }
    }

    private fun RemoteResourceInfo.toEntry(): VfsEntry = VfsEntry(
        name = name,
        path = VPath.normalize(path),
        isDirectory = isDirectory,
        size = if (isDirectory) 0 else attributes.size,
        lastModified = attributes.mtime * 1000L,
    )

    override suspend fun list(path: String): List<VfsEntry> = io { c ->
        c.ls(VPath.normalize(path)).filter { it.name != "." && it.name != ".." }.map { info ->
            if (info.attributes.type == FileMode.Type.SYMLINK) {
                val target = runCatching { c.stat(info.path) }.getOrNull()
                VfsEntry(
                    name = info.name,
                    path = VPath.normalize(info.path),
                    isDirectory = target?.type == FileMode.Type.DIRECTORY,
                    size = target?.size ?: 0,
                    lastModified = (target?.mtime ?: 0) * 1000L,
                )
            } else info.toEntry()
        }
    }

    override suspend fun stat(path: String): VfsEntry? = io { c ->
        val p = VPath.normalize(path)
        val attrs = c.statExistence(p) ?: return@io null
        VfsEntry(
            name = if (p == "/") "/" else VPath.name(p),
            path = p,
            isDirectory = attrs.type == FileMode.Type.DIRECTORY,
            size = attrs.size,
            lastModified = attrs.mtime * 1000L,
        )
    }

    override suspend fun openRead(path: String): InputStream = io { c ->
        val rf = c.open(VPath.normalize(path), EnumSet.of(OpenMode.READ))
        val stream = rf.RemoteFileInputStream()
        object : FilterInputStream(stream) {
            override fun close() {
                runCatching { super.close() }
                rf.close()
            }
        }
    }

    override suspend fun openWrite(path: String): OutputStream = io { c ->
        val rf = c.open(VPath.normalize(path), EnumSet.of(OpenMode.WRITE, OpenMode.CREAT, OpenMode.TRUNC))
        val stream = rf.RemoteFileOutputStream(0, 8)
        object : FilterOutputStream(stream) {
            override fun write(b: ByteArray, off: Int, len: Int) {
                // Feed the SFTP engine in packet-sized chunks to keep the SSH window flowing.
                var o = off
                val end = off + len
                while (o < end) {
                    val n = minOf(32 * 1024, end - o)
                    out.write(b, o, n)
                    o += n
                }
            }
            override fun close() {
                runCatching { super.close() }
                rf.close()
            }
        }
    }

    override suspend fun mkdir(path: String) = io { c -> c.mkdir(VPath.normalize(path)) }

    override suspend fun delete(path: String) = io { c -> deleteRecursive(c, VPath.normalize(path)) }

    private fun deleteRecursive(c: SFTPClient, path: String) {
        val attrs = c.lstat(path)
        if (attrs.type == FileMode.Type.DIRECTORY) {
            for (child in c.ls(path)) {
                if (child.name == "." || child.name == "..") continue
                deleteRecursive(c, child.path)
            }
            c.rmdir(path)
        } else {
            c.rm(path)
        }
    }

    override suspend fun rename(from: String, to: String) = io { c ->
        c.rename(VPath.normalize(from), VPath.normalize(to))
    }

    private fun closeQuietly() {
        runCatching { sftp?.close() }
        runCatching { ssh?.disconnect() }
        sftp = null
        ssh = null
    }

    override fun close() = closeQuietly()
}
