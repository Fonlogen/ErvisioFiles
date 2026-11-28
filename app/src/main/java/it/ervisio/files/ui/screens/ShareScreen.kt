package it.ervisio.files.ui.screens

import it.ervisio.files.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import android.app.Application
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import it.ervisio.files.ErvisioApp
import it.ervisio.files.domain.Format
import it.ervisio.files.domain.Location
import it.ervisio.files.share.LanShareServer
import it.ervisio.files.share.Qr
import it.ervisio.files.ui.AppStateViewModel
import it.ervisio.files.ui.FileOpener
import it.ervisio.files.ui.components.SectionHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ShareViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as ErvisioApp).container
    var files by mutableStateOf<List<File>>(emptyList())
        private set
    var server by mutableStateOf<LanShareServer?>(null)
        private set
    var url by mutableStateOf<String?>(null)
        private set
    var received by mutableStateOf<List<File>>(emptyList())
        private set
    var error by mutableStateOf<Int?>(null)
    var errorDetail by mutableStateOf<String?>(null)
    private val stagingDir = File(app.cacheDir, "lanshare")
    val receiveDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Ervisio Files")

    fun addLocations(locations: List<Location>) {
        val local = locations.mapNotNull { container.registry.get(it.sourceId).localFile(it.path) }.filter { it.isFile }
        files = (files + local).distinctBy { it.absolutePath }
        restartIfRunning()
    }

    fun addUris(uris: List<Uri>) = viewModelScope.launch {
        val resolver = getApplication<Application>().contentResolver
        val copied = withContext(Dispatchers.IO) {
            stagingDir.mkdirs()
            uris.mapNotNull { uri ->
                runCatching {
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    } ?: "file"
                    val target = File(stagingDir, name)
                    resolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
                    target
                }.getOrNull()
            }
        }
        files = (files + copied).distinctBy { it.absolutePath }
        restartIfRunning()
    }

    fun remove(f: File) {
        files = files - f
        restartIfRunning()
    }

    fun start() {
        stop()
        val s = LanShareServer(files, receiveDir, onReceived = { f -> received = received + f })
        try {
            s.start(5000, false)
            server = s
            val ip = LanShareServer.localIpAddress()
            if (ip == null) {
                error = R.string.share_need_wifi
                s.stop(); server = null
            } else {
                url = s.url(ip); error = null; errorDetail = null
            }
        } catch (e: Exception) {
            error = R.string.share_start_failed; errorDetail = e.message
        }
    }

    fun stop() {
        server?.stop()
        server = null
        url = null
    }

    private fun restartIfRunning() { if (server != null) start() }

    override fun onCleared() {
        stop()
        stagingDir.deleteRecursively()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareScreen(appState: AppStateViewModel) {
    val activity = LocalContext.current as ComponentActivity
    val vm: ShareViewModel = viewModel(viewModelStoreOwner = activity)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) vm.addUris(uris) }

    LaunchedEffect(appState.pendingLanShare) {
        if (appState.pendingLanShare.isNotEmpty()) {
            vm.addLocations(appState.pendingLanShare)
            appState.pendingLanShare = emptyList()
            if (vm.server == null) vm.start()
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_share)) }) }) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                GroupCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            TonalIcon(Icons.Outlined.Wifi)
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.share_wifi), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(R.string.share_wifi_desc),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        val url = vm.url
                        if (url != null) {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { QrCode(url) }
                            Text(stringResource(R.string.share_scan), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(url, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.primary)
                            Text(stringResource(R.string.share_received_in), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedButton(onClick = vm::stop, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.share_stop)) }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.choose_files)) }
                                Button(onClick = vm::start, modifier = Modifier.weight(1f)) { Text(stringResource(if (vm.files.isEmpty()) R.string.receive_files else R.string.start)) }
                            }
                        }
                        vm.error?.let { Text(stringResource(it) + (vm.errorDetail?.let { d -> ": $d" } ?: ""), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
            if (vm.files.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.files_to_send, vm.files.size), action = {
                    if (vm.url != null) FilledTonalButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.add)) }
                }) }
                items(vm.files, key = { it.absolutePath }) { f ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(start = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            Text(f.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                            Text(Format.size(f.length()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { vm.remove(f) }) { Icon(Icons.Outlined.Close, stringResource(R.string.remove_item, f.name)) }
                    }
                }
                item {
                    OutlinedButton(onClick = { FileOpener.share(activity, vm.files) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)); Text("  " + stringResource(R.string.send_other_apps))
                    }
                }
            }
            if (vm.received.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.received)) }
                items(vm.received, key = { "r" + it.absolutePath }) { f ->
                    Text("${f.name} · ${Format.size(f.length())}", modifier = Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun QrCode(text: String, size: androidx.compose.ui.unit.Dp = 220.dp) {
    val matrix = remember(text) { Qr.matrix(text, 256) }
    val desc = stringResource(R.string.qr_for, text)
    Box(Modifier.size(size).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(12.dp)) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = desc }) {
            val n = matrix.size
            val cell = this.size.width / n
            for (y in 0 until n) for (x in 0 until n) if (matrix[y][x]) {
                drawRect(Color(0xFF181D17), Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
            }
        }
    }
}
