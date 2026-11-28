package it.ervisio.files

import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import it.ervisio.files.data.Settings
import it.ervisio.files.ui.AppRoot
import it.ervisio.files.ui.FileOpener
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.LocalPicker
import it.ervisio.files.ui.theme.ErvisioTheme

class MainActivity : ComponentActivity() {
    /** Returns the chosen files to the app that asked for them. */
    private fun deliverPicked(files: List<java.io.File>) {
        if (files.isEmpty()) return
        val multiple = intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
        val chosen = if (multiple) files else files.take(1)
        val uris = chosen.map { FileOpener.uriFor(this, it) }
        val result = Intent().apply {
            data = uris.first()
            if (uris.size > 1) {
                clipData = ClipData.newRawUri(null, uris.first()).also { clip -> uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) } }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        setResult(RESULT_OK, result)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ErvisioApp).container
        val picker: ((List<java.io.File>) -> Unit)? =
            if (intent?.action == Intent.ACTION_GET_CONTENT) { files -> deliverPicked(files) } else null
        setContent {
            val settings by container.settings.settings.collectAsState(initial = Settings())
            CompositionLocalProvider(LocalContainer provides container, LocalPicker provides picker) {
                ErvisioTheme(mode = settings.theme, dynamicColor = settings.dynamicColor) {
                    AppRoot()
                }
            }
        }
    }
}
