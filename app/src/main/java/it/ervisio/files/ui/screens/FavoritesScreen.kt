package it.ervisio.files.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.res.stringResource
import it.ervisio.files.R
import it.ervisio.files.data.Settings
import it.ervisio.files.domain.FileFilter
import it.ervisio.files.domain.Location
import it.ervisio.files.domain.Sorting
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.Routes
import it.ervisio.files.ui.components.EmptyState
import it.ervisio.files.ui.components.FileRow
import it.ervisio.files.ui.components.FilterBar
import it.ervisio.files.ui.components.thumbModel
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(actions: FolderActions) {
    val c = LocalContainer.current
    val favs by c.settings.favorites.collectAsState(initial = emptySet())
    val settings by c.settings.settings.collectAsState(initial = Settings())
    var entries by remember { mutableStateOf<List<Pair<String, VfsEntry>>>(emptyList()) }
    var filter by remember { mutableStateOf(FileFilter()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(favs) {
        entries = favs.mapNotNull { key ->
            val src = key.substringBefore('|')
            val path = key.substringAfter('|')
            val provider = runCatching { c.registry.get(src) }.getOrNull() ?: return@mapNotNull null
            // Remote servers may be offline: fall back to a guess after a short timeout.
            val e = if (!provider.isRemote) provider.stat(path)
            else withTimeoutOrNull(3000) { runCatching { provider.stat(path) }.getOrNull() }
                ?: VfsEntry(VPath.name(path), path, isDirectory = !VPath.name(path).contains('.'), 0, 0)
            e?.let { src to it }
        }
    }
    val byPath = entries.associate { it.second.path to it.first }
    val shown = Sorting.sort(filter.apply(entries.map { it.second }), settings.sortBy, settings.sortAscending, settings.foldersFirst)
    Scaffold(topBar = {
        Column {
            TopAppBar(title = { Text(stringResource(R.string.favorites)) }, navigationIcon = { IconButton(onClick = actions.onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } })
            if (entries.isNotEmpty()) FilterBar(settings.sortBy, settings.sortAscending, { by, asc -> scope.launch { c.settings.setSort(by, asc) } }, filter, { filter = it })
        }
    }) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            if (shown.isEmpty()) EmptyState(Icons.Outlined.StarOutline, stringResource(if (filter.isActive) R.string.no_results else R.string.no_favorites), if (filter.isActive) null else stringResource(R.string.no_favorites_hint))
            LazyColumn(contentPadding = PaddingValues()) {
                items(shown, key = { (byPath[it.path] ?: "") + it.path }) { e ->
                    val src = byPath[e.path] ?: return@items
                    val provider = runCatching { c.registry.get(src) }.getOrNull()
                    val open = { if (e.isDirectory) actions.navigate(Routes.folder(src, e.path)) else actions.openFile(src, e) }
                    FileRow(
                        e, thumbModel(e, provider?.localFile(e.path), src), false, favorite = true,
                        subtitle = (if (src == it.ervisio.files.vfs.LocalFileProvider.ID) "" else c.registry.displayName(src) + " · ") + VPath.parent(e.path),
                        onClick = open, onLongClick = {},
                        menu = { close ->
                            DropdownMenuItem(text = { Text(stringResource(R.string.open)) }, onClick = { close(); open() })
                            DropdownMenuItem(text = { Text(stringResource(R.string.open_folder)) }, onClick = { close(); actions.navigate(Routes.folder(src, VPath.parent(e.path))) })
                            if (!e.isDirectory) DropdownMenuItem(text = { Text(stringResource(R.string.share)) }, onClick = { close(); actions.shareFiles(listOf(Location(src, e.path))) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.remove_favorite)) }, onClick = { close(); scope.launch { c.settings.toggleFavorite(src, e.path) } })
                        },
                    )
                }
            }
        }
    }
}
