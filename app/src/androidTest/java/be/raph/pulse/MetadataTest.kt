package be.raph.pulse

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import be.raph.pulse.core.model.*
import be.raph.pulse.data.database.MusicDatabase
import be.raph.pulse.data.metadata.MetadataEdit
import be.raph.pulse.data.metadata.MetadataRepository
import be.raph.pulse.data.metadata.MusicBrainzClient
import be.raph.pulse.data.repository.MusicRepository
import be.raph.pulse.data.source.ArtworkStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class MetadataTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private class Source : MusicSource {
        override val sourceId = "test"
        override suspend fun scan() = listOf(SourceTrack("1", "content://test/1", "titre_fichier", UNKNOWN_ARTIST, UNKNOWN_ALBUM, 60_000, null, "hash-1"))
        override suspend fun resolvePlayback(externalId: String) = PlaybackResource("content://test/$externalId")
    }

    /** Corrections and a chosen cover live in Impulsion only: they survive rescans and a reset brings back the file's values. */
    @Test fun correctionsAndCoverSurviveRescanAndResetRestoresFileValues() = runBlocking {
        val file = "metadata-test.db"
        context.deleteDatabase(file)
        val covers = File(context.cacheDir, "metadata-test-covers").apply { deleteRecursively() }
        val db = Room.databaseBuilder(context, MusicDatabase::class.java, file).build()
        try {
            val library = MusicRepository(db, Source())
            // No network here: editing, covers and reset never call MusicBrainz.
            val metadata = MetadataRepository(db, ArtworkStore(covers), MusicBrainzClient("ImpulsionMusic-test"))
            library.refresh()
            val id = library.tracks.first().single().trackId
            library.toggleFavorite(id)

            metadata.edit(id, MetadataEdit("Bonne chanson", "Artiste réel", "Album réel", "", "Rock", 2001))
            assertTrue(metadata.setCover(id, png(), CoverOrigin.MANUAL))
            library.refresh()
            val corrected = library.tracks.first().single()
            assertEquals(id, corrected.trackId)
            assertEquals(listOf("Bonne chanson", "Artiste réel", "Album réel", "Rock"), listOf(corrected.title, corrected.artist, corrected.album, corrected.genre))
            assertEquals(2001, corrected.year)
            assertTrue(File(requireNotNull(corrected.coverPath)).exists())
            assertEquals(1, library.search("bonne chanson").first().size)

            metadata.reset(id)
            library.refresh()
            val restored = library.tracks.first().single()
            assertEquals("titre_fichier", restored.title)
            assertEquals(UNKNOWN_ARTIST, restored.artist)
            assertEquals(listOf(id), library.favorites.first())

            assertThrows(IllegalArgumentException::class.java) { runBlocking { metadata.edit(id, MetadataEdit(" ", "", "", "", "", 0)) } }
            assertFalse(metadata.setCover(id, "pas une image".toByteArray(), CoverOrigin.MANUAL))
        } finally {
            db.close()
            context.deleteDatabase(file)
            covers.deleteRecursively()
        }
    }

    @Test fun settingsShowMetadataOptionsAndSaveThem() {
        val settings = (compose.activity.application as PulseApplication).settings
        val before = runBlocking { settings.wifiOnly.first() }
        compose.onNodeWithContentDescription("Paramètres").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Métadonnées musicales"))
        compose.onNodeWithText("Métadonnées musicales").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Wi-Fi uniquement"))
        compose.onNodeWithContentDescription("Recherche automatique").assertExists()
        compose.onNodeWithContentDescription("Pochettes automatiques").assertExists()
        compose.onNodeWithContentDescription("Wi-Fi uniquement").performClick()
        compose.waitUntil(5_000) { runBlocking { settings.wifiOnly.first() != before } }
        compose.onNodeWithContentDescription("Wi-Fi uniquement").performClick()
        compose.waitUntil(5_000) { runBlocking { settings.wifiOnly.first() == before } }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Compléter les infos manquantes"))
        compose.onNodeWithText("Analyser toute la bibliothèque").assertExists()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Vider le cache des pochettes"))
    }

    private fun png(): ByteArray = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF6D3786.toInt()) }.compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()
}
