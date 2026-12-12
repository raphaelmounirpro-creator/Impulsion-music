package be.raph.pulse

import android.app.Application
import android.os.SystemClock
import androidx.room.Room
import be.raph.pulse.data.SettingsStore
import be.raph.pulse.data.backup.BackupManager
import be.raph.pulse.data.database.ALL_MIGRATIONS
import be.raph.pulse.data.database.MusicDatabase
import be.raph.pulse.data.diagnostics.DiagnosticLog
import be.raph.pulse.data.repository.MusicRepository
import be.raph.pulse.data.metadata.MetadataRepository
import be.raph.pulse.data.metadata.MusicBrainzClient
import be.raph.pulse.data.source.ArtworkStore
import be.raph.pulse.data.source.LocalMusicSource
import be.raph.pulse.playback.AudioEffectsManager
import be.raph.pulse.playback.SleepTimer
import be.raph.pulse.data.download.CatalogClient
import be.raph.pulse.data.download.DownloadQueue
import be.raph.pulse.data.download.DownloadService
import be.raph.pulse.data.download.MediaEngine
import be.raph.pulse.data.download.IsrcIndex
import be.raph.pulse.data.download.SpotifyWebReader
import be.raph.pulse.data.edit.LocalAudioTools
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File

class PulseApplication : Application() {
    val database by lazy { Room.databaseBuilder(this, MusicDatabase::class.java, "pulse.db").addMigrations(*ALL_MIGRATIONS).build() }
    val artworkStore by lazy { ArtworkStore(File(filesDir, "artwork")) }
    val localMusicSource by lazy { LocalMusicSource(this, artworkStore) }
    val metadataRepository by lazy {
        val policy = be.raph.pulse.data.metadata.MetadataNetwork(this, settings)
        MetadataRepository(database, artworkStore, MusicBrainzClient("ImpulsionMusic/${BuildConfig.VERSION_NAME} ( ${BuildConfig.METADATA_CONTACT} )", policy::connection))
    }
    private lateinit var recovery: kotlinx.coroutines.Job
    val repository: MusicRepository by lazy { MusicRepository(database, localMusicSource) { recovery.join() } }
    val settings by lazy { SettingsStore(this) }
    val backup by lazy { BackupManager(database, settings) }
    val diagnostics by lazy { DiagnosticLog(File(filesDir, "diagnostics/diagnostics.log")) }
    val audioEffects = AudioEffectsManager()
    val sleepTimer = SleepTimer(SystemClock::elapsedRealtime)
    val mediaEngine by lazy { MediaEngine(this) }
    val isrcIndex by lazy { IsrcIndex(File(filesDir, "isrc-index.json")) }
    val spotifyWeb by lazy { SpotifyWebReader(this) }
    val audioTools by lazy { LocalAudioTools(this, mediaEngine) }
    val catalogs by lazy { CatalogClient("Mozilla/5.0 (Linux; Android) ImpulsionMusic/${BuildConfig.VERSION_NAME}") }
    val downloads by lazy { DownloadQueue(this, mediaEngine, diagnostics, isrcIndex, audioTools, File(filesDir, "download-queue.json")) { DownloadService.start(this) } }
    /** Link received through Android "Share", waiting for the import screen. */
    val sharedLink = MutableStateFlow<String?>(null)

    override fun onCreate() {
        super.onCreate()
        // A file rewrite interrupted by the app being killed gets its original back before anything else.
        recovery = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { audioTools.recoverInterrupted(repository::adoptRewrittenFile) }
                .onSuccess { if (it > 0) diagnostics.record("Fichier rétabli après interruption") }
                .onFailure { diagnostics.record("Rétablissement d’un fichier", it) }
        }
    }
}
