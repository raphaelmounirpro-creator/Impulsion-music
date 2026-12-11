package be.raph.pulse.data.download

import org.junit.Assert.*
import org.junit.Test

class DownloadQueueStoreTest {
    private val link = ImportItem("https://example.org/a", "Intro: Part 2", "Artiste", url = "https://example.org/a")
    private val catalog = ImportItem("deezer:1", "Titre", "Artiste", "Album", 180_000, isrc = "FRZ039800212")

    @Test fun savedJobsComeBackInterrupted() {
        val jobs = listOf(
            DownloadJob("1", link, AudioFormat.MP3, JobState.Downloading(0.4f, "example.org")),
            DownloadJob("2", catalog, AudioFormat.FLAC, JobState.Waiting),
        )
        val restored = decodeJobs(encodeJobs(jobs))
        assertEquals(jobs.map { it.copy(state = JobState.Interrupted) }, restored)
        assertNull(restored[1].item.url)
    }

    @Test fun interruptedJobsAreKeptButDoNotRun() {
        val job = DownloadJob("1", link, AudioFormat.MP3, JobState.Interrupted)
        assertTrue(job.finished) // not picked by the worker, does not keep the service alive
        assertTrue(job.unfinishedWork) // saved again and not removed by "Effacer terminés"
        assertFalse(job.copy(state = JobState.Done("x")).unfinishedWork)
        assertFalse(job.copy(state = JobState.Failed("x")).unfinishedWork)
    }

    @Test fun damagedFileOrEntryIsSkipped() {
        assertEquals(emptyList<DownloadJob>(), decodeJobs("pas du json"))
        val text = """[{"id":"1","format":"OGG","key":"k","title":"t"},{"id":"2","format":"MP3","key":"k2","title":"t2"}]"""
        assertEquals(listOf("2"), decodeJobs(text).map { it.id })
    }
}
