package it.ervisio.files.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.R
import it.ervisio.files.ui.components.errorText
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import it.ervisio.files.vfs.NetworkConnection
import it.ervisio.files.vfs.Protocol
import it.ervisio.files.vfs.VPath
import kotlinx.coroutines.launch

private sealed interface TestResult {
    data object Running : TestResult
    data class Ok(val count: Int) : TestResult
    data class Failed(val error: Throwable) : TestResult
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionEditScreen(connectionId: String?, onBack: () -> Unit, onSaved: (NetworkConnection) -> Unit) {
    val c = LocalContainer.current
    val existing = remember { connectionId?.let { c.connections.get(it) } }
    var conn by remember { mutableStateOf(existing ?: NetworkConnection(id = "", name = "", protocol = Protocol.SMB, host = "")) }
    var portText by remember { mutableStateOf(conn.port.toString()) }
    var showPassword by remember { mutableStateOf(false) }
    var test by remember { mutableStateOf<TestResult?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    var pendingFingerprint by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    fun current(): NetworkConnection {
        val port = portText.toIntOrNull() ?: -1
        return conn.copy(
            name = conn.name.trim().ifEmpty { conn.host.trim() },
            host = conn.host.trim(),
            port = port,
            share = conn.share.trim().trim('/'),
            path = VPath.normalize(conn.path),
            hostKeyFingerprint = pendingFingerprint ?: conn.hostKeyFingerprint,
        )
    }

    fun setProtocol(p: Protocol) {
        val defaultPort = if (p == Protocol.WEBDAV) (if (conn.useTls) 443 else 80) else p.defaultPort
        conn = conn.copy(protocol = p, port = defaultPort)
        portText = defaultPort.toString()
        test = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (existing == null) R.string.new_location else R.string.edit_location)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    IconButton(onClick = {
                        val text = clipboard.getText()?.text ?: return@IconButton
                        NetworkConnection.fromUrl(text)?.let { parsed ->
                            conn = parsed.copy(id = conn.id, name = conn.name.ifBlank { parsed.name })
                            portText = parsed.port.toString()
                        } ?: run { error = R.string.paste_invalid }
                    }) { Icon(Icons.Outlined.ContentPaste, stringResource(R.string.paste_address)) }
                },
            )
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            error?.let { Banner(false, stringResource(it)) }
                when (val t = test) {
                    TestResult.Running -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text(stringResource(R.string.connecting))
                    }
                    is TestResult.Ok -> Banner(true, stringResource(R.string.connection_ok) + " · " + pluralStringResource(R.plurals.items_found, t.count, t.count))
                    is TestResult.Failed -> Banner(false, errorText(t.error))
                    null -> {}
                }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                OutlinedButton(onClick = {
                    focusManager.clearFocus()
                    val cfg = current()
                    cfg.validate()?.let { error = it.messageRes(); return@OutlinedButton }
                    error = null
                    test = TestResult.Running
                    scope.launch {
                        val provider = c.registry.create(cfg.copy(id = ""), onFingerprint = { pendingFingerprint = it })
                        test = try {
                            TestResult.Ok(provider.list(cfg.path).size)
                        } catch (e: Exception) {
                            TestResult.Failed(e)
                        } finally {
                            provider.close()
                        }
                    }
                }) { Text(stringResource(R.string.test_connection)) }
                Button(onClick = {
                    focusManager.clearFocus()
                    val cfg = current()
                    cfg.validate()?.let { error = it.messageRes(); return@Button }
                    scope.launch {
                        val saved = c.connections.save(cfg)
                        c.registry.invalidate(saved.id)
                        onSaved(saved)
                    }
                }) { Text(stringResource(R.string.save)) }
            }
            }
        },
    ) { inner ->
        Column(
            Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Protocol.entries.forEachIndexed { i, p ->
                    SegmentedButton(
                        selected = conn.protocol == p, onClick = { setProtocol(p) },
                        shape = SegmentedButtonDefaults.itemShape(i, Protocol.entries.size),
                    ) { Text(p.label) }
                }
            }
            Text(
                stringResource(when (conn.protocol) {
                    Protocol.SFTP -> R.string.sftp_desc
                    Protocol.SMB -> R.string.smb_desc
                    Protocol.WEBDAV -> R.string.webdav_desc
                }),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Field(stringResource(R.string.name), conn.name, placeholder = stringResource(R.string.name_placeholder)) { conn = conn.copy(name = it) }
            if (conn.protocol == Protocol.WEBDAV) SwitchRow(stringResource(R.string.use_https), stringResource(R.string.use_https_desc), conn.useTls) { tls ->
                conn = conn.copy(useTls = tls)
                if (portText == "443" || portText == "80") portText = if (tls) "443" else "80"
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(stringResource(R.string.host), conn.host, placeholder = stringResource(R.string.host_placeholder), keyboard = KeyboardType.Uri, modifier = Modifier.weight(1f)) { conn = conn.copy(host = it) }
                Field(stringResource(R.string.port), portText, keyboard = KeyboardType.Number, modifier = Modifier.size(width = 104.dp, height = 64.dp)) { portText = it.filter(Char::isDigit).take(5) }
            }
            if (conn.protocol == Protocol.SMB) Field(stringResource(R.string.share_name), conn.share, placeholder = stringResource(R.string.share_placeholder)) { conn = conn.copy(share = it) }
            Field(
                stringResource(R.string.path), conn.path,
                placeholder = if (conn.protocol == Protocol.WEBDAV) "/remote.php/dav/files/user" else "/",
                keyboard = KeyboardType.Uri,
            ) { conn = conn.copy(path = it) }
            if (conn.protocol == Protocol.SMB) Field(stringResource(R.string.domain_optional), conn.domain, placeholder = "WORKGROUP") { conn = conn.copy(domain = it) }
            Field(stringResource(if (conn.protocol == Protocol.SFTP) R.string.username else R.string.username_guest), conn.username) { conn = conn.copy(username = it) }
            OutlinedTextField(
                value = conn.password, onValueChange = { conn = conn.copy(password = it) },
                label = { Text(stringResource(if (conn.protocol == Protocol.SFTP && conn.privateKey.isNotBlank()) R.string.key_passphrase else R.string.password)) },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, stringResource(if (showPassword) R.string.hide_password else R.string.show_password))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (conn.protocol == Protocol.SFTP) {
                OutlinedTextField(
                    value = conn.privateKey, onValueChange = { conn = conn.copy(privateKey = it) },
                    label = { Text(stringResource(R.string.private_key_optional)) },
                    placeholder = { Text("-----BEGIN OPENSSH PRIVATE KEY-----") },
                    minLines = 2, maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (conn.hostKeyFingerprint.isNotBlank() || pendingFingerprint != null) {
                    Text(
                        stringResource(R.string.trusted_fingerprint, pendingFingerprint ?: conn.hostKeyFingerprint),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (conn.protocol == Protocol.WEBDAV && conn.useTls) SwitchRow(
                stringResource(R.string.allow_insecure), stringResource(R.string.allow_insecure_desc), conn.allowInsecureTls,
            ) { conn = conn.copy(allowInsecureTls = it) }
            SwitchRow(stringResource(R.string.show_in_browse), stringResource(R.string.show_in_browse_desc), conn.showInBrowse) { conn = conn.copy(showInBrowse = it) }

            Spacer(Modifier.size(8.dp))
        }
    }
}

@Composable
private fun Field(
    label: String, value: String, placeholder: String? = null, keyboard: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = modifier,
    )
}

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Banner(ok: Boolean, text: String) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(16.dp), color = if (ok) cs.primaryContainer else cs.errorContainer, contentColor = if (ok) cs.onPrimaryContainer else cs.onErrorContainer) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(if (ok) Icons.Filled.Check else Icons.Filled.ErrorOutline, null)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun NetworkConnection.Invalid.messageRes(): Int = when (this) {
    NetworkConnection.Invalid.NAME -> R.string.invalid_name
    NetworkConnection.Invalid.HOST -> R.string.invalid_host_empty
    NetworkConnection.Invalid.HOST_FORMAT -> R.string.invalid_host
    NetworkConnection.Invalid.PORT -> R.string.invalid_port
    NetworkConnection.Invalid.SHARE -> R.string.invalid_share
    NetworkConnection.Invalid.USERNAME -> R.string.invalid_username
}
