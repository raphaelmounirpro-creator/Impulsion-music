package be.raph.pulse.playback

import android.app.PendingIntent
import android.content.Intent
import android.content.Context
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import android.os.Build
import android.os.SystemClock
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import be.raph.pulse.MainActivity
import be.raph.pulse.PulseApplication
import be.raph.pulse.core.model.ListeningCounter
import be.raph.pulse.data.database.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import java.util.UUID

@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private lateinit var player: ExoPlayer
    private var session: MediaLibrarySession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as PulseApplication
    private val dao get() = app.database.musicDao()
    private var event: ListeningEvent? = null
    private var counter: ListeningCounter? = null
    private var lastTick = 0L
    private var wasPlaying = false

    /** No snapshot is written before the saved queue has been restored (or skipped), so it is never overwritten by an empty one. */
    private var persistenceReady = false
    private var queueSave: Job? = null
    private var sleepJob: Job? = null
    private var lastSavedPosition: Pair<Int, Long>? = null
    private var notificationNavigation = false to false

    override fun onCreate() {
        super.onCreate()
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                // In Media3 1.8 the context-free sink has PCM-only capabilities (no passthrough).
                @Suppress("DEPRECATION")
                DefaultAudioSink.Builder()
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(EqualizerAudioProcessor(app.audioEffects)))
                    .build()
        }
        player = ExoPlayer.Builder(this, renderers).build().apply {
            // PCM processing must also run on Bluetooth/HDMI; never bypass it with offload/passthrough.
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setAudioOffloadPreferences(androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.Builder()
                    .setAudioOffloadMode(androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED).build())
                .build()
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_LOCAL)
        }
        session = createSession()
        player.addListener(listener)
        PlaybackCommands.logAvailability(app.diagnostics, player, player.availableCommands)
        scope.launch { app.settings.equalizer.collect { app.audioEffects.apply(it) } }
        scope.launch { app.sleepTimer.state.collect(::applySleepTimer) }
        scope.launch {
            try {
                restoreQueue()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // A broken snapshot must not disable playback or future persistence.
                app.diagnostics.record("Reprise de la file", failure)
            }
            persistenceReady = true
            if (player.mediaItemCount > 0) scheduleQueueSave()
            var seconds = 0
            while (isActive) {
                delay(1_000)
                tick()
                if (player.isPlaying && ++seconds % POSITION_SAVE_SECONDS == 0) {
                    persistEvent()
                    persistPosition()
                }
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            tick()
            wasPlaying = isPlaying
            if (!isPlaying) {
                persistEvent()
                persistPosition()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            tick()
            persistEvent()
            event = mediaItem?.let { ListeningEvent(UUID.randomUUID().toString(), it.mediaId, System.currentTimeMillis(), 0, false) }
            counter = mediaItem?.let { ListeningCounter(it.mediaMetadata.extras?.getLong("duration") ?: 0) }
            lastTick = SystemClock.elapsedRealtime()
            persistPosition()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                session?.notifyChildrenChanged(PlaybackLibraryCallback.QUEUE_ID, timeline.windowCount, null)
                scheduleQueueSave()
            }
        }

        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
            PlaybackCommands.logAvailability(app.diagnostics, player, availableCommands)
            if (Build.VERSION.SDK_INT >= 33) return
            val navigation = availableCommands.containsAny(
                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            ) to availableCommands.containsAny(
                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            )
            if (navigation == notificationNavigation) return
            notificationNavigation = navigation
            // Media3's legacy notification does not refresh on command-only events.
            scope.launch(Dispatchers.Main) { triggerNotificationUpdate() }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { scheduleQueueSave() }

        override fun onRepeatModeChanged(repeatMode: Int) { scheduleQueueSave() }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) persistPosition()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && app.sleepTimer.state.value == SleepTimerState.EndOfTrack) {
                app.sleepTimer.cancel()
            }
        }

        override fun onPlayerError(error: PlaybackException) { app.diagnostics.record("Lecture", error, error.errorCodeName) }
    }

    private suspend fun restoreQueue() {
        if (!app.settings.restoreQueue.first()) return
        val saved = dao.playback() ?: return
        if (player.mediaItemCount != 0) return
        val ids = JSONArray(saved.queueJson).let { array -> (0 until array.length()).map(array::getString) }
        val byId = app.repository.tracks(ids).associateBy { it.trackId }
        // Keep the original positions so the selected identity is found even if earlier files disappeared.
        val kept = ids.withIndex().mapNotNull { (position, id) -> byId[id]?.takeIf { it.available }?.let { position to it } }
        if (kept.isEmpty()) return
        val exact = kept.indexOfFirst { it.first == saved.index }
        val index = if (exact >= 0) exact else kept.indexOfFirst { it.first > saved.index }.takeIf { it >= 0 } ?: 0
        val items = kept.map { (_, track) -> mediaItem(track.copy(contentUri = app.repository.resolveTrack(track).uri)) }
        if (player.mediaItemCount != 0) return
        player.setMediaItems(items, index, if (exact >= 0) saved.positionMs else 0)
        player.repeatMode = saved.repeatMode.takeIf { it in 0..2 } ?: Player.REPEAT_MODE_OFF
        player.shuffleModeEnabled = saved.shuffle
        // Restored paused and unprepared: opening the app never starts audio, and a file removed since the
        // last session only reports an error once the user presses play (play commands prepare the player).
    }

    private fun applySleepTimer(state: SleepTimerState) {
        sleepJob?.cancel()
        player.pauseAtEndOfMediaItems = state == SleepTimerState.EndOfTrack
        if (state is SleepTimerState.At) sleepJob = scope.launch {
            // Re-check the monotonic clock: delays do not advance while the device sleeps.
            while (SystemClock.elapsedRealtime() < state.deadlineElapsedMs) {
                delay((state.deadlineElapsedMs - SystemClock.elapsedRealtime()).coerceIn(1, 30_000))
            }
            player.pause()
            app.sleepTimer.cancel()
        }
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        if (wasPlaying && lastTick != 0L) counter?.add((now - lastTick).coerceAtMost(5_000))
        lastTick = now
    }

    private fun persistEvent() {
        val original = event ?: return
        val current = counter ?: return
        if (current.listenedMs == 0L) return
        val updated = original.copy(listenedMs = current.listenedMs, counted = current.counted)
        scope.launch { dao.saveEvent(updated) }
    }

    /** Index and position only: the queue itself is written when it changes. */
    private fun persistPosition() {
        if (!persistenceReady || player.mediaItemCount == 0) return
        val value = player.currentMediaItemIndex.coerceAtLeast(0) to player.currentPosition.coerceAtLeast(0)
        if (value == lastSavedPosition) return
        lastSavedPosition = value
        scope.launch { dao.savePlaybackPosition(value.first, value.second) }
    }

    private fun scheduleQueueSave() {
        if (!persistenceReady) return
        queueSave?.cancel()
        queueSave = scope.launch {
            delay(QUEUE_SAVE_DEBOUNCE_MS) // Several quick edits of the queue produce one write.
            val snapshot = snapshot()
            lastSavedPosition = snapshot.index to snapshot.positionMs
            dao.savePlayback(snapshot)
        }
    }

    private fun snapshot(): PlaybackSnapshot {
        val ids = JSONArray()
        repeat(player.mediaItemCount) { ids.put(player.getMediaItemAt(it).mediaId) }
        return PlaybackSnapshot(queueJson = ids.toString(), index = player.currentMediaItemIndex.coerceAtLeast(0), positionMs = player.currentPosition.coerceAtLeast(0), repeatMode = player.repeatMode, shuffle = player.shuffleModeEnabled)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        // A platform browser may keep the service bound after the task has been removed.
        // Reopening Impulsion can reconnect to the paused player even in that case.
        if (session == null && controllerInfo.uid == applicationInfo.uid) session = createSession()
        PlaybackCommands.logConnectionRequest(app.diagnostics, controllerInfo, session != null)
        return session
    }

    private fun createSession(): MediaLibrarySession {
        val activity = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return MediaLibrarySession.Builder(this, player, PlaybackLibraryCallback(app, scope))
            .setSessionActivity(activity)
            .build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        player.pause()
        // Disconnect external controllers so their bindings cannot keep playback alive.
        releaseSession()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseSession() {
        val activeSession = session
        session = null
        activeSession?.release()
    }

    override fun onDestroy() {
        tick()
        val lastEvent = event?.let { original -> counter?.let { original.copy(listenedMs = it.listenedMs, counted = it.counted) } }
        val saved = snapshot().takeIf { persistenceReady }
        // A small final durable flush: player is already stopped; no file scanning here.
        runBlocking(Dispatchers.IO) {
            lastEvent?.takeIf { it.listenedMs > 0 }?.let { dao.saveEvent(it) }
            saved?.let { dao.savePlayback(it) }
        }
        app.sleepTimer.cancel()
        scope.cancel()
        releaseSession()
        app.audioEffects.release()
        player.release()
        super.onDestroy()
    }

    private companion object {
        const val POSITION_SAVE_SECONDS = 10
        const val QUEUE_SAVE_DEBOUNCE_MS = 500L
    }
}

fun mediaItem(track: Track): MediaItem = MediaItem.Builder().setMediaId(track.trackId).setUri(track.contentUri)
    .setMediaMetadata(
        MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album)
            .setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setDurationMs(track.durationMs.takeIf { it > 0 })
            .setArtworkUri(track.coverPath?.let { android.net.Uri.fromFile(java.io.File(it)) } ?: track.artworkUri?.let(android.net.Uri::parse))
            .setTrackNumber(track.trackNumber.takeIf { it > 0 })
            .setDiscNumber(track.discNumber.takeIf { it > 0 })
            .setExtras(android.os.Bundle().apply { putLong("duration", track.durationMs) }).build(),
    ).build()
