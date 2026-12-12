package be.raph.pulse

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Test fun spotifyHelpKeepsThePlaylistLink() =
        checkPlaylistHelp("https://open.spotify.com/playlist/0123456789ABCDEFGHIJKL")

    @Test fun deezerHelpKeepsThePlaylistLink() =
        checkPlaylistHelp("https://www.deezer.com/fr/playlist/908622995")

    private fun checkPlaylistHelp(url: String) {
        compose.onNodeWithText("Importer").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement(url)
        compose.onNodeWithText("Partager une playlist Spotify ou Deezer").performScrollTo().performClick()
        compose.onNodeWithText("Depuis Deezer").assertIsDisplayed()
        compose.onNodeWithText("Depuis Spotify").assertExists()
        compose.onNodeWithText("Partage direct").assertExists()
        compose.onNodeWithText("Copier et coller").assertExists()
        compose.onNodeWithText("Version ordinateur", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Fermer").performClick()
        compose.onNode(hasSetTextAction()).assertTextContains(url)
        compose.onNodeWithText("Analyser").assertIsEnabled()
    }

    @Test fun equalizerProfilesCanBeSavedAppliedAndRemoved() {
        val profileName = "Profil QA ${System.nanoTime()}"
        // Since Impulsion, the equalizer is reached from Settings (the bar holds Importer instead).
        compose.onNodeWithContentDescription("Paramètres").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Égaliseur et profils audio"))
        compose.onNodeWithText("Égaliseur et profils audio").performClick()
        compose.onNodeWithText("Égaliseur").assertIsDisplayed()
        compose.onNodeWithText("Playlists").assertIsDisplayed()
        compose.onNodeWithContentDescription("Basses").assertExists()
        compose.onNodeWithContentDescription("Médiums").assertExists()
        compose.onNodeWithContentDescription("Aigus").assertExists()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val directory = File(context.getExternalFilesDir(null), "qa").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
            File(directory, "equalizer-${context.resources.configuration.screenWidthDp}dp.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Sauvegarder ce profil"))
        compose.onNodeWithText("Sauvegarder ce profil").performClick()
        compose.onNodeWithText("Nom").performTextInput(profileName)
        compose.onNodeWithText("Enregistrer").performClick()
        compose.waitUntil(5000) { runBlocking { (compose.activity.application as PulseApplication).settings.equalizer.first().profiles.any { it.name == profileName } } }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(profileName))
        compose.onNodeWithText(profileName).performClick()
        compose.onNodeWithContentDescription("Supprimer le profil $profileName").performClick()
        compose.waitUntil(5000) { runBlocking { (compose.activity.application as PulseApplication).settings.equalizer.first().profiles.none { it.name == profileName } } }
    }

    @Test fun statisticsPeriodsAreSelectableFromHome() {
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(hasText("Vos écoutes"))
        compose.onNodeWithText("Vos écoutes").performClick()
        compose.onNodeWithText("Période · Tout l’historique").performClick()
        compose.onNodeWithText("7 derniers jours").performClick()
        compose.onNodeWithText("Période · 7 derniers jours").assertIsDisplayed().performClick()
        compose.onNodeWithText("Ce mois").performClick()
        compose.onNodeWithText("Période · Ce mois").assertIsDisplayed().performClick()
        compose.onNodeWithText("Cette année").performClick()
        compose.onNodeWithText("Période · Cette année").assertIsDisplayed()
    }

    @Test fun searchPlaylistsSettingsAndBackRemainUsable() {
        compose.onNodeWithText("Recherche").performClick()
        compose.onNodeWithText("Titre, artiste ou album").performTextInput("inexistant-qa")
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Aucun résultat").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Playlists").performClick()
        compose.onNodeWithText("Créer une playlist").performClick()
        compose.onNodeWithText("Nom").performTextInput("Playlist de validation")
        compose.onNodeWithText("Enregistrer").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Playlist de validation").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Playlist de validation").performClick()
        compose.onNodeWithText("Cette playlist est vide").assertIsDisplayed()
        compose.onNodeWithText("Renommer").performClick()
        compose.onNodeWithText("Nom").performTextReplacement("Playlist renommée")
        compose.onNodeWithText("Enregistrer").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Playlist renommée").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Playlist renommée").assertIsDisplayed()
        compose.onNodeWithText("Supprimer").performClick()
        compose.onNodeWithText("Annuler").performClick()
        compose.onNodeWithText("Playlist renommée").assertIsDisplayed()
        compose.onNodeWithContentDescription("Paramètres").performClick()
        compose.onNodeWithText("Retrouver la file au démarrage").assertIsDisplayed()
        compose.onNodeWithContentDescription("Retour").performClick()
        compose.onNodeWithText("Playlist renommée").assertIsDisplayed()
        compose.onNodeWithText("Supprimer").performClick()
        compose.onNode(hasText("Supprimer") and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Créer une playlist").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Créer une playlist").assertIsDisplayed()
        compose.onNodeWithText("Importer un M3U8").assertIsDisplayed()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "qa").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
            File(directory, "playlists.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
