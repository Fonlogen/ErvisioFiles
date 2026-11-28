package it.ervisio.files.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import it.ervisio.files.domain.FileKind
import it.ervisio.files.domain.FileTypes
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.Routes
import it.ervisio.files.ui.components.EmptyState
import it.ervisio.files.ui.components.FileRow
import it.ervisio.files.vfs.LocalFileProvider
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.delay
import java.io.File

private enum class KindFilter(val label: String, val kinds: Set<FileKind>) {
    ALL("Tutti", emptySet()),
    IMAGES("Immagini", setOf(FileKind.IMAGE)),
    VIDEOS("Video", setOf(FileKind.VIDEO)),
    AUDIO("Audio", setOf(FileKind.AUDIO)),
    DOCS("Documenti", setOf(FileKind.DOCUMENT, FileKind.PDF, FileKind.TEXT)),
    FOLDERS("Cartelle", setOf(FileKind.FOLDER)),
}

@Composable
fun SearchScreen(onBack: () -> Unit, navigate: (String) -> Unit, openFile: (String, VfsEntry) -> Unit) {
    val c = LocalContainer.current
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(KindFilter.ALL) }
    var results by remember { mutableStateOf<List<VfsEntry>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        if (query.length < 2) { results = emptyList(); return@LaunchedEffect }
        delay(300)
        searching = true
        results = c.media.search(query)
        searching = false
    }
    val shown = if (filter == KindFilter.ALL) results else results.filter { FileTypes.kindOf(it) in filter.kinds }

    Scaffold(topBar = {
        Column(Modifier.padding(top = 8.dp)) {
            Row(Modifier.padding(horizontal = 8.dp)) {
                TextField(
                    value = query, onValueChange = { query = it },
                    placeholder = { Text("Cerca file e cartelle") },
                    singleLine = true,
                    leadingIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Cancella") } },
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KindFilter.entries.forEach { f -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) }) }
            }
            if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            if (query.length >= 2 && !searching && shown.isEmpty()) EmptyState(Icons.Outlined.SearchOff, "Nessun risultato per \"$query\"")
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(shown, key = { it.path }) { e ->
                    FileRow(
                        e, File(e.path), false,
                        subtitle = VPath.parent(e.path).removePrefix(c.media.primaryRoot().absolutePath).ifEmpty { "/" },
                        onClick = { if (e.isDirectory) navigate(Routes.folder(LocalFileProvider.ID, e.path)) else openFile(LocalFileProvider.ID, e) },
                        onLongClick = { navigate(Routes.folder(LocalFileProvider.ID, VPath.parent(e.path))) },
                    )
                }
            }
        }
    }
}
