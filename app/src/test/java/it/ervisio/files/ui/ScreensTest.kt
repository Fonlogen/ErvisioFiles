package it.ervisio.files.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.test.ext.junit.runners.AndroidJUnit4
import it.ervisio.files.ErvisioApp
import it.ervisio.files.data.ThemeMode
import it.ervisio.files.ui.screens.BrowseScreen
import it.ervisio.files.ui.screens.ConnectionEditScreen
import it.ervisio.files.ui.screens.FolderScreen
import it.ervisio.files.ui.screens.FolderActions
import androidx.compose.ui.test.onNodeWithContentDescription
import it.ervisio.files.ui.theme.ErvisioTheme
import it.ervisio.files.vfs.LocalFileProvider
import it.ervisio.files.vfs.NetworkConnection
import it.ervisio.files.vfs.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestApp::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val tmp = TemporaryFolder()

    init { org.robolectric.shadows.ShadowLog.stream = System.out }

    private val container get() = (compose.activity.application as ErvisioApp).container

    private fun setScreen(dark: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalContainer provides container) {
                ErvisioTheme(mode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) { content() }
            }
        }
    }

    @Test fun browseShowsSections() {
        var route: String? = null
        setScreen { BrowseScreen(navigate = { route = it }, openFile = { _, _ -> }) }
        compose.onNodeWithText("Search files and folders").assertIsDisplayed()
        compose.onNodeWithText("Categories").assertIsDisplayed()
        compose.onNodeWithText("Images").assertIsDisplayed()
        compose.onNodeWithContentDescription("Settings").performClick()
        assertEquals(Routes.SETTINGS, route)
    }

    @Test fun browseDarkTheme() {
        setScreen(dark = true) { BrowseScreen(navigate = {}, openFile = { _, _ -> }) }
        compose.onNodeWithText("Categories").assertIsDisplayed()
    }

    @Test fun connectionFormValidatesAndSaves() {
        var saved: NetworkConnection? = null
        setScreen { ConnectionEditScreen(connectionId = null, onBack = {}, onSaved = { saved = it }) }
        compose.onNodeWithText("SFTP").performClick()
        compose.onNode(hasSetTextAction() and hasText("Host")).performTextInput("vps.example.com")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Enter the username").assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("Username")).performScrollTo().performTextInput("mario")
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5000) { saved != null }
        val s = saved!!
        assertEquals(Protocol.SFTP, s.protocol)
        assertEquals(22, s.port)
        assertEquals("vps.example.com", s.name)
        assertNotNull(container.connections.get(s.id))
    }

    @Test fun folderListsFilesAndSelects() {
        val dir = tmp.newFolder("Documenti")
        File(dir, "Relazione.pdf").writeText("pdf")
        File(dir, "Foto").mkdirs()
        val appState = AppStateViewModel()
        setScreen {
            FolderScreen(LocalFileProvider.ID, dir.absolutePath, appState, FolderActions({}, {}, { _, _ -> }, {}, { _, _ -> }))
        }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Relazione.pdf").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Foto").assertIsDisplayed()
        compose.onNodeWithText("Relazione.pdf").performTouchInput { longClick() }
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        // Rename is one tap away when a single item is selected.
        compose.onNodeWithContentDescription("Rename").assertIsDisplayed()
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestApp::class, qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
class ItalianScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun browseIsTranslated() {
        val c = (compose.activity.application as ErvisioApp).container
        compose.setContent {
            CompositionLocalProvider(LocalContainer provides c) { ErvisioTheme { BrowseScreen(navigate = {}, openFile = { _, _ -> }) } }
        }
        compose.onNodeWithText("Cerca file e cartelle").assertIsDisplayed()
        compose.onNodeWithText("Categorie").assertIsDisplayed()
        compose.onNodeWithText("Immagini").assertIsDisplayed()
    }
}
