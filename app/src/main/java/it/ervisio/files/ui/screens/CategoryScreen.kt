package it.ervisio.files.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import it.ervisio.files.data.ViewMode
import it.ervisio.files.domain.AppInfo
import it.ervisio.files.domain.Category
import it.ervisio.files.domain.Format
import it.ervisio.files.domain.Location
import it.ervisio.files.domain.Sorting
import it.ervisio.files.ui.AppStateViewModel
import it.ervisio.files.ui.ClipboardContent
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.components.ConfirmDialog
import it.ervisio.files.ui.components.EmptyState
import it.ervisio.files.ui.components.FileGridCell
import it.ervisio.files.ui.components.FileRow
import it.ervisio.files.vfs.LocalFileProvider
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryScreen(
    category: Category,
    appState: AppStateViewModel,
    onBack: () -> Unit,
    openFile: (String, VfsEntry) -> Unit,
    shareFiles: (List<Location>) -> Unit,
) {
    val c = LocalContainer.current
    val settings by c.settings.settings.collectAsState(initial = it.ervisio.files.data.Settings())
    var items by remember { mutableStateOf<List<VfsEntry>?>(null) }
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    suspend fun load() {
        if (category == Category.APPS) apps = withContext(Dispatchers.IO) { c.media.userApps() }
        else items = c.media.category(category)
    }
    LaunchedEffect(category) {
        load()
        c.transfers.completed.collect { load() }
    }
    val sorted = items?.let { Sorting.sort(it.filter { e -> settings.showHidden || !e.isHidden }, settings.sortBy, settings.sortAscending, false) }

    Scaffold(
        topBar = {
            if (selection.isNotEmpty()) TopAppBar(
                title = { Text("${selection.size} selezionati") },
                navigationIcon = { IconButton(onClick = { selection = emptySet() }) { Icon(Icons.Filled.Close, "Annulla selezione") } },
                actions = {
                    val locs = selection.map { Location(LocalFileProvider.ID, it) }
                    IconButton(onClick = { shareFiles(locs); selection = emptySet() }) { Icon(Icons.Outlined.Share, "Condividi") }
                    IconButton(onClick = { appState.clipboard = ClipboardContent(locs, false); selection = emptySet(); appState.toast("Apri una cartella e incolla") }) { Icon(Icons.Outlined.ContentCopy, "Copia") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Elimina") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Altre opzioni") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Sposta") }, onClick = { menu = false; appState.clipboard = ClipboardContent(locs, true); selection = emptySet(); appState.toast("Apri una cartella e sposta") })
                            DropdownMenuItem(text = { Text("Seleziona tutto") }, onClick = { menu = false; selection = sorted.orEmpty().map { it.path }.toSet() })
                        }
                    }
                },
            ) else TopAppBar(
                title = { Text(category.label) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
            )
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            if (category == Category.APPS) {
                val list = apps
                if (list == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                else if (list.isEmpty()) EmptyState(Icons.Outlined.Inbox, "Nessuna app installata")
                else LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(list, key = { it.packageName }) { app -> AppRow(app, onUninstall = {
                        context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }, onBackup = {
                        scope.launch {
                            val dl = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                            val target = File(dl, "${app.label.replace(Regex("[^A-Za-z0-9 ._-]"), "_")}.apk")
                            runCatching { withContext(Dispatchers.IO) { File(app.apkPath).copyTo(target, overwrite = true) } }
                                .onSuccess { appState.toast("APK salvato in Download") }
                                .onFailure { appState.toast("Impossibile salvare l'APK") }
                        }
                    }) }
                }
            } else {
                val list = sorted
                if (list == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                else if (list.isEmpty()) EmptyState(Icons.Outlined.Inbox, "Nessun file in ${category.label}")
                else if (category == Category.IMAGES || category == Category.VIDEOS || settings.viewMode == ViewMode.GRID) {
                    LazyVerticalGrid(columns = GridCells.Adaptive(112.dp), contentPadding = PaddingValues(8.dp)) {
                        items(list, key = { it.path }) { e ->
                            FileGridCell(e, File(e.path), e.path in selection,
                                onClick = { if (selection.isNotEmpty()) selection = selection.toggle(e.path) else openFile(LocalFileProvider.ID, e) },
                                onLongClick = { selection = selection.toggle(e.path) })
                        }
                    }
                } else LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(list, key = { it.path }) { e ->
                        FileRow(e, File(e.path), e.path in selection,
                            onClick = { if (selection.isNotEmpty()) selection = selection.toggle(e.path) else openFile(LocalFileProvider.ID, e) },
                            onLongClick = { selection = selection.toggle(e.path) })
                    }
                }
            }
        }
    }
    if (confirmDelete) ConfirmDialog(
        "Eliminare ${selection.size} file?", "I file verranno eliminati definitivamente dal dispositivo.", "Elimina", destructive = true,
        onDismiss = { confirmDelete = false },
        onConfirm = {
            c.transfers.delete(selection.map { Location(LocalFileProvider.ID, it) }); selection = emptySet(); confirmDelete = false
        },
    )
}

private fun Set<String>.toggle(p: String) = if (p in this) this - p else this + p

@Composable
private fun AppRow(app: AppInfo, onUninstall: () -> Unit, onBackup: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val entry = VfsEntry(app.label, app.apkPath, false, app.size, app.installed)
    FileRow(
        entry, null, false,
        subtitle = "${Format.size(app.size)} · ${app.packageName}",
        onClick = { menu = true }, onLongClick = { menu = true },
        leading = app.icon?.let { d -> { Image(remember(d) { d.toBitmap(96, 96).asImageBitmap() }, null, Modifier.size(44.dp)) } },
        trailing = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Opzioni per ${app.label}") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Disinstalla") }, onClick = { menu = false; onUninstall() })
                    DropdownMenuItem(text = { Text("Salva APK in Download") }, onClick = { menu = false; onBackup() })
                }
            }
        },
    )
}
