package be.raph.pulse

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import be.raph.pulse.data.download.AudioFormat
import be.raph.pulse.data.download.ImportItem
import be.raph.pulse.data.download.JobState
import be.raph.pulse.feature.importer.Analysis
import be.raph.pulse.feature.importer.Candidate
import be.raph.pulse.feature.importer.ImportViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The import screen's logic, without network: links point at a closed local port or are refused before any request. */
@RunWith(AndroidJUnit4::class)
class ImportViewModelTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as PulseApplication

    private fun model() = ImportViewModel(app)

    private fun listFile(text: String): Uri =
        Uri.fromFile(File.createTempFile("links", ".txt", app.cacheDir).apply { writeText(text); deleteOnExit() })

    @Test fun showingTheEngineVersionDoesNotStartTheEngine() = runBlocking {
        val engine = be.raph.pulse.data.download.MediaEngine(app)
        assertTrue(engine.version().isNotBlank())
        assertFalse("Opening the app must not unpack yt-dlp, Python and FFmpeg", engine.started)
        engine.ensureReady()
        assertTrue(engine.started)
    }

    @Test fun sharedLinkOnlyFillsTheField() {
        val model = model()
        app.sharedLink.value = "https://youtu.be/dQw4w9WgXcQ"

        assertTrue(model.takeSharedLink())

        assertEquals("https://youtu.be/dQw4w9WgXcQ", model.link.value)
        assertNull("The shared link is taken once", app.sharedLink.value)
        assertFalse("Nothing is analysed before the user asks", model.analyzing.value)
        assertNull(model.analysis.value)
        assertFalse(model.takeSharedLink())
    }

    @Test fun plainHttpLinkIsRefusedWithoutAnalysis() {
        val model = model()
        model.link.value = "http://youtu.be/dQw4w9WgXcQ"

        model.analyze(emptyList())

        assertEquals("Collez un lien qui commence par https://", model.message.value)
        assertFalse(model.analyzing.value)
    }

    /** A live public catalog check is opt-in. The normal suite only checks sharing offline. */
    @Test fun sharedArtistNeedsExplicitAnalysisAndNeverUsesTheAudioEngine() = runBlocking {
        val publicLink = InstrumentationRegistry.getArguments().getString("publicArtist")
        val model = model()
        val initial = app.mediaEngine.started
        val link = publicLink ?: "https://open.spotify.com/intl-fr/artist/0123456789ABCDEFGHIJKL"
        app.sharedLink.value = link
        assertTrue(model.takeSharedLink())
        assertEquals(link, model.link.value)
        assertFalse(model.analyzing.value)
        assertEquals(initial, app.mediaEngine.started)
        if (publicLink != null) {
            require(Regex("https://open[.]spotify[.]com/intl-fr/artist/[a-zA-Z0-9]{22}").matches(link))
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { model.analyze(emptyList()) }
            withTimeout(45_000) { model.analyzing.first { !it } }
            val result = requireNotNull(model.analysis.value) { model.message.value ?: "Analyse sans résultat" }
            assertTrue(result.candidates.isNotEmpty())
            assertTrue(result.candidates.all { it.item.url == null && it.item.durationMs > 0 && it.item.artist.isNotBlank() })
            assertTrue(result.notice.orEmpty().contains("populaires"))
            assertEquals(initial, app.mediaEngine.started)
            android.util.Log.i("CatalogCheck", "Titres publics : ${result.candidates.size}")
        }
    }

    @Test fun unsupportedSpotifyPageDoesNotReachTheAudioEngine() = runBlocking {
        val model = model()
        val initial = app.mediaEngine.started
        model.link.value = "https://open.spotify.com/show/example"
        model.analyze(emptyList())
        val error = withTimeout(10_000) { model.message.first { it != null } }
        assertTrue(error!!.contains("artiste"))
        assertFalse(error.contains("DRM"))
        assertNull(model.analysis.value)
        assertEquals(initial, app.mediaEngine.started)
    }

    @Test fun listWithoutHttpsLinksIsRefused() = runBlocking {
        val model = model()
        model.importList(listFile("http://youtu.be/dQw4w9WgXcQ\nrien d'autre"), emptyList())

        val message = withTimeout(10_000) { model.message.first { it != null } }
        assertEquals("Aucun lien https:// reconnu dans ce fichier.", message)
        assertNull(model.analysis.value)
    }

    @Test fun listLargerThanTheLimitIsRefused() = runBlocking {
        val model = model()
        model.importList(listFile("a".repeat(2 * 1024 * 1024 + 1)), emptyList())

        val message = withTimeout(10_000) { model.message.first { it != null } }
        assertEquals("Fichier trop volumineux (2 Mio maximum).", message)
    }

    @Test fun unreachableLinkInAListEndsWithAClearMessage() = runBlocking {
        val model = model()
        model.importList(listFile("https://127.0.0.1:9/une-page"), emptyList())

        val message = withTimeout(120_000) { model.message.first { it != null } }
        assertEquals("Aucun titre trouvé à cette adresse.", message)
        withTimeout(10_000) { model.analyzing.first { !it } }
        assertNull(model.progress.value)
    }

    @Test fun replacedAnalysisCannotFinishItsSuccessor() = runBlocking {
        val model = model()
        val first = listFile("https://127.0.0.1:9/une-page")
        val second = listFile("# Liste vide")
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            model.importList(first, emptyList())
            model.cancelAnalysis()
            model.importList(second, emptyList())
        }
        assertEquals("Aucun lien https:// reconnu dans ce fichier.", withTimeout(10_000) { model.message.first { it != null } })
        withTimeout(10_000) { model.analyzing.first { !it } }
        assertNull(model.progress.value)
    }

    @Test fun chosenFormatIsRemembered() {
        val previous = model().format.value
        try {
            model().chooseFormat(AudioFormat.FLAC)
            assertEquals(AudioFormat.FLAC, model().format.value)
        } finally {
            model().chooseFormat(previous)
        }
    }

    @Test fun selectionGoesToTheQueueAndClearsTheScreen() = runBlocking {
        val model = model()
        val items = (1..3).map { ImportItem("vm-test:$it", "Titre $it", "Artiste", url = "https://127.0.0.1:9/vm-$it") }
        model.link.value = "https://127.0.0.1:9/liste"
        model.analysis.value = Analysis("Liste", items.map { Candidate(it) }, null)
        model.selectAll(false)
        model.toggle("vm-test:2")
        assertEquals(setOf("vm-test:2"), model.selected.value)
        assertNull("Small batches need no space check", model.estimate())

        model.download()

        assertEquals("1 titre ajouté aux téléchargements.", model.message.value)
        assertNull(model.analysis.value)
        assertTrue(model.selected.value.isEmpty())
        assertEquals("", model.link.value)
        val job = model.jobs.value.single { it.item.key == "vm-test:2" }
        val ended = withTimeout(180_000) { model.jobs.first { list -> list.single { it.id == job.id }.finished } }
        assertTrue(ended.single { it.id == job.id }.state is JobState.Failed)
        model.clearFinished()
        assertTrue(model.jobs.value.none { it.id == job.id })
    }
}
