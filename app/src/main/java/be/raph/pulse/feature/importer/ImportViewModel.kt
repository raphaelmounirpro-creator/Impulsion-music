package be.raph.pulse.feature.importer

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import be.raph.pulse.PulseApplication
import be.raph.pulse.data.database.Track
import be.raph.pulse.data.download.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A listed title and whether it is already on the phone (then it is left unchecked). */
data class Candidate(val item: ImportItem, val presence: Presence = Presence.NONE) {
    val inLibrary get() = presence != Presence.NONE
}

data class Analysis(val name: String, val candidates: List<Candidate>, val notice: String?)

/** Shown before a batch of [LARGE_BATCH] titles or more: estimated output size and free space in Music. */
data class SpaceEstimate(val files: Int, val bytes: Long, val freeBytes: Long) {
    val enough get() = freeBytes <= 0 || bytes < freeBytes
}

const val LARGE_BATCH = 20
private const val MAX_LIST_BYTES = 2L * 1024 * 1024

class ImportViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PulseApplication
    private val prefs = application.getSharedPreferences("import", Context.MODE_PRIVATE)

    val link = MutableStateFlow("")
    val analyzing = MutableStateFlow(false)
    /** Progress of a long analysis (list file, full Spotify playlist), or null. */
    val progress = MutableStateFlow<String?>(null)
    val analysis = MutableStateFlow<Analysis?>(null)
    val selected = MutableStateFlow<Set<String>>(emptySet())
    val format = MutableStateFlow(runCatching { AudioFormat.valueOf(prefs.getString("format", null)!!) }.getOrDefault(AudioFormat.MP3))
    val message = MutableStateFlow<String?>(null)
    val engineVersion = MutableStateFlow<String?>(null)
    val updating = MutableStateFlow(false)
    val jobs = app.downloads.jobs
    val sharedLink = app.sharedLink
    private var analysisJob: Job? = null
    private var generation = 0L

    init { viewModelScope.launch { engineVersion.value = app.mediaEngine.version() } }

    fun takeSharedLink(): Boolean {
        val shared = app.sharedLink.value ?: return false
        app.sharedLink.value = null
        link.value = shared
        return true
    }

    fun chooseFormat(value: AudioFormat) {
        format.value = value
        prefs.edit { putString("format", value.name) }
    }

    fun analyze(library: List<Track>) {
        val parsed = parseImportLink(link.value) ?: run {
            message.value = "Collez un lien qui commence par https://"
            return
        }
        launchAnalysis(library) { request -> read(parsed, complete = true, request) }
    }

    /**
     * Reads a TXT report (one link per line) or a UTF-8 M3U/M3U8 file and lists every title of every link, in
     * order. A link that fails is skipped and counted; the others are kept.
     */
    fun importList(uri: Uri, library: List<Track>) = launchAnalysis(library) { request ->
        val text = withContext(Dispatchers.IO) {
            app.contentResolver.openInputStream(uri)?.use { input ->
                val bytes = input.readNBytesCompat(MAX_LIST_BYTES + 1)
                if (bytes.size > MAX_LIST_BYTES) throw EngineException("Fichier trop volumineux (2 Mio maximum).")
                bytes.toString(Charsets.UTF_8)
            } ?: throw EngineException("Fichier illisible.")
        }
        val links = parseLinkList(text)
        if (links.isEmpty()) throw EngineException("Aucun lien https:// reconnu dans ce fichier.")
        val items = mutableListOf<ImportItem>()
        var failed = 0
        links.forEachIndexed { index, url ->
            if (request != generation) throw CancellationException()
            progress.value = "Lien ${index + 1} sur ${links.size} · ${items.size} titre(s) trouvé(s)"
            try {
                items += read(parseImportLink(url) ?: return@forEachIndexed, complete = false, request).items
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failed++
                app.diagnostics.record("Liste de liens", failure)
            }
        }
        val notice = listOfNotNull(
            "${links.size} lien(s) lu(s).",
            "$failed lien(s) n’ont pas pu être ouverts.".takeIf { failed > 0 },
            "Liste limitée aux $LIST_LIMIT premiers liens.".takeIf { links.size >= LIST_LIMIT },
        ).joinToString(" ")
        ImportSource("Liste importée", items, notice)
    }

    private suspend fun read(parsed: ImportLink, complete: Boolean, request: Long): ImportSource {
        val source = when (parsed) {
            is ImportLink.Media -> app.mediaEngine.analyze(parsed.url)
            else -> app.catalogs.read(parsed) ?: throw EngineException("Ce lien Spotify ou Deezer n’a pas pu être ouvert.")
        }
        val playlist = source.spotifyPlaylist ?: return source
        if (!complete) return source.copy(notice = "Une playlist Spotify de la liste est limitée à 100 titres ; analysez son lien seul pour la lire en entier.")
        if (request != generation) throw CancellationException()
        progress.value = "Lecture de la playlist complète dans le lecteur public Spotify…"
        val full = runCatching {
            app.spotifyWeb.read(playlist) { done, total ->
                if (request == generation) progress.value = "Playlist Spotify : $done titre(s) lu(s) sur $total"
            }
        }.onFailure { if (it is CancellationException) throw it; app.diagnostics.record("Lecteur public Spotify", it) }.getOrNull()
        return if (full != null && full.size > source.items.size) {
            source.copy(items = full, notice = "${full.size} titres lus dans le lecteur public Spotify.")
        } else {
            source.copy(notice = "Le lecteur public Spotify n’a pas rendu la liste complète : seuls les 100 premiers titres sont listés. " +
                "Vous pouvez copier les liens des titres depuis Spotify dans un fichier texte et l’importer.")
        }
    }

    private fun launchAnalysis(library: List<Track>, load: suspend (Long) -> ImportSource) {
        val request = ++generation
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            if (request != generation) return@launch
            message.value = null
            progress.value = null
            analyzing.value = true
            analysis.value = null
            try {
                val source = load(request)
                val isrcFiles = withContext(Dispatchers.IO) { app.isrcIndex.all() }
                val candidates = withContext(Dispatchers.Default) {
                    val files = library.map { LibraryFile(it.title, it.artist, it.durationMs, it.mediaPath, it.fingerprint) }
                    val index = PresenceIndex(files, isrcFiles)
                    source.items.distinctBy { it.key }.map { item -> Candidate(item, index.check(item)) }
                }
                if (request != generation) return@launch
                if (candidates.isEmpty()) throw EngineException("Aucun titre trouvé à cette adresse.")
                analysis.value = Analysis(source.name.ifBlank { "Sans titre" }, candidates, source.notice)
                selected.value = candidates.filterNot { it.inLibrary }.map { it.item.key }.toSet()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (request != generation) return@launch
                app.diagnostics.record("Analyse de lien", failure)
                message.value = failure.message ?: "Analyse impossible. Vérifiez la connexion."
            } finally {
                if (request == generation) {
                    progress.value = null
                    analyzing.value = false
                }
            }
        }
    }

    fun cancelAnalysis() {
        generation++
        analysisJob?.cancel()
        progress.value = null
        analyzing.value = false
    }

    fun toggle(key: String) = selected.value.let { selected.value = if (key in it) it - key else it + key }

    fun selectAll(all: Boolean) {
        selected.value = if (all) analysis.value?.candidates.orEmpty().map { it.item.key }.toSet() else emptySet()
    }

    private fun selectedItems() = analysis.value?.candidates.orEmpty().map { it.item }.filter { it.key in selected.value }

    /** Size check before a large batch, as AudioForge; null for small batches. */
    fun estimate(): SpaceEstimate? {
        val items = selectedItems()
        if (items.size < LARGE_BATCH) return null
        val free = runCatching { StatFs(Environment.getExternalStorageDirectory().path).availableBytes }.getOrDefault(0L)
        return SpaceEstimate(items.size, estimateBytes(items, format.value), free)
    }

    fun download() {
        val items = selectedItems()
        if (items.isEmpty()) return
        app.downloads.enqueue(items, format.value)
        message.value = "${items.size} titre${if (items.size > 1) "s" else ""} ajouté${if (items.size > 1) "s" else ""} aux téléchargements."
        analysis.value = null
        selected.value = emptySet()
        link.value = ""
    }

    fun cancel(id: String) = app.downloads.cancel(id)
    fun retry(id: String) = app.downloads.retry(id)
    fun cancelAll() = app.downloads.cancelAll()
    fun resumeInterrupted() = app.downloads.resumeInterrupted()
    fun clearFinished() = app.downloads.clearFinished()

    fun updateEngine() {
        if (updating.value) return
        viewModelScope.launch {
            updating.value = true
            try {
                message.value = app.mediaEngine.update()
                engineVersion.value = app.mediaEngine.version()
            } catch (failure: Exception) {
                app.diagnostics.record("Mise à jour du moteur", failure)
                message.value = failure.message
            } finally {
                updating.value = false
            }
        }
    }
}

/** InputStream.readNBytes exists only from Android 13. */
private fun java.io.InputStream.readNBytesCompat(limit: Long): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (out.size() < limit) {
        val read = read(buffer, 0, minOf(buffer.size.toLong(), limit - out.size()).toInt())
        if (read < 0) break
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}
