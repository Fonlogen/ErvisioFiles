package it.ervisio.files.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import it.ervisio.files.BuildConfig
import it.ervisio.files.data.Settings
import it.ervisio.files.data.ThemeMode
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.components.SectionHeader
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val c = LocalContainer.current
    val s by c.settings.settings.collectAsState(initial = Settings())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    Scaffold(topBar = {
        TopAppBar(title = { Text("Impostazioni") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } })
    }) { inner ->
        Column(Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("Tema")
            GroupCard {
                Column {
                    ThemeMode.entries.forEach { m ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = s.theme == m, role = Role.RadioButton, onClick = { scope.launch { c.settings.setTheme(m) } }).padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = s.theme == m, onClick = null)
                            Text(m.label, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) GroupCard {
                SwitchRow("Colori dinamici", "Usa i colori dello sfondo del telefono (Material You) al posto della palette Salvia", s.dynamicColor) {
                    scope.launch { c.settings.setDynamicColor(it) }
                }
            }
            SectionHeader("File")
            GroupCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SwitchRow("Mostra file nascosti", "File e cartelle il cui nome inizia con un punto", s.showHidden) { scope.launch { c.settings.setShowHidden(it) } }
                    SwitchRow("Cartelle in cima", null, s.foldersFirst) { scope.launch { c.settings.setFoldersFirst(it) } }
                }
            }
            SectionHeader("Autorizzazioni")
            GroupCard(onClick = {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
                else Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                context.startActivity(intent)
            }) {
                Column {
                    Text("Accesso a tutti i file", style = MaterialTheme.typography.bodyLarge)
                    Text("Gestisci l'autorizzazione nelle impostazioni di sistema", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            SectionHeader("Informazioni")
            GroupCard(onClick = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Fonlogen/ErvisioFiles")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) {
                Column {
                    Text("Ervisio Files ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge)
                    Text("Gestore file con supporto SFTP, SMB e WebDAV", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
