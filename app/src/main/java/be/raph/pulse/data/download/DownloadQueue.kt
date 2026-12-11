package be.raph.pulse.data.download

import android.content.Context
import android.net.Uri
import be.raph.pulse.data.diagnostics.DiagnosticLog
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.UUID

sealed interface JobState {
    data object Waiting : JobState
    data object Searching : JobState
    data class Downloading(val progress: Float, val source: String) : JobState
    data class Done(val path: String) : JobState
    data class Failed(val reason: String) : JobState
    data object Cancelled : JobState
}

data class DownloadJob(val id: String, val item: ImportItem, val format: AudioFormat, val state: JobState = JobState.Waiting) {
    val finished get() = state is JobState.Done || state is JobState.Failed || state is JobState.Cancelled
}

/**
 * Downloads one title at a time, in the order added, and publishes each file in Music/Impulsion where the
 * library scanner finds it. Catalog entries try up to [MAX_SOURCES] search results before giving up.
 */
class DownloadQueue(
    private val context: Context,
    private val engine: MediaEngine,
    private val diagnostics: DiagnosticLog,
    private val isrcIndex: IsrcIndex,
    private val onBusy: () -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    val jobs: StateFlow<List<DownloadJob>> = _jobs.asStateFlow()
    private var worker: Job? = null
    @Volatile private var currentId: String? = null

    fun enqueue(items: List<ImportItem>, format: AudioFormat) {
        if (items.isEmpty()) return
        _jobs.update { list -> list + items.map { DownloadJob(UUID.randomUUID().toString(), it, format) } }
        onBusy()
        start()
    }

    fun cancel(id: String) {
        set(id) { if (it.finished) it.state else JobState.Cancelled }
        if (currentId == id) engine.cancel(id)
    }

    fun cancelAll() = _jobs.value.filterNot { it.finished }.forEach { cancel(it.id) }

    fun retry(id: String) {
        set(id) { if (it.state is JobState.Failed || it.state is JobState.Cancelled) JobState.Waiting else it.state }
        onBusy()
        start()
    }

    fun clearFinished() = _jobs.update { list -> list.filterNot { it.finished } }

    @Synchronized
    private fun start() {
        if (worker?.isActive == true) return
        worker = scope.launch {
            while (true) {
                val job = _jobs.value.firstOrNull { it.state == JobState.Waiting } ?: break
                run(job)
            }
        }
    }

    private suspend fun run(job: DownloadJob) {
        currentId = job.id
        val folder = File(context.cacheDir, "downloads/${job.id}")
        try {
            val sources = if (job.item.url != null) listOf(job.item.url) else {
                set(job.id) { JobState.Searching }
                engine.findSources(job.item).take(MAX_SOURCES).map { it.url }
            }
            if (sources.isEmpty()) throw EngineException("Aucune source fiable trouvée (titre, artiste et durée).")
            var lastError: Exception? = null
            for (source in sources) {
                if (state(job.id) == JobState.Cancelled) return
                try {
                    folder.deleteRecursively()
                    set(job.id) { JobState.Downloading(0f, hostOf(source)) }
                    val file = engine.download(source, job.item, job.format, folder, job.id) { p ->
                        set(job.id) { current -> current.state.let { s -> if (s is JobState.Downloading) s.copy(progress = p) else s } }
                    }
                    val path = MusicFolder.publish(context, file)
                    isrcIndex.record(job.item.isrc, path.substringAfterLast('/'))
                    set(job.id) { JobState.Done(path) }
                    return
                } catch (cancelled: YoutubeDL.CanceledException) {
                    return
                } catch (failure: EngineException) {
                    lastError = failure
                }
            }
            throw lastError ?: EngineException("Le téléchargement a échoué.")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (state(job.id) != JobState.Cancelled) {
                diagnostics.record("Téléchargement", failure)
                set(job.id) { JobState.Failed(failure.message ?: "Le téléchargement a échoué.") }
            }
        } finally {
            currentId = null
            folder.deleteRecursively()
        }
    }

    private fun state(id: String) = _jobs.value.firstOrNull { it.id == id }?.state

    private fun set(id: String, change: (DownloadJob) -> JobState) =
        _jobs.update { list -> list.map { if (it.id == id) it.copy(state = change(it)) else it } }

    companion object {
        private const val MAX_SOURCES = 8
        private fun hostOf(url: String) = Uri.parse(url).host?.removePrefix("www.")?.removePrefix("m.") ?: "source"
    }
}
