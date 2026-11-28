package it.ervisio.files.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Modifier
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.Routes
import it.ervisio.files.ui.components.EmptyState
import it.ervisio.files.ui.components.FileRow
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(onBack: () -> Unit, navigate: (String) -> Unit, openFile: (String, VfsEntry) -> Unit) {
    val c = LocalContainer.current
    val favs by c.settings.favorites.collectAsState(initial = emptySet())
    var entries by remember { mutableStateOf<List<Pair<String, VfsEntry>>>(emptyList()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(favs) {
        entries = favs.mapNotNull { key ->
            val src = key.substringBefore('|')
            val path = key.substringAfter('|')
            val provider = runCatching { c.registry.get(src) }.getOrNull()
            if (provider == null) return@mapNotNull null
            // Remote servers may be offline: fall back to a guess after a short timeout.
            val e = if (!provider.isRemote) provider.stat(path)
            else withTimeoutOrNull(3000) { runCatching { provider.stat(path) }.getOrNull() }
                ?: VfsEntry(VPath.name(path), path, isDirectory = !VPath.name(path).contains('.'), 0, 0)
            e?.let { src to it }
        }.sortedBy { it.second.name.lowercase() }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Preferiti") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } })
    }) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            if (entries.isEmpty()) EmptyState(Icons.Outlined.StarOutline, "Nessun preferito", "Tieni premuto un file o una cartella e scegli \"Aggiungi ai preferiti\"")
            LazyColumn(contentPadding = PaddingValues()) {
                items(entries, key = { it.first + it.second.path }) { (src, e) ->
                    FileRow(
                        e, c.registry.get(src).localFile(e.path), false,
                        subtitle = c.registry.displayName(src) + " · " + VPath.parent(e.path),
                        onClick = { if (e.isDirectory) navigate(Routes.folder(src, e.path)) else openFile(src, e) },
                        onLongClick = {},
                        trailing = { IconButton(onClick = { scope.launch { c.settings.toggleFavorite(src, e.path) } }) { Icon(Icons.Filled.Star, "Rimuovi dai preferiti") } },
                    )
                }
            }
        }
    }
}
