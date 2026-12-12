package be.raph.pulse.data.download

import android.content.Context
import androidx.core.net.toUri
import be.raph.pulse.data.diagnostics.DiagnosticLog
import be.raph.pulse.data.edit.FileTags
import be.raph.pulse.data.edit.LocalAudioTools
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

sealed interface JobState {
    data object Waiting : JobState
    data object Searching : JobState
    data class Downloading(val progress: Float, val source: String) : JobState
    data class Done(val path: String) : JobState
    data class Failed(val reason: String) : JobState
    data object Cancelled : JobState
    /** Left unfinished when the app was stopped; resumed only when the user asks (no network on its own). */
    data object Interrupted : JobState
}

data class DownloadJob(val id: String, val item: ImportItem, val format: AudioFormat, val state: JobState = JobState.Waiting) {
    val finished get() = state is JobState.Done || state is JobState.Failed || state is JobState.Cancelled || state is JobState.Interrupted
    /** Still to download: kept on disk so that stopping the app does not lose it. */
    val unfinishedWork get() = !finished || state is JobState.Interrupted
}

/** Saved form of the unfinished jobs; every job comes back [JobState.Interrupted]. */
internal fun encodeJobs(jobs: List<DownloadJob>): String = JSONArray().apply {
    jobs.forEach { job ->
        val item = job.item
        put(JSONObject().put("id", job.id).put("format", job.format.name).put("key", item.key).put("title", item.title)
            .put("artist", item.artist).put("album", item.album).put("duration", item.durationMs).put("isrc", item.isrc)
            .apply { item.url?.let { put("url", it) } })
    }
}.toString()

/** Reads [encodeJobs]; a damaged entry is skipped, a damaged file gives an empty list. */
internal fun decodeJobs(text: String): List<DownloadJob> = runCatching { JSONArray(text).objects() }.getOrDefault(emptyList()).mapNotNull { row ->
    runCatching {
        DownloadJob(
            id = row.getString("id"),
            item = ImportItem(
                key = row.getString("key"), title = row.getString("title"), artist = row.optString("artist"),
                album = row.optString("album"), durationMs = row.optLong("duration"),
                url = row.optString("url").takeIf(String::isNotBlank), isrc = row.optString("isrc"),
            ),
            format = AudioFormat.valueOf(row.getString("format")),
            state = JobState.Interrupted,
        )
    }.getOrNull()
}

/**
 * Downloads one title at a time, in the order added, and publishes each file in Music/Impulsion where the
 * library scanner finds it. Catalog entries try up to [MAX_SOURCES] search results before giving up.
 * Unfinished jobs are saved in [queueFile] and listed again, interrupted, after the app was stopped.
 */
class DownloadQueue(
    private val context: Context,
    private val engine: MediaEngine,
    private val diagnostics: DiagnosticLog,
    private val isrcIndex: IsrcIndex,
    private val audioTools: LocalAudioTools,
    private val queueFile: File,
    private val onBusy: () -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _jobs = MutableStateFlow(runCatching { decodeJobs(queueFile.readText()) }.getOrDefault(emptyList()))
    val jobs: StateFlow<List<DownloadJob>> = _jobs.asStateFlow()
    private var worker: Job? = null
    @Volatile private var currentId: String? = null

    init {
        // Written only when the list of unfinished jobs changes, not at every progress step.
        scope.launch(Dispatchers.IO) {
            _jobs.map { list -> list.filter { it.unfinishedWork }.map { it.copy(state = JobState.Interrupted) } }
                .distinctUntilChanged()
                .collect { pending ->
                    runCatching { if (pending.isEmpty()) queueFile.delete() else queueFile.writeTextAtomically(encodeJobs(pending)) }
                        .onFailure { diagnostics.record("File de téléchargement", it) }
                }
        }
    }

    /** Puts every interrupted job back in the queue. */
    fun resumeInterrupted() {
        _jobs.update { list -> list.map { if (it.state == JobState.Interrupted) it.copy(state = JobState.Waiting) else it } }
        onBusy()
        start()
    }

    fun enqueue(items: List<ImportItem>, format: AudioFormat) {
        if (items.isEmpty()) return
        _jobs.update { list -> list + items.map { DownloadJob(UUID.randomUUID().toString(), it, format) } }
        onBusy()
        start()
    }

    fun cancel(id: String) {
        set(id) { if (it.unfinishedWork) JobState.Cancelled else it.state }
        if (currentId == id) engine.cancel(id)
    }

    fun cancelAll() = _jobs.value.filter { it.unfinishedWork }.forEach { cancel(it.id) }

    fun retry(id: String) {
        set(id) { if (it.state is JobState.Failed || it.state is JobState.Cancelled || it.state is JobState.Interrupted) JobState.Waiting else it.state }
        onBusy()
        start()
    }

    fun clearFinished() = _jobs.update { list -> list.filter { it.unfinishedWork } }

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
                engine.findSources(job.item, job.id).take(MAX_SOURCES).map { it.url }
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
                    // Catalog values are written by FFmpeg: yt-dlp's --parse-metadata splits them at ":".
                    // If tagging fails, the file keeps the page's tags rather than being lost.
                    // The tagged copy keeps the downloaded name ("Artiste - Titre"); untagged file if anything fails.
                    val published = try {
                        val tagged = audioTools.retag(file, FileTags(job.item.title, job.item.artist, job.item.album), cover = null, isrc = job.item.isrc, knownOnly = true)
                        val named = File(File(folder, "tagged").apply { mkdirs() }, file.name)
                        if (tagged.renameTo(named)) named else file
                    } catch (failure: EngineException) {
                        diagnostics.record("Balises du téléchargement", failure)
                        file
                    }
                    val path = MusicFolder.publish(context, published)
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
        private fun hostOf(url: String) = url.toUri().host?.removePrefix("www.")?.removePrefix("m.") ?: "source"
    }
}
