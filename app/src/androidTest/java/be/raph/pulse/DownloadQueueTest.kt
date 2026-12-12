package be.raph.pulse

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import be.raph.pulse.data.diagnostics.DiagnosticLog
import be.raph.pulse.data.download.*
import be.raph.pulse.data.edit.LocalAudioTools
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The real queue with the embedded yt-dlp. Sources point at a closed local port: the engine fails at once and
 * nothing leaves the device.
 */
@RunWith(AndroidJUnit4::class)
class DownloadQueueTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val engine by lazy { MediaEngine(context) }

    private fun queue(file: File) = DownloadQueue(
        context, engine, DiagnosticLog(File(context.cacheDir, "queue-test.log")), IsrcIndex(File(context.cacheDir, "queue-test-isrc.json")),
        LocalAudioTools(context, engine), file,
    ) {}

    private fun item(n: Int) = ImportItem("test:$n", "Titre $n", "Artiste", url = "https://127.0.0.1:9/source-$n")

    @Test fun failingSourceEndsFailedAndWaitingJobCanBeCancelled() = runBlocking {
        val file = File(context.cacheDir, "queue-test-${System.nanoTime()}.json")
        val queue = queue(file)
        queue.enqueue(listOf(item(1), item(2)), AudioFormat.MP3)
        // The second job waits behind the first: cancelling it means it never runs.
        val second = queue.jobs.value[1].id
        queue.cancel(second)

        val jobs = withTimeout(180_000) { queue.jobs.first { list -> list.all { it.finished } } }

        val failure = jobs[0].state
        assertTrue("Unreachable source must fail: $failure", failure is JobState.Failed)
        assertTrue((failure as JobState.Failed).reason.isNotBlank())
        assertEquals(JobState.Cancelled, jobs[1].state)
        // The folder is removed just after the state changes.
        val folder = File(context.cacheDir, "downloads/${jobs[0].id}")
        withTimeout(10_000) { while (folder.exists()) kotlinx.coroutines.delay(100) }
        queue.clearFinished()
        assertTrue(queue.jobs.value.isEmpty())
        file.delete()
        Unit
    }

    @Test fun timeoutPreservesJobsAndNeverResumesAnExplicitCancellation() = runBlocking {
        val file = File(context.cacheDir, "queue-test-${System.nanoTime()}.json")
        val queue = queue(file)
        queue.enqueue(listOf(item(10), item(11), item(12)), AudioFormat.MP3)
        queue.cancel(queue.jobs.value[1].id)
        queue.interrupt()
        assertEquals(listOf(JobState.Interrupted, JobState.Cancelled, JobState.Interrupted), queue.jobs.value.map { it.state })
        withTimeout(10_000) {
            while (!file.exists() || decodeJobs(file.readText()).size != 2) kotlinx.coroutines.delay(50)
        }
        assertEquals(listOf("test:10", "test:12"), queue(file).jobs.value.map { it.item.key })
        queue.cancelAll()
        assertTrue(queue.jobs.value.all { it.state == JobState.Cancelled })
    }

    @Test fun unfinishedJobsComeBackInterruptedAndCanBeResumed() = runBlocking {
        val file = File(context.cacheDir, "queue-test-${System.nanoTime()}.json")
        // Saved by a previous run that was stopped.
        file.writeText(encodeJobs(listOf(DownloadJob("saved-1", item(3), AudioFormat.OPUS))))

        val queue = queue(file)
        val restored = queue.jobs.value.single()
        assertEquals(JobState.Interrupted, restored.state)
        assertEquals(AudioFormat.OPUS, restored.format)
        assertEquals("https://127.0.0.1:9/source-3", restored.item.url)

        queue.resumeInterrupted()
        val done = withTimeout(180_000) { queue.jobs.first { list -> list.single().state.let { it is JobState.Failed } } }
        assertEquals("saved-1", done.single().id)
        queue.clearFinished()
        withTimeout(10_000) { while (file.exists()) kotlinx.coroutines.delay(100) }
        Unit
    }
}
