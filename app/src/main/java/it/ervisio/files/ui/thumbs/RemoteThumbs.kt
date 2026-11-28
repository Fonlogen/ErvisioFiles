package it.ervisio.files.ui.thumbs

import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import it.ervisio.files.data.ProviderRegistry
import it.ervisio.files.domain.FileKind
import it.ervisio.files.domain.FileTypes
import it.ervisio.files.vfs.VPath
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okio.Path.Companion.toOkioPath
import java.io.File
import java.security.MessageDigest

/** Coil model asking for the thumbnail of a file on a network location. */
data class RemoteThumb(val sourceId: String, val path: String, val size: Long, val lastModified: Long)

/**
 * Downloads remote images (up to 20 MB) or the first 24 MB of a video into a disk cache,
 * so that Coil (and its video frame decoder) can build a thumbnail.
 */
class RemoteThumbFetcher(
    private val data: RemoteThumb,
    private val registry: ProviderRegistry,
    private val cacheDir: File,
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val kind = FileTypes.kindOf(VPath.name(data.path))
        val limit = when (kind) {
            FileKind.IMAGE -> if (data.size in 1..MAX_IMAGE) data.size else return null
            FileKind.VIDEO -> VIDEO_PREFIX
            else -> return null
        }
        val key = MessageDigest.getInstance("SHA-1")
            .digest("${data.sourceId}|${data.path}|${data.size}|${data.lastModified}".toByteArray())
            .joinToString("") { "%02x".format(it) }
        val file = File(cacheDir, key + "." + VPath.name(data.path).substringAfterLast('.', "bin"))
        if (!file.exists()) {
            permits.withPermit {
                if (!file.exists()) {
                    cacheDir.mkdirs()
                    val tmp = File(cacheDir, "$key.part")
                    registry.get(data.sourceId).openRead(data.path).use { input ->
                        tmp.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var total = 0L
                            while (total < limit) {
                                val n = input.read(buf, 0, minOf(buf.size.toLong(), limit - total).toInt())
                                if (n < 0) break
                                out.write(buf, 0, n)
                                total += n
                            }
                        }
                    }
                    tmp.renameTo(file)
                }
            }
        }
        return SourceResult(
            source = ImageSource(file.toOkioPath()),
            mimeType = FileTypes.mimeOf(data.path),
            dataSource = DataSource.NETWORK,
        )
    }

    class Factory(private val registry: ProviderRegistry, private val cacheDir: File) : Fetcher.Factory<RemoteThumb> {
        override fun create(data: RemoteThumb, options: Options, imageLoader: ImageLoader): Fetcher =
            RemoteThumbFetcher(data, registry, cacheDir)
    }

    companion object {
        private const val MAX_IMAGE = 20L shl 20
        private const val VIDEO_PREFIX = 24L shl 20
        /** Limits concurrent downloads so browsing a large folder does not saturate the server. */
        private val permits = Semaphore(3)
    }
}
