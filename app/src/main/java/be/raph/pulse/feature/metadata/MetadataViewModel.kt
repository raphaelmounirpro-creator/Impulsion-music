package be.raph.pulse.feature.metadata

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import be.raph.pulse.PulseApplication
import be.raph.pulse.core.model.CoverOrigin
import be.raph.pulse.data.database.MetadataLookup
import be.raph.pulse.data.database.Track
import be.raph.pulse.data.download.readBounded
import be.raph.pulse.data.metadata.MetadataEdit
import be.raph.pulse.data.metadata.MetadataProposal
import be.raph.pulse.data.metadata.MetadataWorker
import be.raph.pulse.data.metadata.RemoteServiceException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Progress of the background analysis, read from WorkManager. */
data class AnalysisState(val running: Boolean, val done: Int, val total: Int, val identified: Int, val pending: Int, val failed: Int, val waitingForNetwork: Boolean)

data class PendingProposal(val lookup: MetadataLookup, val track: Track, val proposal: MetadataProposal)

/** Settings, analysis and corrections of « Métadonnées musicales ». The music itself always plays offline. */
class MetadataViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PulseApplication
    private val repository = app.metadataRepository
    private val sharing = SharingStarted.WhileSubscribed(5_000)

    val autoLookup = app.settings.autoLookup.stateIn(viewModelScope, sharing, false)
    val autoCovers = app.settings.autoCovers.stateIn(viewModelScope, sharing, false)
    val wifiOnly = app.settings.wifiOnly.stateIn(viewModelScope, sharing, true)
    val counts = repository.counts.map { rows -> rows.associate { it.status to it.count } }.stateIn(viewModelScope, sharing, emptyMap())
    val pending = combine(repository.pending, app.repository.tracks) { lookups, tracks ->
        val byId = tracks.associateBy { it.trackId }
        lookups.mapNotNull { lookup ->
            val track = byId[lookup.trackId] ?: return@mapNotNull null
            val proposal = lookup.proposalJson?.let { runCatching { MetadataProposal.fromJson(it) }.getOrNull() } ?: return@mapNotNull null
            PendingProposal(lookup, track, proposal)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, sharing, emptyList())

    val analysis = WorkManager.getInstance(application).getWorkInfosForUniqueWorkFlow(MetadataWorker.UNIQUE_NAME).map { infos ->
        val info = infos.firstOrNull() ?: return@map null
        val data = if (info.state.isFinished) info.outputData else info.progress
        AnalysisState(
            running = !info.state.isFinished,
            done = data.getInt(MetadataWorker.KEY_DONE, 0), total = data.getInt(MetadataWorker.KEY_TOTAL, 0),
            identified = data.getInt(MetadataWorker.KEY_IDENTIFIED, 0), pending = data.getInt(MetadataWorker.KEY_PENDING, 0),
            failed = data.getInt(MetadataWorker.KEY_FAILED, 0),
            waitingForNetwork = info.state == WorkInfo.State.ENQUEUED,
        )
    }.stateIn(viewModelScope, sharing, null)

    val coverCacheBytes = MutableStateFlow(0L)
    val coverChoices = MutableStateFlow<List<ByteArray>?>(null)
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val notice = MutableStateFlow<String?>(null)

    fun refreshCacheSize() { viewModelScope.launch(Dispatchers.IO) { coverCacheBytes.value = repository.coverCacheBytes() } }

    fun setAutoLookup(enabled: Boolean) = launch {
        app.settings.setAutoLookup(enabled)
        if (enabled) MetadataWorker.enqueue(app, wholeLibrary = false, automatic = true)
        else MetadataWorker.cancelAutomatic(app)
    }
    fun setAutoCovers(enabled: Boolean) = launch { app.settings.setAutoCovers(enabled) }
    fun setWifiOnly(enabled: Boolean) = launch { app.settings.setWifiOnly(enabled) }

    /** Every present track not identified yet, including earlier failures. */
    fun analyzeLibrary() = start(wholeLibrary = true)

    /** Only tracks with a missing title, artist, album or year (and missing covers when enabled). */
    fun completeMissing() = start(wholeLibrary = false)

    fun cancelAnalysis() = MetadataWorker.cancel(app)

    private fun start(wholeLibrary: Boolean) {
        MetadataWorker.enqueue(app, wholeLibrary, automatic = false)
        notice.value = if (wifiOnly.value && !onWifi()) "Analyse programmée : elle démarrera dès qu’un réseau Wi-Fi sera disponible." else "Analyse lancée en arrière-plan. La lecture n’est pas interrompue."
    }

    fun edit(track: Track, edit: MetadataEdit) = launch("Informations enregistrées. Le fichier audio n’est pas modifié.") { repository.edit(track.trackId, edit) }

    fun reset(track: Track) = launch("Informations du fichier rétablies.") {
        repository.reset(track.trackId)
        app.repository.refresh()
    }

    fun accept(item: PendingProposal) = launch { repository.accept(item.lookup, autoCovers.value) }
    fun reject(item: PendingProposal) = launch { repository.reject(item.lookup) }

    fun chooseLocalCover(track: Track, uri: Uri) = launch("Pochette enregistrée.") {
        val bytes = withContext(Dispatchers.IO) {
            requireNotNull(app.contentResolver.openInputStream(uri)) { "Image inaccessible." }.use {
                it.readBounded(be.raph.pulse.data.source.ArtworkStore.MAX_INPUT)
            }
        }
        require(repository.setCover(track.trackId, bytes, CoverOrigin.MANUAL)) { "Ce fichier n’est pas une image lisible." }
    }

    fun searchCovers(track: Track) {
        if (!networkAllowed()) return
        coverChoices.value = null
        launch {
            val choices = repository.coverChoices(track)
            coverChoices.value = choices
            if (choices.isEmpty()) notice.value = "Aucune autre pochette trouvée pour cet album."
        }
    }

    fun pickCover(track: Track, image: ByteArray) = launch("Pochette enregistrée.") {
        repository.setCover(track.trackId, image, CoverOrigin.ONLINE)
        coverChoices.value = null
    }

    fun clearCovers() = launch("Cache des pochettes vidé. Les pochettes des fichiers et des dossiers reviennent à l’actualisation.") {
        repository.clearCovers()
        coverCacheBytes.value = 0
        app.repository.refresh()
        coverCacheBytes.value = repository.coverCacheBytes()
    }

    private fun networkAllowed(): Boolean {
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        val capabilities = connectivity?.getNetworkCapabilities(connectivity.activeNetwork)
        val connected = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        return when {
            !connected -> { error.value = "Pas de connexion Internet. La lecture reste disponible hors ligne."; false }
            wifiOnly.value && !onWifi() -> { error.value = "Recherche limitée au Wi-Fi. Connectez-vous à un réseau Wi-Fi ou modifiez ce réglage."; false }
            else -> true
        }
    }

    private fun onWifi(): Boolean {
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        val caps = connectivity?.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    }

    private fun launch(success: String? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            busy.value = true
            try {
                block()
                success?.let { notice.value = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: be.raph.pulse.data.metadata.MetadataNetworkUnavailable) {
                error.value = "Connexion autorisée indisponible. Vérifiez le Wi-Fi."
            } catch (failure: RemoteServiceException) {
                error.value = "Service de métadonnées indisponible. Réessayez plus tard."
            } catch (failure: IllegalArgumentException) {
                error.value = failure.message ?: "Valeur invalide."
            } catch (failure: Exception) {
                app.diagnostics.record("Métadonnées", failure)
                error.value = "L’opération a échoué. Vos données sont conservées."
            } finally {
                busy.value = false
            }
        }
    }
}
