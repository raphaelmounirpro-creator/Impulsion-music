package be.raph.pulse.feature.settings

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import be.raph.pulse.BuildConfig
import be.raph.pulse.PulseApplication
import be.raph.pulse.core.model.EqualizerProfile
import be.raph.pulse.core.model.EqualizerSettings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID

/** Preferences, equalizer, local backups and the diagnostic log. */
class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PulseApplication
    private val sharing = SharingStarted.WhileSubscribed(5_000)

    val restoreQueue = app.settings.restoreQueue.stateIn(viewModelScope, sharing, true)
    val equalizer = app.settings.equalizer.stateIn(viewModelScope, sharing, EqualizerSettings())
    val eqCapability = app.audioEffects.capability
    val backupBusy = MutableStateFlow(false)
    val diagnosticLines = MutableStateFlow(0)
    val error = MutableStateFlow<String?>(null)
    val notice = MutableStateFlow<String?>(null)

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

    fun setRestore(enabled: Boolean) = action("Réglages") { app.settings.setRestoreQueue(enabled) }
    fun setEq(value: EqualizerSettings) = action("Égaliseur") { app.settings.updateEqualizer { current -> value.copy(profiles = current.profiles) } }

    fun saveEqProfile(name: String, values: EqualizerSettings = equalizer.value) = action("Égaliseur") {
        app.settings.updateEqualizer { current ->
            require(name.isNotBlank() && name.length <= 80 && current.profiles.size < 50)
            values.copy(profiles = current.profiles + EqualizerProfile(UUID.randomUUID().toString(), name.trim(), values.bass, values.mid, values.treble))
        }
    }

    fun deleteEqProfile(id: String) = action("Égaliseur") { app.settings.updateEqualizer { current -> current.copy(profiles = current.profiles.filter { it.id != id }) } }

    fun exportBackup(uri: Uri, playlistsOnly: Boolean) = fileAction("Sauvegarde") {
        withContext(Dispatchers.IO) {
            val data = app.backup.prepare(playlistsOnly)
            app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(data) } ?: error("Destination inaccessible")
            val verified = app.contentResolver.openInputStream(uri)?.use { input ->
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                val block = ByteArray(8192)
                var total = 0
                while (total <= data.size) {
                    val count = input.read(block)
                    if (count < 0) break
                    total += count
                    digest.update(block, 0, count)
                }
                total == data.size && digest.digest().contentEquals(digest.digest(data))
            }
            require(verified == true) { "Impossible de vérifier la sauvegarde. Conservez votre sauvegarde précédente." }
        }
        "Sauvegarde exportée. Les fichiers audio ne sont pas inclus."
    }

    fun importBackup(uri: Uri) = fileAction("Restauration") {
        withContext(Dispatchers.IO) { app.contentResolver.openInputStream(uri)?.use { app.backup.restore(it) } ?: kotlin.error("Fichier inaccessible") }
    }

    fun refreshDiagnostics() {
        viewModelScope.launch { diagnosticLines.value = app.diagnostics.lineCount() }
    }

    fun exportDiagnostics(uri: Uri) = fileAction("Export du diagnostic") {
        val header = "Impulsion Music ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"
        withContext(Dispatchers.IO) { app.contentResolver.openOutputStream(uri, "wt")?.use { app.diagnostics.export(it, header) } ?: kotlin.error("Destination inaccessible") }
        "Journal de diagnostic exporté."
    }

    fun clearDiagnostics() = action("Diagnostic") {
        app.diagnostics.clear()
        diagnosticLines.value = 0
        notice.value = "Journal de diagnostic effacé."
    }

    private fun fileAction(area: String, block: suspend () -> String) {
        if (backupBusy.value) return
        viewModelScope.launch {
            backupBusy.value = true
            try {
                notice.value = block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                app.diagnostics.record(area, failure)
                error.value = "$area : ${failure.message ?: "opération impossible"}"
            } finally {
                backupBusy.value = false
            }
        }
    }
}
