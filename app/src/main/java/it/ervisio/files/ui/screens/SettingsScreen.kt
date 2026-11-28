package it.ervisio.files.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import it.ervisio.files.BuildConfig
import it.ervisio.files.R
import it.ervisio.files.data.AccentMode
import it.ervisio.files.data.Settings
import it.ervisio.files.data.ThemeMode
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.components.SectionHeader
import it.ervisio.files.ui.theme.AccentPresets
import kotlinx.coroutines.launch

private fun ThemeMode.labelRes() = when (this) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val c = LocalContainer.current
    val s by c.settings.settings.collectAsState(initial = Settings())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var customPicker by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.settings)) }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } })
    }) { inner ->
        Column(Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.theme))
            GroupCard {
                Column {
                    ThemeMode.entries.forEach { m ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = s.theme == m, role = Role.RadioButton, onClick = { scope.launch { c.settings.setTheme(m) } }).padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = s.theme == m, onClick = null)
                            Text(stringResource(m.labelRes()), modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
            SectionHeader(stringResource(R.string.accent_color))
            GroupCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Swatch(
                            selected = s.accentMode == AccentMode.DYNAMIC,
                            label = stringResource(R.string.accent_dynamic),
                            brush = Brush.sweepGradient(listOf(Color(0xFF6750A4), Color(0xFF3B6939), Color(0xFF2B5EA7), Color(0xFFB3261E), Color(0xFF6750A4))),
                            icon = { Icon(Icons.Outlined.Wallpaper, null, tint = Color.White, modifier = Modifier.size(20.dp)) },
                        ) { scope.launch { c.settings.setAccent(AccentMode.DYNAMIC) } }
                        AccentPresets.forEach { color ->
                            Swatch(
                                selected = s.accentMode == AccentMode.PRESET && s.accentColor == color,
                                label = "#%06X".format(color and 0xFFFFFF),
                                brush = androidx.compose.ui.graphics.SolidColor(Color(color.toInt())),
                            ) { scope.launch { c.settings.setAccent(AccentMode.PRESET, color) } }
                        }
                        Swatch(
                            selected = s.accentMode == AccentMode.CUSTOM,
                            label = stringResource(R.string.accent_custom),
                            brush = if (s.accentMode == AccentMode.CUSTOM) androidx.compose.ui.graphics.SolidColor(Color(s.accentColor.toInt()))
                            else Brush.horizontalGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta)),
                            icon = { Icon(Icons.Outlined.Colorize, null, tint = Color.White, modifier = Modifier.size(20.dp)) },
                        ) { customPicker = true }
                    }
                    Text(
                        stringResource(when (s.accentMode) {
                            AccentMode.DYNAMIC -> R.string.accent_dynamic_desc
                            AccentMode.PRESET -> R.string.accent_preset_desc
                            AccentMode.CUSTOM -> R.string.accent_custom_desc
                        }),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SectionHeader(stringResource(R.string.files))
            GroupCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SwitchRow(stringResource(R.string.show_hidden_files), stringResource(R.string.show_hidden_files_desc), s.showHidden) { scope.launch { c.settings.setShowHidden(it) } }
                    SwitchRow(stringResource(R.string.show_extensions), stringResource(R.string.show_extensions_desc), s.showExtensions) { scope.launch { c.settings.setShowExtensions(it) } }
                    SwitchRow(stringResource(R.string.folders_first), null, s.foldersFirst) { scope.launch { c.settings.setFoldersFirst(it) } }
                    SwitchRow(stringResource(R.string.remote_thumbnails), stringResource(R.string.remote_thumbnails_desc), s.remoteThumbnails) { scope.launch { c.settings.setRemoteThumbnails(it) } }
                }
            }
            SectionHeader(stringResource(R.string.system))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) GroupCard(onClick = {
                runCatching { context.startActivity(Intent(AndroidSettings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:${context.packageName}"))) }
            }) {
                Column {
                    Text(stringResource(R.string.language), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.language_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            GroupCard(onClick = {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
                else Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                context.startActivity(intent)
            }) {
                Column {
                    Text(stringResource(R.string.all_files_access), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.all_files_access_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            GroupCard(onClick = {
                context.startActivity(Intent(AndroidSettings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) {
                Column {
                    Text(stringResource(R.string.default_apps), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.default_apps_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            SectionHeader(stringResource(R.string.about))
            GroupCard(onClick = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Fonlogen/ErvisioFiles")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) {
                Column {
                    Text("Ervisio Files ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.about_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (customPicker) ColorPickerDialog(
        initial = Color(s.accentColor.toInt()),
        onDismiss = { customPicker = false },
        onConfirm = { color -> customPicker = false; scope.launch { c.settings.setAccent(AccentMode.CUSTOM, color.toArgb().toLong() and 0xFFFFFFFFL) } },
    )
}

@Composable
private fun Swatch(selected: Boolean, label: String, brush: Brush, icon: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).semantics { contentDescription = label }.clip(CircleShape).background(brush)
            .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(4.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Filled.Check, label, tint = Color.White)
        else if (icon != null) icon()
    }
}

/** Simple HSV color picker with a hex field. */
@Composable
private fun ColorPickerDialog(initial: Color, onDismiss: () -> Unit, onConfirm: (Color) -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1].coerceAtLeast(0.2f)) }
    var value by remember { mutableFloatStateOf(hsv[2].coerceAtLeast(0.3f)) }
    val color = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)))
    var hex by remember(color) { mutableStateOf("%06X".format(color.toArgb() and 0xFFFFFF)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.accent_custom)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(16.dp)).background(color))
                Text(stringResource(R.string.hue), style = MaterialTheme.typography.labelMedium)
                Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f)
                Text(stringResource(R.string.saturation), style = MaterialTheme.typography.labelMedium)
                Slider(value = sat, onValueChange = { sat = it }, valueRange = 0.1f..1f)
                Text(stringResource(R.string.brightness), style = MaterialTheme.typography.labelMedium)
                Slider(value = value, onValueChange = { value = it }, valueRange = 0.2f..1f)
                OutlinedTextField(
                    value = hex, singleLine = true, label = { Text("HEX") }, prefix = { Text("#") },
                    onValueChange = { t ->
                        hex = t.uppercase().filter { it.isDigit() || it in 'A'..'F' }.take(6)
                        if (hex.length == 6) {
                            val out = FloatArray(3)
                            android.graphics.Color.colorToHSV(android.graphics.Color.parseColor("#$hex"), out)
                            hue = out[0]; sat = out[1].coerceAtLeast(0.1f); value = out[2].coerceAtLeast(0.2f)
                        }
                    },
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(color) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
