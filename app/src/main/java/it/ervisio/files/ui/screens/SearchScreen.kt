package it.ervisio.files.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import it.ervisio.files.vfs.LocalFileProvider
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun SearchScreen(actions: FolderActions) {
    val c = LocalContainer.current
    val settings by c.settings.settings.collectAsState(initial = Settings())
    var query by rememberSaveable { mutableStateOf("") }
    var filter by remember { mutableStateOf(FileFilter()) }
    var results by remember { mutableStateOf<List<VfsEntry>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        if (query.length < 2) { results = emptyList(); return@LaunchedEffect }
        delay(300)
        searching = true
        results = c.media.search(query)
        searching = false
    }
    // Keep the relevance order (folders first) unless the user picked another sort.
    val shown = Sorting.sort(filter.apply(results.filter { settings.showHidden || !it.isHidden }), settings.sortBy, settings.sortAscending, settings.foldersFirst)

    Scaffold(topBar = {
        // The search field draws its own background: pad it below the status bar.
        Column(Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(top = 8.dp)) {
            Row(Modifier.padding(horizontal = 12.dp)) {
                TextField(
                    value = query, onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    singleLine = true,
                    leadingIcon = { IconButton(onClick = actions.onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, stringResource(R.string.clear)) } },
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            FilterBar(settings.sortBy, settings.sortAscending, { by, asc -> scope.launch { c.settings.setSort(by, asc) } }, filter, { filter = it }, Modifier.padding(top = 4.dp))
            if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            if (query.length >= 2 && !searching && shown.isEmpty()) EmptyState(Icons.Outlined.SearchOff, stringResource(R.string.no_results_for, query))
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(shown, key = { it.path }) { e ->
                    val open = { if (e.isDirectory) actions.navigate(Routes.folder(LocalFileProvider.ID, e.path)) else actions.openFile(LocalFileProvider.ID, e) }
                    FileRow(
                        e, thumbModel(e, File(e.path), null), false,
                        subtitle = VPath.parent(e.path).removePrefix(c.media.primaryRoot().absolutePath).ifEmpty { "/" },
                        onClick = open,
                        onLongClick = { actions.navigate(Routes.folder(LocalFileProvider.ID, VPath.parent(e.path))) },
                        menu = { close ->
                            DropdownMenuItem(text = { Text(stringResource(R.string.open)) }, onClick = { close(); open() })
                            DropdownMenuItem(text = { Text(stringResource(R.string.open_folder)) }, onClick = { close(); actions.navigate(Routes.folder(LocalFileProvider.ID, VPath.parent(e.path))) })
                            if (!e.isDirectory) DropdownMenuItem(text = { Text(stringResource(R.string.share)) }, onClick = { close(); actions.shareFiles(listOf(Location(LocalFileProvider.ID, e.path))) })
                        },
                    )
                }
            }
        }
    }
}
