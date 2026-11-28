package it.ervisio.files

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
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.theme.ErvisioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ErvisioApp).container
        setContent {
            val settings by container.settings.settings.collectAsState(initial = Settings())
            CompositionLocalProvider(LocalContainer provides container) {
                ErvisioTheme(mode = settings.theme, dynamicColor = settings.dynamicColor) {
                    AppRoot()
                }
            }
        }
    }
}
