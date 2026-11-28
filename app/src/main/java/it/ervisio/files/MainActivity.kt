package it.ervisio.files

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import it.ervisio.files.data.Settings
import it.ervisio.files.domain.Location
import it.ervisio.files.ui.AppRoot
import it.ervisio.files.ui.FileOpener
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.LocalLaunchTarget
import it.ervisio.files.ui.LocalPicker
import it.ervisio.files.ui.LaunchTarget
import it.ervisio.files.ui.PickRequest
import it.ervisio.files.ui.components.FileDisplay
import it.ervisio.files.ui.components.LocalFileDisplay
import it.ervisio.files.ui.theme.ErvisioTheme
import it.ervisio.files.vfs.LocalFileProvider
import it.ervisio.files.vfs.VPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    private val container get() = (application as ErvisioApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val picker = pickRequest(intent)
        val launchTarget = if (savedInstanceState == null) launchTarget(intent) else null
        setContent {
            val settings by container.settings.settings.collectAsState(initial = Settings())
            CompositionLocalProvider(
                LocalContainer provides container,
                LocalPicker provides picker,
                LocalLaunchTarget provides launchTarget,
                LocalFileDisplay provides FileDisplay(settings.showExtensions, settings.remoteThumbnails),
            ) {
                ErvisioTheme(mode = settings.theme, accentMode = settings.accentMode, accentColor = settings.accentColor) {
                    AppRoot()
                }
            }
        }
    }

    /** Builds the picker request when another app asked us to choose files or a folder. */
    private fun pickRequest(intent: Intent?): PickRequest? {
        val action = intent?.action ?: return null
        val folder = action == ACTION_PICK_DIRECTORY
        val file = action == Intent.ACTION_GET_CONTENT || action == Intent.ACTION_PICK || action == ACTION_PICK_FILE
        if (!folder && !file) return null
        val mimes = intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.toList()
            ?: listOfNotNull(intent.type).filter { it.contains('/') }
        val multiple = intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
        return PickRequest(folder, multiple, mimes) { picked -> deliver(picked, folder, multiple) }
    }

    /** "Open with Ervisio Files" from other apps: folders, archives, documents, media. */
    private fun launchTarget(intent: Intent?): LaunchTarget? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        val type = intent.type ?: contentResolver.getType(uri)
        if (type == "resource/folder" || type == "vnd.android.document/directory" || type == "inode/directory") {
            val path = if (uri.scheme == "file") uri.path else null
            return path?.let { LaunchTarget(Location(LocalFileProvider.ID, it), isFolder = true) }
        }
        return LaunchTarget(null, isFolder = false, uri = uri)
    }

    private fun deliver(picked: List<Location>, folder: Boolean, multiple: Boolean) {
        if (picked.isEmpty()) return
        if (folder) {
            val dir = container.registry.get(picked.first().sourceId).localFile(picked.first().path)
            if (dir == null) {
                Toast.makeText(this, R.string.pick_folder_local_only, Toast.LENGTH_LONG).show()
                return
            }
            setResult(RESULT_OK, Intent().setData(Uri.fromFile(dir)))
            finish()
            return
        }
        val chosen = if (multiple) picked else picked.take(1)
        lifecycleScope.launch {
            val files = runCatching {
                withContext(Dispatchers.IO) {
                    chosen.map { loc ->
                        container.registry.get(loc.sourceId).localFile(loc.path)?.takeIf { it.isFile }
                            ?: File(container.openCacheDir, "picked/" + loc.sourceId + VPath.normalize(loc.path)).also { target ->
                                container.transfers.download(loc, target)
                            }
                    }
                }
            }.getOrElse {
                Toast.makeText(this@MainActivity, it.message ?: getString(R.string.err_generic), Toast.LENGTH_LONG).show()
                return@launch
            }
            val uris = files.map { FileOpener.uriFor(this@MainActivity, it) }
            val result = Intent().apply {
                data = uris.first()
                if (uris.size > 1 || multiple) {
                    clipData = ClipData.newRawUri(null, uris.first()).also { clip -> uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) } }
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            setResult(RESULT_OK, result)
            finish()
        }
    }

    /** Copies a content:// URI received from another app into the cache, keeping its display name. */
    suspend fun importUri(uri: Uri): File = withContext(Dispatchers.IO) {
        if (uri.scheme == "file") return@withContext File(uri.path!!)
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }?.let { File(it).name } ?: "file"
        val dir = File(container.openCacheDir, "incoming/" + uri.hashCode().toUInt().toString(16)).apply { mkdirs() }
        val target = File(dir, name)
        contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
        target
    }

    companion object {
        const val ACTION_PICK_FILE = "org.openintents.action.PICK_FILE"
        const val ACTION_PICK_DIRECTORY = "org.openintents.action.PICK_DIRECTORY"
    }
}
