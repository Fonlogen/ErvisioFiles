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
import it.ervisio.files.vfs.NetworkConnection
import it.ervisio.files.vfs.Protocol
import it.ervisio.files.vfs.VPath
import kotlinx.coroutines.launch

private sealed interface TestResult {
    data object Running : TestResult
    data class Ok(val count: Int) : TestResult
    data class Failed(val message: String) : TestResult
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
    var error by remember { mutableStateOf<String?>(null) }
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
                title = { Text(if (existing == null) "Nuovo percorso di rete" else "Modifica percorso") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
                actions = {
                    IconButton(onClick = {
                        val text = clipboard.getText()?.text ?: return@IconButton
                        NetworkConnection.fromUrl(text)?.let { parsed ->
                            conn = parsed.copy(id = conn.id, name = conn.name.ifBlank { parsed.name })
                            portText = parsed.port.toString()
                        } ?: run { error = "Gli appunti non contengono un indirizzo valido (es. smb://nas/condivisione)" }
                    }) { Icon(Icons.Outlined.ContentPaste, "Incolla indirizzo") }
                },
            )
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            error?.let { Banner(false, it) }
                when (val t = test) {
                    TestResult.Running -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text("Connessione in corso…")
                    }
                    is TestResult.Ok -> Banner(true, "Connessione riuscita · ${t.count} ${if (t.count == 1) "elemento trovato" else "elementi trovati"}")
                    is TestResult.Failed -> Banner(false, t.message)
                    null -> {}
                }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                OutlinedButton(onClick = {
                    focusManager.clearFocus()
                    val cfg = current()
                    cfg.validate()?.let { error = it; return@OutlinedButton }
                    error = null
                    test = TestResult.Running
                    scope.launch {
                        val provider = c.registry.create(cfg.copy(id = ""), onFingerprint = { pendingFingerprint = it })
                        test = try {
                            TestResult.Ok(provider.list(cfg.path).size)
                        } catch (e: Exception) {
                            TestResult.Failed(e.message ?: "Connessione non riuscita")
                        } finally {
                            provider.close()
                        }
                    }
                }) { Text("Prova connessione") }
                Button(onClick = {
                    focusManager.clearFocus()
                    val cfg = current()
                    cfg.validate()?.let { error = it; return@Button }
                    scope.launch {
                        val saved = c.connections.save(cfg)
                        c.registry.invalidate(saved.id)
                        onSaved(saved)
                    }
                }) { Text("Salva") }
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
                when (conn.protocol) {
                    Protocol.SFTP -> "Server SSH: Linux, Raspberry Pi, VPS, NAS con SSH attivo."
                    Protocol.SMB -> "Cartelle condivise di Windows, macOS, Samba e della maggior parte dei NAS (SMB 2/3)."
                    Protocol.WEBDAV -> "Nextcloud, ownCloud, Synology, Apache/Nginx WebDAV e altri servizi cloud."
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Field("Nome", conn.name, placeholder = "Es. NAS Casa") { conn = conn.copy(name = it) }
            if (conn.protocol == Protocol.WEBDAV) SwitchRow("Usa HTTPS", "Consigliato. Disattiva solo per server nella rete locale.", conn.useTls) { tls ->
                conn = conn.copy(useTls = tls)
                if (portText == "443" || portText == "80") portText = if (tls) "443" else "80"
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Host", conn.host, placeholder = "192.168.1.20 o nas.local", keyboard = KeyboardType.Uri, modifier = Modifier.weight(1f)) { conn = conn.copy(host = it) }
                Field("Porta", portText, keyboard = KeyboardType.Number, modifier = Modifier.size(width = 104.dp, height = 64.dp)) { portText = it.filter(Char::isDigit).take(5) }
            }
            if (conn.protocol == Protocol.SMB) Field("Condivisione", conn.share, placeholder = "Es. media") { conn = conn.copy(share = it) }
            Field(
                "Percorso", conn.path,
                placeholder = if (conn.protocol == Protocol.WEBDAV) "/remote.php/dav/files/utente" else "/",
                keyboard = KeyboardType.Uri,
            ) { conn = conn.copy(path = it) }
            if (conn.protocol == Protocol.SMB) Field("Dominio (facoltativo)", conn.domain, placeholder = "WORKGROUP") { conn = conn.copy(domain = it) }
            Field(if (conn.protocol == Protocol.SFTP) "Utente" else "Utente (vuoto = ospite)", conn.username) { conn = conn.copy(username = it) }
            OutlinedTextField(
                value = conn.password, onValueChange = { conn = conn.copy(password = it) },
                label = { Text(if (conn.protocol == Protocol.SFTP && conn.privateKey.isNotBlank()) "Passphrase della chiave" else "Password") },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (showPassword) "Nascondi password" else "Mostra password")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (conn.protocol == Protocol.SFTP) {
                OutlinedTextField(
                    value = conn.privateKey, onValueChange = { conn = conn.copy(privateKey = it) },
                    label = { Text("Chiave privata (facoltativa)") },
                    placeholder = { Text("-----BEGIN OPENSSH PRIVATE KEY-----") },
                    minLines = 2, maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (conn.hostKeyFingerprint.isNotBlank() || pendingFingerprint != null) {
                    Text(
                        "Impronta host attendibile: ${pendingFingerprint ?: conn.hostKeyFingerprint}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (conn.protocol == Protocol.WEBDAV && conn.useTls) SwitchRow(
                "Accetta certificati non attendibili", "Solo per server con certificato autofirmato di cui ti fidi.", conn.allowInsecureTls,
            ) { conn = conn.copy(allowInsecureTls = it) }
            SwitchRow("Mostra in Sfoglia", "Aggiunge il percorso alla schermata principale", conn.showInBrowse) { conn = conn.copy(showInBrowse = it) }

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
