package it.ervisio.files.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ervisio.files.R
import it.ervisio.files.ui.AppStateViewModel
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.components.ConfirmDialog
import it.ervisio.files.ui.components.errorText
import it.ervisio.files.vfs.VPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_EDIT_BYTES = 5L shl 20

/** Plain text editor working on any provider (local, safe folder or network). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(sourceId: String, path: String, appState: AppStateViewModel, onBack: () -> Unit) {
    val c = LocalContainer.current
    val provider = remember { runCatching { c.registry.get(sourceId) }.getOrNull() }
    var value by remember { mutableStateOf<TextFieldValue?>(null) }
    var saved by remember { mutableStateOf("") }
    var loadError by remember { mutableStateOf<Throwable?>(null) }
    var saving by remember { mutableStateOf(false) }
    var wrap by remember { mutableStateOf(true) }
    var confirmExit by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val dirty = value != null && value!!.text != saved

    LaunchedEffect(path) {
        try {
            val p = provider ?: error("missing provider")
            val size = p.stat(path)?.size ?: 0
            if (size > MAX_EDIT_BYTES) throw IllegalStateException("> 5 MB")
            val text = withContext(Dispatchers.IO) { p.openRead(path).use { String(it.readBytes(), Charsets.UTF_8) } }
            saved = text
            value = TextFieldValue(text)
        } catch (e: Exception) {
            loadError = e
        }
    }

    fun save(then: () -> Unit = {}) {
        val text = value?.text ?: return
        saving = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { provider!!.openWrite(path).use { it.write(text.toByteArray(Charsets.UTF_8)) } } }
                .onSuccess { saved = text; appState.toast(R.string.saved); then() }
                .onFailure { appState.toastError(it) }
            saving = false
        }
    }

    BackHandler(enabled = dirty) { confirmExit = true }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text((if (dirty) "• " else "") + VPath.name(path), maxLines = 1) },
            navigationIcon = { IconButton(onClick = { if (dirty) confirmExit = true else onBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            actions = {
                IconToggleButton(checked = wrap, onCheckedChange = { wrap = it }) { Icon(Icons.AutoMirrored.Filled.WrapText, stringResource(R.string.word_wrap)) }
                if (saving) CircularProgressIndicator(Modifier.padding(12.dp).padding(end = 4.dp))
                else IconButton(enabled = dirty, onClick = { save() }) { Icon(Icons.Outlined.Save, stringResource(R.string.save)) }
            },
        )
    }) { inner ->
        Box(Modifier.fillMaxSize().padding(inner).imePadding()) {
            val v = value
            when {
                loadError != null -> Text(errorText(loadError), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(24.dp))
                v == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                else -> {
                    val base = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    BasicTextField(
                        value = v, onValueChange = { value = it },
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = (if (wrap) base else base.horizontalScroll(rememberScrollState())).padding(16.dp),
                    )
                }
            }
        }
    }
    if (confirmExit) ConfirmDialog(
        stringResource(R.string.unsaved_title), stringResource(R.string.unsaved_message), stringResource(R.string.discard), destructive = true,
        onDismiss = { confirmExit = false },
        onConfirm = { confirmExit = false; onBack() },
    )
}
