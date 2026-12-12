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
