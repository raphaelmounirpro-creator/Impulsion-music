package be.raph.pulse.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.*
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import be.raph.pulse.data.database.Track
import be.raph.pulse.data.diagnostics.DiagnosticLog
import be.raph.pulse.data.repository.MusicRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class QueueEntry(val mediaId: String, val title: String, val artist: String)

/** Slow-changing player state. The position is published separately so screens do not recompose on every tick. */
data class PlayerState(
    val connected: Boolean = false,
    val trackId: String? = null,
    val title: String = "",
    val artist: String = "",
    val playing: Boolean = false,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val queue: List<QueueEntry> = emptyList(),
    val index: Int = 0,
    /** One-shot message shown once. */
    val message: String? = null,
    /** Kept until the user retries, skips or playback resumes. */
    val playbackError: String? = null,
)

class PlayerController(
    context: Context,
    private val scope: CoroutineScope,
    private val repository: MusicRepository,
    private val diagnostics: DiagnosticLog,
) {
    private var controller: MediaController? = null
    private val mutableState = MutableStateFlow(PlayerState())
    val state = mutableState.asStateFlow()
    private val mutablePosition = MutableStateFlow(0L)
    val position = mutablePosition.asStateFlow()
    private var queue: List<QueueEntry> = emptyList()
    private val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) queue = readQueue(player)
            publish()
        }

        override fun onPlayerError(error: PlaybackException) {
            mutableState.update { it.copy(playbackError = PlaybackErrors.message(error.errorCode)) }
        }
    }

    init {
        future.addListener({
            try {
                controller = future.get().also {
                    it.addListener(listener)
                    queue = readQueue(it)
                }
                publish()
            } catch (failure: Exception) {
                diagnostics.record("Connexion au lecteur", failure)
                mutableState.update { it.copy(message = "Le lecteur est indisponible. Fermez et rouvrez l’application.") }
            }
        }, ContextCompat.getMainExecutor(context))
        scope.launch {
            while (isActive) {
                delay(500)
                controller?.takeIf { it.isPlaying }?.let { mutablePosition.value = it.currentPosition.coerceAtLeast(0) }
            }
        }
    }

    private fun readQueue(player: Player) = List(player.mediaItemCount) { index ->
        player.getMediaItemAt(index).let { QueueEntry(it.mediaId, it.mediaMetadata.title?.toString().orEmpty(), it.mediaMetadata.artist?.toString().orEmpty()) }
    }

    private fun publish() {
        val player = controller ?: return
        mutablePosition.value = player.currentPosition.coerceAtLeast(0)
        mutableState.update { old ->
            PlayerState(
                connected = true,
                trackId = player.currentMediaItem?.mediaId,
                title = player.mediaMetadata.title?.toString().orEmpty(),
                artist = player.mediaMetadata.artist?.toString().orEmpty(),
                playing = player.isPlaying,
                // Before preparation (restored queue), the duration stored at scan time is shown.
                durationMs = player.duration.takeIf { it > 0 } ?: player.currentMediaItem?.mediaMetadata?.extras?.getLong("duration")?.coerceAtLeast(0) ?: 0,
                shuffle = player.shuffleModeEnabled,
                repeat = player.repeatMode,
                queue = queue,
                index = player.currentMediaItemIndex,
                message = old.message,
                playbackError = if (player.isPlaying) null else old.playbackError,
            )
        }
    }

    fun play(tracks: List<Track>, selected: String) {
        val available = tracks.filter { it.available }
        val index = available.indexOfFirst { it.trackId == selected }
        if (index < 0) return
        start(available, index, shuffle = null)
    }

    /** Plays a whole selection from its start, or from a random title when shuffling. */
    fun playAll(tracks: List<Track>, shuffle: Boolean) {
        val available = tracks.filter { it.available }
        if (available.isEmpty()) return
        start(available, if (shuffle) available.indices.random() else 0, shuffle)
    }

    private fun start(tracks: List<Track>, index: Int, shuffle: Boolean?) {
        scope.launch {
            try {
                val items = tracks.map { track -> mediaItem(track.copy(contentUri = repository.resolveTrack(track).uri)) }
                mutableState.update { it.copy(message = null, playbackError = null) }
                controller?.apply {
                    shuffle?.let { shuffleModeEnabled = it }
                    setMediaItems(items, index, 0)
                    prepare()
                    play()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                diagnostics.record("Préparation de la file", failure)
                mutableState.update { it.copy(message = "Un fichier de cette sélection n’est plus disponible. Actualisez la bibliothèque.") }
            }
        }
    }

    fun toggle() {
        controller?.apply {
            if (isPlaying) pause() else {
                if (playbackState == Player.STATE_ENDED) seekTo(0)
                prepare()
                play()
            }
        }
    }

    /** Restarts the current title after a few seconds of playback, otherwise goes to the previous one. */
    fun previous() { controller?.seekToPrevious() }
    fun previousTrack() { controller?.seekToPreviousMediaItem() }
    fun next() { controller?.seekToNextMediaItem() }
    fun seek(position: Long) { controller?.seekTo(position) }
    fun shuffle() { controller?.apply { shuffleModeEnabled = !shuffleModeEnabled } }
    fun toggleRepeat(@Player.RepeatMode mode: Int) {
        controller?.apply { repeatMode = if (repeatMode == mode) Player.REPEAT_MODE_OFF else mode }
    }

    fun jumpTo(index: Int) {
        controller?.apply {
            if (index !in 0 until mediaItemCount) return
            seekToDefaultPosition(index)
            prepare()
            play()
        }
    }

    fun retry() {
        mutableState.update { it.copy(playbackError = null) }
        controller?.apply {
            prepare()
            play()
        }
    }

    fun skipFailed() {
        mutableState.update { it.copy(playbackError = null) }
        controller?.apply {
            if (!hasNextMediaItem()) return
            seekToNextMediaItem()
            prepare()
            play()
        }
    }

    fun add(track: Track) {
        if (!track.available) return
        scope.launch {
            try {
                controller?.addMediaItem(mediaItem(track.copy(contentUri = repository.resolvePlayback(track.trackId).uri)))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                diagnostics.record("Ajout à la file", failure)
                mutableState.update { it.copy(message = "Ce morceau n’est plus disponible. Actualisez la bibliothèque.") }
            }
        }
    }

    fun move(index: Int, delta: Int) { controller?.apply { if (index + delta in 0 until mediaItemCount) moveMediaItem(index, index + delta) } }
    fun remove(index: Int) { controller?.apply { if (index in 0 until mediaItemCount) removeMediaItem(index) } }

    fun removeTrack(trackId: String) {
        controller?.apply {
            for (index in mediaItemCount - 1 downTo 0) {
                if (getMediaItemAt(index).mediaId == trackId) removeMediaItem(index)
            }
        }
    }
    fun clearMessage() { mutableState.update { it.copy(message = null) } }

    fun release() {
        controller?.removeListener(listener)
        MediaController.releaseFuture(future)
    }
}
