package it.ervisio.files.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.ervisio.files.data.ProviderRegistry
import it.ervisio.files.domain.Location
import it.ervisio.files.ui.AppStateViewModel
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.launch

/** PIN-protected private folder stored inside the app's private storage. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SafeScreen(
    appState: AppStateViewModel,
    onBack: () -> Unit,
    navigate: (String) -> Unit,
    openFile: (String, VfsEntry) -> Unit,
    shareFiles: (List<Location>) -> Unit,
) {
    val c = LocalContainer.current
    var unlocked by rememberSaveable { mutableStateOf(false) }
    var hasPin by remember { mutableStateOf<Boolean?>(null) }
    var pin by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempts by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { hasPin = c.settings.hasPin() }

    if (unlocked) {
        FolderScreen(ProviderRegistry.SAFE_ID, c.registry.safe.rootPath, appState, onBack, navigate, openFile, shareFiles)
        return
    }
    val setup = hasPin == false
    val title = when {
        hasPin == null -> ""
        setup && firstPin == null -> "Crea un PIN di 4-8 cifre"
        setup -> "Conferma il PIN"
        else -> "Inserisci il PIN"
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Cartella protetta") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } })
    }) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.height(56.dp).width(56.dp))
            Spacer(Modifier.height(16.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                "I file nella Cartella protetta sono visibili solo in questa app e non compaiono nelle altre app o nella galleria.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(
                value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(8); error = null },
                label = { Text("PIN") }, singleLine = true, isError = error != null,
                supportingText = error?.let { { Text(it) } },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.focusRequester(focus),
            )
            LaunchedEffect(hasPin, firstPin) { if (hasPin != null) runCatching { focus.requestFocus() } }
            Spacer(Modifier.height(16.dp))
            Button(enabled = pin.length >= 4 && hasPin != null, onClick = {
                scope.launch {
                    when {
                        setup && firstPin == null -> { firstPin = pin; pin = "" }
                        setup -> if (pin == firstPin) { c.settings.setPin(pin); unlocked = true } else { error = "I PIN non corrispondono"; firstPin = null; pin = "" }
                        c.settings.checkPin(pin) -> unlocked = true
                        else -> { attempts++; error = "PIN errato" + if (attempts >= 3) " ($attempts tentativi)" else ""; pin = "" }
                    }
                }
            }) { Text(if (setup && firstPin == null) "Avanti" else "Sblocca") }
        }
    }
}
