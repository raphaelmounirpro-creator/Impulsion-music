package be.raph.pulse.feature.edit

import android.app.Application
import android.content.IntentSender
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import be.raph.pulse.PulseApplication
import be.raph.pulse.data.database.Track
import be.raph.pulse.data.download.AudioFormat
import be.raph.pulse.data.edit.AudioEditRules
import be.raph.pulse.data.edit.FileTags
import be.raph.pulse.data.edit.WriteResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What Android must ask the user before Impulsion may rewrite a file it did not create. */
sealed interface EditPermission {
    data class Consent(val sender: IntentSender) : EditPermission
    data object Storage : EditPermission
}

/** Tag/cover editing and conversion of one local file (AudioForge tools). Files never leave the phone. */
class AudioEditViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PulseApplication
    val busy = MutableStateFlow(false)
    val permission = MutableStateFlow<EditPermission?>(null)
    /** Final message; the dialog shows it and closes. */
    val result = MutableStateFlow<String?>(null)

    private class Pending(val track: Track, val original: File, val edited: File, val coverChanged: Boolean)
    private var pending: Pending? = null

    fun extension(track: Track) = track.mediaPath.substringAfterLast('.', "").lowercase()
    fun canEdit(track: Track) = track.available && track.sourceId == app.localMusicSource.sourceId && AudioEditRules.canEdit(extension(track))
    fun canConvert(track: Track) = track.available && track.sourceId == app.localMusicSource.sourceId && extension(track).isNotBlank()

    fun saveTags(track: Track, tags: FileTags, cover: Uri?) = run("Modification du fichier") {
        require(tags.title.isNotBlank() && tags.artist.isNotBlank()) { "Titre et artiste sont obligatoires." }
        val original = app.audioTools.stage(track.contentUri.toUri(), extension(track))
        try {
            withContext(kotlinx.coroutines.Dispatchers.IO) {
                val hashes = be.raph.pulse.data.source.FileFingerprint
                val actual = if (hashes.isQuick(track.fingerprint)) hashes.quick(original) else hashes.full(original)
                require(actual == track.fingerprint && (track.sha256.isBlank() || hashes.full(original) == track.sha256)) {
                    "Le fichier a changé. Actualisez la bibliothèque."
                }
            }
            val edited = app.audioTools.retag(original, tags, cover.takeIf { AudioEditRules.acceptsCover(extension(track)) })
            pending = Pending(track, original, edited, cover != null)
            write(consentGiven = false)
        } catch (failure: Exception) {
            app.audioTools.discard(original)
            throw failure
        }
    }

    fun onPermission(granted: Boolean) {
        permission.value = null
        if (!granted) {
            pending?.let { app.audioTools.discard(it.original) }
            pending = null
            result.value = "Modification annulée ; le fichier n’a pas changé."
            return
        }
        run("Modification du fichier") { write(consentGiven = true) }
    }

    fun convert(track: Track, format: AudioFormat) = run("Conversion") {
        val original = app.audioTools.stage(track.contentUri.toUri(), extension(track))
        try {
            val path = app.audioTools.convert(original, "${track.artist} - ${track.title}", format)
            app.repository.refresh()
            result.value = "Converti en ${format.label} : $path"
        } finally {
            app.audioTools.discard(original)
        }
    }

    fun consumeResult() { result.value = null }

    private suspend fun write(consentGiven: Boolean) {
        val job = pending ?: return
        val outcome = app.repository.whileScanPaused(job.track) {
            app.audioTools.writeBack(job.track.contentUri.toUri(), job.track.mediaPath, job.edited, job.original, consentGiven,
                job.track.trackId, job.track.fingerprint, job.coverChanged) { fingerprint ->
                app.repository.adoptRewrittenFile(job.track.trackId, job.track.fingerprint, fingerprint, job.coverChanged)
            }
        }
        when (outcome) {
            is WriteResult.NeedsConsent -> permission.value = EditPermission.Consent(outcome.sender)
            WriteResult.NeedsStoragePermission -> permission.value = EditPermission.Storage
            is WriteResult.Written -> {
                pending = null
                app.audioTools.discard(job.original)
                app.repository.refresh()
                result.value = "Fichier mis à jour. Favoris, playlists et écoutes sont conservés."
            }
        }
    }

    private fun run(action: String, block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                app.diagnostics.record(action, failure)
                pending?.let { app.audioTools.discard(it.original) }
                pending = null
                result.value = if (failure is SecurityException) "Android a refusé l’accès à ce fichier ; il n’a pas changé." else failure.message ?: "$action impossible."
            } finally {
                busy.value = false
            }
        }
    }
}
