package be.raph.pulse.feature

import android.app.Application
import android.os.Build
import android.net.Uri
import be.raph.pulse.data.repository.M3uMatch
import be.raph.pulse.data.repository.readM3u
import be.raph.pulse.data.repository.writeM3u
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import be.raph.pulse.PulseApplication
import be.raph.pulse.core.model.Mood
import be.raph.pulse.core.model.ScanProgress
import be.raph.pulse.core.model.ScanResult
import be.raph.pulse.core.model.TrackSort
import be.raph.pulse.data.database.Track
import be.raph.pulse.data.database.folder
import be.raph.pulse.data.database.isExcludedBy
import be.raph.pulse.data.source.LocalDeleteResult
import be.raph.pulse.feature.library.LibraryIndex
import be.raph.pulse.data.metadata.MetadataWorker
import be.raph.pulse.playback.PlayerController
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Library, playlists and playback. Settings, backups and diagnostics live in [be.raph.pulse.feature.settings.SettingsViewModel]. */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class MusicViewModel(application: Application, private val savedState: SavedStateHandle) : AndroidViewModel(application) {
    private val app = application as PulseApplication
    private val repository = app.repository
    private val sharing = SharingStarted.WhileSubscribed(5_000)

    val tracks = repository.tracks.stateIn(viewModelScope, sharing, emptyList())
    val excludedFolders = app.settings.excludedFolders.stateIn(viewModelScope, sharing, emptySet())
    val folders = repository.tracks.map { all ->
        all.asSequence().filter(Track::available).mapNotNull { it.folder }.distinct().sorted().toList()
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, sharing, emptyList())
    val library = combine(repository.tracks, app.settings.excludedFolders, LibraryIndex::build)
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, sharing, LibraryIndex())
    val trackSort = app.settings.trackSort.stateIn(viewModelScope, sharing, TrackSort.Title)

    /** Present tracks in the chosen order, sorted off the main thread. */
    val sortedTracks = combine(library, trackSort) { index, sort -> if (sort == TrackSort.Title) index.available else LibraryIndex.sort(index.available, sort) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, sharing, emptyList())
    val favorites = combine(repository.favorites, library) { ids, index ->
        val saved = ids.toSet()
        saved + index.canonicalIds.filterValues { it in saved }.keys
    }.stateIn(viewModelScope, sharing, emptySet())
    val playlists = repository.playlists.stateIn(viewModelScope, sharing, emptyList())
    fun statisticsBetween(since: Long, before: Long) = repository.statisticsBetween(since, before)
    val moods = repository.moods.stateIn(viewModelScope, sharing, emptyList())

    val recent = combine(repository.statistics, library) { stats, index ->
        val byId = index.available.associateBy { it.trackId }
        stats.sortedByDescending { it.lastPlayed }.mapNotNull { byId[it.trackId]?.takeIf(Track::available) }.take(12)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, sharing, emptyList())

    val homeMood = MutableStateFlow<Mood?>(null)
    val moodTracks = combine(repository.moods, library, homeMood) { tags, index, mood ->
        if (mood == null) emptyList() else {
            val ids = tags.filter { it.mood == mood.label }.mapTo(HashSet()) { it.trackId }
            index.available.filter { it.trackId in ids }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, sharing, emptyList())

    val query = MutableStateFlow("")
    val results = combine(query.debounce(250).flatMapLatest(repository::search), library, app.settings.excludedFolders) { rows, index, excluded ->
        rows.filterNot { it.trackId in index.duplicates || it.isExcludedBy(excluded) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, sharing, emptyList())
    val selectedPlaylist = MutableStateFlow<String?>(null)
    val openAlbum = MutableStateFlow<String?>(null)
    val playlistTracks = selectedPlaylist.flatMapLatest { if (it == null) flowOf(emptyList()) else repository.playlistTracks(it) }.stateIn(viewModelScope, sharing, emptyList())

    val scanning = MutableStateFlow(false)
    val scanProgress = MutableStateFlow<ScanProgress?>(null)
    val scanReport = MutableStateFlow<ScanResult?>(null)
    val error = MutableStateFlow<String?>(null)
    val notice = MutableStateFlow<String?>(null)
    val player = PlayerController(application, viewModelScope, repository, app.diagnostics)
    val sleepTimer = app.sleepTimer

    fun playFromSearch(query: String) = viewModelScope.launch {
        try {
            val matches = withContext(Dispatchers.Default) {
                val index = LibraryIndex.build(repository.tracks.first(), app.settings.excludedFolders.first())
                index.search(repository, query)
            }
            when {
                matches.isEmpty() -> notice.value = "Aucun morceau disponible pour cette recherche."
                withTimeoutOrNull(10_000) { player.state.first { it.connected } } == null ->
                    error.value = "Le lecteur ne répond pas. Réessayez."
                else -> player.play(matches, matches.first().trackId)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            app.diagnostics.record("Recherche de musique", failure)
            error.value = "La recherche locale a échoué."
        }
    }

    private val refreshMutex = Mutex()
    private val pendingDeletion = MutableStateFlow(savedState.get<Array<String>>(PENDING_DELETION))
    private val _deleteRequest = MutableStateFlow<LocalDeleteResult?>(null)
    internal val deleteRequest = _deleteRequest.asStateFlow()
    val deletingTrack = pendingDeletion.map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, pendingDeletion.value != null)

    fun canDelete(track: Track): Boolean = track.available && track.sourceId == app.localMusicSource.sourceId

    fun deleteTrack(track: Track) {
        if (!canDelete(track) || pendingDeletion.value != null) return
        pendingDeletion.value = deletionIdentity(track)
        runDeletion(retry = false)
    }

    internal fun takeDeleteRequest(): LocalDeleteResult? = _deleteRequest.getAndUpdate { null }?.also {
        savedState[PENDING_DELETION] = pendingDeletion.value
    }

    private fun clearDeletion() {
        savedState[PENDING_DELETION] = null
        pendingDeletion.value = null
    }

    internal fun onDeleteResult(approved: Boolean) {
        if (pendingDeletion.value == null) return
        if (!approved) {
            clearDeletion()
            notice.value = "Suppression annulée."
        } else if (Build.VERSION.SDK_INT >= 30) {
            viewModelScope.launch { finishDeletion() }
        } else {
            runDeletion(retry = true)
        }
    }

    internal fun onDeleteLaunchFailed(failure: Exception) {
        app.diagnostics.record("Suppression du fichier", failure)
        clearDeletion()
        error.value = "La confirmation Android n’a pas pu être ouverte. Réessayez."
    }

    private fun runDeletion(retry: Boolean) = viewModelScope.launch {
        val target = pendingDeletion.value ?: return@launch
        try {
            val track = repository.tracks(listOf(target.first())).singleOrNull()
            check(track != null && canDelete(track) && target.contentEquals(deletionIdentity(track)))
            when (val result = app.localMusicSource.delete(track.externalId, track.contentUri, track.mediaPath, track.fingerprint, retry)) {
                LocalDeleteResult.Deleted -> finishDeletion()
                else -> _deleteRequest.value = result
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            app.diagnostics.record("Suppression du fichier", failure)
            clearDeletion()
            error.value = "Impossible de supprimer ce fichier. Actualisez la bibliothèque et réessayez."
        }
    }

    private suspend fun finishDeletion() {
        val target = pendingDeletion.value ?: return
        player.removeTrack(target.first())
        scanLibrary(full = false, onlyIfChanged = false)
        clearDeletion()
        notice.value = "Fichier supprimé du téléphone."
    }

    private fun deletionIdentity(track: Track) =
        arrayOf(track.trackId, track.externalId, track.contentUri, track.mediaPath, track.fingerprint)

    fun refresh(full: Boolean = false) {
        if (scanning.value) return
        viewModelScope.launch { scanLibrary(full, onlyIfChanged = false) }
    }

    suspend fun watchLibrary() {
        app.localMusicSource.changes().debounce(400).conflate()
            .catch { failure ->
                app.diagnostics.record("Surveillance MediaStore", failure)
                error.value = "L’actualisation automatique est momentanément indisponible."
                emit(Unit)
            }.collect {
                scanLibrary(full = false, onlyIfChanged = true)
            }
    }

    private suspend fun scanLibrary(full: Boolean, onlyIfChanged: Boolean) = refreshMutex.withLock {
        val progress: (ScanProgress) -> Unit = {
            if (!scanning.value) error.value = null
            scanning.value = true
            scanProgress.value = it
        }
        try {
            val report = if (onlyIfChanged) repository.refreshIfChanged(progress) else repository.refresh(full, progress)
            if (report != null) {
                scanReport.value = report
                // Explicit setting only: new incomplete titles are looked up online after the scan (MusicBrainz).
                if (app.settings.autoLookup.first()) MetadataWorker.enqueue(app, wholeLibrary = false, automatic = true)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (denied: SecurityException) {
            app.diagnostics.record("Analyse", denied)
            error.value = "Autorisez l’accès à la musique pour actualiser la bibliothèque."
        } catch (failure: Exception) {
            app.diagnostics.record("Analyse", failure)
            error.value = "La bibliothèque n’a pas pu être actualisée. Vos données sont conservées. Réessayez."
        } finally {
            scanning.value = false
            scanProgress.value = null
        }
    }

    fun excludeFolder(folder: String, excluded: Boolean) = action("Dossiers") {
        app.settings.setFolderExcluded(folder, excluded)
    }

    private fun action(area: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                app.diagnostics.record(area, failure)
                error.value = "L’enregistrement a échoué. Réessayez."
            }
        }
    }

    fun favorite(id: String) = action("Favoris") { repository.toggleFavorite(library.value.canonicalIds[id] ?: id) }
    fun savePlaylist(id: String?, name: String) = action("Playlists") { if (id == null) repository.savePlaylist(name = name) else repository.savePlaylist(id, name) }
    val m3uPreview = MutableStateFlow<List<M3uMatch>?>(null)
    val m3uBusy = MutableStateFlow(false)

    fun previewM3u(uri: Uri) = m3uAction {
        m3uPreview.value = withContext(Dispatchers.IO) {
            val entries = requireNotNull(app.contentResolver.openInputStream(uri)) { "Fichier inaccessible." }.use(::readM3u)
            repository.previewM3u(entries)
        }
    }

    fun importM3u(name: String, matches: List<M3uMatch>, choices: Map<Int, String>) = m3uAction {
        val id = repository.importM3u(name, matches, choices)
        m3uPreview.value = null
        selectedPlaylist.value = id
        notice.value = "Playlist importée."
    }

    fun exportM3u(uri: Uri, playlistId: String) = m3uAction {
        val tracks = repository.playlistTracks(playlistId).first()
        withContext(Dispatchers.IO) {
            requireNotNull(app.contentResolver.openOutputStream(uri, "wt")) { "Destination inaccessible." }
                .use { writeM3u(it, tracks) }
        }
        notice.value = "Playlist M3U8 exportée."
    }

    private fun m3uAction(block: suspend () -> Unit) {
        if (m3uBusy.value) return
        viewModelScope.launch {
            m3uBusy.value = true
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: IllegalArgumentException) {
                app.diagnostics.record("M3U8", failure)
                error.value = failure.message ?: "Playlist M3U8 invalide."
            } catch (failure: Exception) {
                app.diagnostics.record("M3U8", failure)
                error.value = "Le fichier M3U8 n’a pas pu être lu ou enregistré."
            } finally {
                m3uBusy.value = false
            }
        }
    }

    fun deletePlaylist(id: String) = action("Playlists") { repository.deletePlaylist(id); selectedPlaylist.value = null }
    fun add(playlist: String, track: String) = action("Playlists") { repository.addToPlaylist(playlist, track) }
    fun remove(playlist: String, track: String) = action("Playlists") { repository.removeFromPlaylist(playlist, track) }
    fun move(playlist: String, track: String, delta: Int) = action("Playlists") { repository.moveInPlaylist(playlist, track, delta) }
    fun mood(id: String, mood: Mood) = action("Humeurs") { repository.toggleMood(id, mood) }
    fun sortTracks(sort: TrackSort) = action("Tri") { app.settings.setTrackSort(sort) }

    /** Hidden identical copies are never offered: the visible copy carries the user data. */
    fun relinkCandidates(ghost: Track): List<Track> = repository.relinkCandidates(ghost, library.value.available)

    fun relink(ghost: Track, target: Track) = action("Liaison") {
        repository.relink(ghost.trackId, target.trackId)
        notice.value = "« ${ghost.title} » est relié au fichier présent. Favoris, playlists, humeurs et écoutes sont conservés."
    }

    fun removeUnavailable(track: Track) = action("Retrait") {
        repository.removeUnavailable(listOf(track.trackId))
        notice.value = "« ${track.title} » a été retiré de la bibliothèque."
    }

    fun removeAllUnavailable() = action("Retrait") {
        val removed = repository.removeAllUnavailable()
        notice.value = "$removed ${if (removed <= 1) "titre indisponible retiré" else "titres indisponibles retirés"}."
    }

    override fun onCleared() { player.release() }

    private companion object {
        const val PENDING_DELETION = "pendingLocalTrackDeletion"
    }
}
