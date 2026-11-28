package it.ervisio.files.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import it.ervisio.files.R
import it.ervisio.files.domain.FileTemplate
import it.ervisio.files.domain.Format
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import it.ervisio.files.vfs.archive.ArchiveFormat

/** Validates a file name against the names already present; returns a message or null. */
@Composable
fun nameError(name: String, existing: Set<String>, original: String? = null): String? = when {
    name.isEmpty() -> null
    !VPath.isValidName(name) -> stringResource(R.string.err_invalid_name)
    name != original && name in existing -> stringResource(R.string.err_exists)
    else -> null
}

@Composable
fun TextInputDialog(
    title: String,
    initial: String = "",
    label: String = stringResource(R.string.name),
    confirm: String = stringResource(R.string.ok),
    selection: TextRange = TextRange(0, initial.length),
    keyboardType: KeyboardType = KeyboardType.Text,
    validate: @Composable (String) -> String? = { null },
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(initial, selection)) }
    val focus = remember { FocusRequester() }
    val error = validate(value.text.trim())
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value, onValueChange = { value = it }, label = { Text(label) }, singleLine = true,
                isError = error != null, supportingText = error?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(enabled = value.text.isNotBlank() && error == null, onClick = { onConfirm(value.text.trim()) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Rename dialog. When extensions are hidden only the base name is edited and the extension is kept;
 * otherwise the whole name is editable with the base name pre-selected.
 */
@Composable
fun RenameDialog(entry: VfsEntry, existing: Set<String>, showExtensions: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val hasExt = !entry.isDirectory && entry.name.contains('.') && !entry.name.startsWith('.')
    val ext = if (hasExt) "." + entry.name.substringAfterLast('.') else ""
    val editable = if (showExtensions || !hasExt) entry.name else entry.name.removeSuffix(ext)
    val selEnd = if (showExtensions && hasExt) entry.name.length - ext.length else editable.length
    TextInputDialog(
        title = stringResource(R.string.rename),
        initial = editable,
        selection = TextRange(0, selEnd),
        confirm = stringResource(R.string.rename),
        validate = { n -> nameError(if (showExtensions || !hasExt) n else n + ext, existing, entry.name) },
        onDismiss = onDismiss,
        onConfirm = { n -> onConfirm(if (showExtensions || !hasExt) n else n + ext) },
    )
}

fun FileTemplate.labelRes() = when (this) {
    FileTemplate.TEXT -> R.string.template_text
    FileTemplate.MARKDOWN -> R.string.template_markdown
    FileTemplate.JSON -> R.string.template_json
    FileTemplate.HTML -> R.string.template_html
    FileTemplate.CSV -> R.string.template_csv
    FileTemplate.EMPTY -> R.string.template_empty
}

/** "New file": name, template and whether to open it in the editor right away. */
@Composable
fun NewFileDialog(existing: Set<String>, onDismiss: () -> Unit, onConfirm: (name: String, template: FileTemplate) -> Unit) {
    var template by remember { mutableStateOf(FileTemplate.TEXT) }
    var name by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val finalName = template.fileName(name)
    val error = if (name.isBlank()) null else nameError(finalName, existing)
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_file)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FileTemplate.entries.forEach { t ->
                        FilterChip(selected = template == t, onClick = { template = t }, label = { Text(stringResource(t.labelRes())) })
                    }
                }
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(stringResource(if (template == FileTemplate.EMPTY) R.string.name_with_extension else R.string.name)) },
                    singleLine = true, isError = error != null,
                    supportingText = { Text(error ?: if (name.isNotBlank()) finalName else stringResource(R.string.new_file_hint)) },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank() && error == null, onClick = { onConfirm(finalName, template) }) { Text(stringResource(R.string.create)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Compression options: archive name, format and optional password (zip only). */
@Composable
fun CompressDialog(defaultName: String, existing: Set<String>, onDismiss: () -> Unit, onConfirm: (fileName: String, ArchiveFormat, String?) -> Unit) {
    val formats = ArchiveFormat.entries.filter { it.canCreate }
    var format by remember { mutableStateOf(ArchiveFormat.ZIP) }
    var name by remember { mutableStateOf(defaultName) }
    var password by remember { mutableStateOf("") }
    val fileName = name.trim() + "." + format.primaryExtension
    val error = nameError(fileName, existing)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.compress)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    formats.forEachIndexed { i, f ->
                        SegmentedButton(selected = format == f, onClick = { format = f }, shape = SegmentedButtonDefaults.itemShape(i, formats.size)) {
                            Text(f.primaryExtension)
                        }
                    }
                }
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.archive_name)) },
                    singleLine = true, isError = error != null, supportingText = { Text(error ?: fileName) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (format.supportsPassword) OutlinedTextField(
                    value = password, onValueChange = { password = it },
                    label = { Text(stringResource(R.string.password_optional)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    supportingText = { Text(stringResource(R.string.password_aes_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                ) else Text(stringResource(R.string.password_zip_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && error == null, onClick = {
                onConfirm(fileName, format, password.takeIf { format.supportsPassword && it.isNotEmpty() })
            }) { Text(stringResource(R.string.compress)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun PasswordDialog(title: String, wrong: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var pw by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = pw, onValueChange = { pw = it }, label = { Text(stringResource(R.string.password)) }, singleLine = true,
                isError = wrong, supportingText = if (wrong) { { Text(stringResource(R.string.err_wrong_password)) } } else null,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(enabled = pw.isNotEmpty(), onClick = { onConfirm(pw) }) { Text(stringResource(R.string.open)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ConfirmDialog(title: String, message: String, confirm: String, destructive: Boolean = false, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirm, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun PropertiesDialog(entry: VfsEntry, location: String, folderSize: Long?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(entry.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Prop(stringResource(R.string.prop_type), if (entry.isDirectory) stringResource(R.string.folder) else entry.extension.uppercase().ifEmpty { stringResource(R.string.file) })
                Prop(
                    stringResource(R.string.prop_size),
                    if (entry.isDirectory) folderSize?.let { Format.size(it) } ?: stringResource(R.string.calculating)
                    else stringResource(R.string.size_bytes, Format.size(entry.size), "%,d".format(entry.size)),
                )
                Prop(stringResource(R.string.prop_location), location)
                if (entry.lastModified > 0) Prop(stringResource(R.string.sort_modified), Format.dateTime(entry.lastModified))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun Prop(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun ProgressDialog(title: String, progress: Float?, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(title) },
        text = {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}
