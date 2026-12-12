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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import be.raph.pulse.data.source.FileFingerprint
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

data class DownloadJob(val id: String, val item: ImportItem, val format: AudioFormat, val state: JobState = JobState.Waiting, val attempt: Long = 0) {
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
            id = row.getString("id").also { require(it.matches(Regex("[A-Za-z0-9_-]{1,100}"))) },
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
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val writes = Mutex()
    @Volatile private var currentId: String? = null

    init {
        // Written only when the list of unfinished jobs changes, not at every progress step.
        scope.launch(Dispatchers.IO) {
            _jobs.map { list -> list.filter { it.unfinishedWork }.map { it.copy(state = JobState.Interrupted) } }
                .distinctUntilChanged()
                .collect {
                    runCatching { persist() }
                        .onFailure { diagnostics.record("File de téléchargement", it) }
                }
        }
        scope.launch(Dispatchers.IO) {
            for (signal in wake) {
                while (true) {
                    val job = _jobs.value.firstOrNull { it.state == JobState.Waiting } ?: break
                    run(job)
                }
            }
        }
    }

    // Take the snapshot under the lock, so a delayed write cannot resurrect an old job.
    private suspend fun persist() = writes.withLock {
        val pending = _jobs.value.filter { it.unfinishedWork }
        if (pending.isEmpty()) java.nio.file.Files.deleteIfExists(queueFile.toPath())
        else queueFile.writeTextAtomically(encodeJobs(pending))
    }

    /** Puts every interrupted job back in the queue. */
    fun resumeInterrupted() {
        _jobs.update { list -> list.map { if (it.state == JobState.Interrupted) it.copy(state = JobState.Waiting, attempt = it.attempt + 1) else it } }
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

    fun cancelAll() = stopPending(JobState.Cancelled)

    /** A system timeout must preserve every unfinished entry for explicit resume. */
    fun interrupt() = stopPending(JobState.Interrupted)

    private fun stopPending(state: JobState) {
        val active = currentId
        _jobs.update { list -> list.map { if (it.unfinishedWork) it.copy(state = state) else it } }
        active?.let(engine::cancel)
    }

    fun retry(id: String) {
        _jobs.update { list -> list.map {
            if (it.id == id && it.finished && it.state !is JobState.Done) it.copy(state = JobState.Waiting, attempt = it.attempt + 1) else it
        } }
        onBusy()
        start()
    }

    fun clearFinished() = _jobs.update { list -> list.filter { it.unfinishedWork } }

    private fun start() {
        wake.trySend(Unit)
    }

    private fun active(job: DownloadJob) = _jobs.value.any { it.id == job.id && it.attempt == job.attempt && !it.finished }

    private fun advance(job: DownloadJob, state: JobState) {
        set(job.id) { if (it.attempt == job.attempt && !it.finished) state else it.state }
    }

    private suspend fun run(job: DownloadJob) {
        currentId = job.id
        val folder = File(context.cacheDir, "downloads/${job.id}")
        try {
            persist()
            if (!active(job)) return
            val sources = if (job.item.url != null) listOf(job.item.url) else {
                advance(job, JobState.Searching)
                engine.findSources(job.item, job.id).take(MAX_SOURCES).map { it.url }
            }
            if (sources.isEmpty()) throw EngineException("Aucune source fiable trouvée (titre, artiste et durée).")
            var lastError: Exception? = null
            for (source in sources) {
                if (!active(job)) return
                try {
                    folder.deleteRecursively()
                    advance(job, JobState.Downloading(0f, hostOf(source)))
                    if (!active(job)) return
                    val file = engine.download(source, job.item, job.format, folder, job.id) { p ->
                        set(job.id) { current -> current.state.let { s -> if (s is JobState.Downloading) s.copy(progress = p) else s } }
                    }
                    if (!active(job)) return
                    if (job.item.url == null && job.item.durationMs > 0) {
                        val duration = audioTools.durationMs(file)
                        val tolerance = if (job.item.isrc.isBlank()) 5_000 else 2_000
                        if (duration <= 0 || kotlin.math.abs(duration - job.item.durationMs) > tolerance) {
                            throw EngineException("La durée du fichier ne correspond pas au catalogue.")
                        }
                    }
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
                    if (!active(job)) return
                    val path = MusicFolder.publish(context, published) { active(job) }
                    set(job.id) { JobState.Done(path) }
                    runCatching { persist() }.onFailure { diagnostics.record("File de téléchargement", it) }
                    if (job.item.isrc.isNotBlank()) runCatching {
                        isrcIndex.record(job.item.isrc, FileFingerprint.quick(published))
                    }.onFailure { diagnostics.record("Index ISRC", it) }
                    return
                } catch (cancelled: YoutubeDL.CanceledException) {
                    advance(job, JobState.Interrupted)
                    return
                } catch (failure: EngineException) {
                    lastError = failure
                }
            }
            throw lastError ?: EngineException("Le téléchargement a échoué.")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (active(job)) {
                diagnostics.record("Téléchargement", failure)
                advance(job, JobState.Failed(failure.message ?: "Le téléchargement a échoué."))
            }
        } finally {
            currentId = null
            folder.deleteRecursively()
        }
    }

    private fun set(id: String, change: (DownloadJob) -> JobState) =
        _jobs.update { list -> list.map { if (it.id == id) it.copy(state = change(it)) else it } }

    companion object {
        private const val MAX_SOURCES = 8
        private fun hostOf(url: String) = url.toUri().host?.removePrefix("www.")?.removePrefix("m.") ?: "source"
    }
}
