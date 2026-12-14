package be.raph.pulse

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import be.raph.pulse.data.source.LocalMusicSource
import be.raph.pulse.playback.PlaybackService
import be.raph.pulse.playback.SleepTimerState
import be.raph.pulse.core.model.EqualizerSettings
import be.raph.pulse.playback.mediaItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

/** Real MediaStore file + real MediaSession/ExoPlayer; never shipped as demo data. */
@RunWith(AndroidJUnit4::class)
class PlaybackTest {
    @Test fun readsMediaStorePlaysInBackgroundAndPersistsQueue() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName,
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "Pulse_QA_tone.wav")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
            put(MediaStore.Audio.Media.TITLE, "Pulse QA · fichier de test")
            put(MediaStore.Audio.Media.ARTIST, "Test automatisé")
            put(MediaStore.Audio.Media.ALBUM, "Validation locale")
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/PulseQA")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)!!
        var controller: MediaController? = null
        val app = context.applicationContext as PulseApplication
        val originalEqualizer = app.settings.exportEqualizer()
        val originalRestoreQueue = app.settings.restoreQueue.first()
        try {
            app.settings.setRestoreQueue(true)
            val rate = 8000
            val samples = rate * 90
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()); putInt(36 + samples * 2); put("WAVEfmt ".toByteArray()); putInt(16)
                putShort(1); putShort(1); putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
                put("data".toByteArray()); putInt(samples * 2)
            }
            context.contentResolver.openOutputStream(uri)!!.use { stream ->
                stream.write(header.array())
                val second = ByteBuffer.allocate(rate * 2).order(ByteOrder.LITTLE_ENDIAN)
                repeat(rate) { sample -> second.putShort((kotlin.math.sin(2 * Math.PI * 440 * sample / rate) * 1000).toInt().toShort()) }
                repeat(90) { stream.write(second.array()) }
            }
            context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            val sourceTracks = LocalMusicSource(context).scan()
            assertTrue(sourceTracks.any { it.contentUri == uri.toString() })
            app.repository.refresh()
            val track = app.repository.tracks.first().first { it.contentUri == uri.toString() }
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            controller = future.get(15, TimeUnit.SECONDS)
            val player = controller!!
            instrumentation.runOnMainSync {
                player.setMediaItems(listOf(mediaItem(track), mediaItem(track)))
                player.prepare()
                player.play()
            }
            fun awaitCondition(condition: () -> Boolean) {
                val deadline = System.currentTimeMillis() + 15_000
                while (System.currentTimeMillis() < deadline) {
                    var ready = false
                    instrumentation.runOnMainSync { ready = condition() }
                    if (ready) return
                    Thread.sleep(100)
                }
                fail("Playback condition timed out")
            }
            awaitCondition { player.isPlaying && player.currentPosition > 200 }
            // Capability is published only after real PCM output has passed through the processor.
            val requested = EqualizerSettings(enabled = true, bass = 6, mid = -3, treble = 4)
            app.settings.updateEqualizer { requested.copy(profiles = it.profiles) }
            awaitCondition {
                app.audioEffects.capability.value.let { capability ->
                    capability.active && capability.bands.map { it.levelMillibels } == listOf(600, -300, 400)
                }
            }
            var eqPosition = 0L
            instrumentation.runOnMainSync { eqPosition = player.currentPosition }
            repeat(3) {
                app.settings.updateEqualizer { it.copy(enabled = false) }
                awaitCondition { !app.audioEffects.capability.value.active }
                app.settings.updateEqualizer { it.copy(enabled = true) }
                awaitCondition { app.audioEffects.capability.value.active }
            }
            awaitCondition { player.isPlaying && player.currentPosition > eqPosition + 500 }
            instrumentation.runOnMainSync {
                player.shuffleModeEnabled = true
                player.repeatMode = Player.REPEAT_MODE_ALL
                player.moveMediaItem(1, 0)
                player.removeMediaItem(1)
                assertEquals(1, player.mediaItemCount)
                player.seekTo(1000)
            }
            awaitCondition { player.currentPosition >= 1000 }
            // No Activity is in the foreground. Lock/unlock through Android's shell.
            instrumentation.uiAutomation.executeShellCommand("input keyevent 223").close()
            var before = 0L
            instrumentation.runOnMainSync { before = player.currentPosition }
            Thread.sleep(1800)
            instrumentation.runOnMainSync { assertTrue(player.isPlaying); assertTrue(player.currentPosition > before) }
            instrumentation.uiAutomation.executeShellCommand("input keyevent 224").close()
            // The sleep timer is enforced by the service, without any screen.
            app.sleepTimer.startIn(1_500)
            awaitCondition { !player.isPlaying }
            assertEquals(SleepTimerState.Off, app.sleepTimer.state.value)
            Thread.sleep(1300)
            val saved = app.database.musicDao().playback()!!
            assertTrue(saved.queueJson.contains(track.trackId))
            assertTrue(saved.shuffle)
            assertEquals(Player.REPEAT_MODE_ALL, saved.repeatMode)
            val stat = app.repository.statistics.first().first { it.trackId == track.trackId }
            assertTrue(stat.listenedMs > 0)
            assertEquals(0L, stat.plays)

            val notifications = context.getSystemService(NotificationManager::class.java)
            fun hasMediaNotification() = notifications.activeNotifications.any {
                it.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                instrumentation.runOnMainSync {
                    player.seekTo(5_000)
                    player.play()
                }
                awaitCondition { player.isPlaying && player.currentPosition >= 5_500 && hasMediaNotification() }
                // Removing the task must disconnect the still-bound controller and stop playback.
                scenario.onActivity { it.finishAndRemoveTask() }
                awaitCondition { !player.isConnected && !hasMediaNotification() }
            }
            withTimeout(5_000) {
                while (true) {
                    val savedAfterRemoval = app.database.musicDao().playback()
                    if (savedAfterRemoval != null && savedAfterRemoval.positionMs > 5_000) {
                        assertTrue(savedAfterRemoval.queueJson.contains(track.trackId))
                        break
                    }
                    delay(50)
                }
            }
            val reopened = MediaController.Builder(context, token).buildAsync().get(15, TimeUnit.SECONDS)
            try {
                awaitCondition {
                    reopened.currentMediaItem?.mediaId == track.trackId &&
                        reopened.currentPosition > 5_000 && !reopened.playWhenReady
                }
            } finally {
                instrumentation.runOnMainSync {
                    reopened.clearMediaItems()
                    reopened.release()
                }
            }
        } finally {
            app.settings.importEqualizer(originalEqualizer)
            app.settings.setRestoreQueue(originalRestoreQueue)
            controller?.let { player -> instrumentation.runOnMainSync {
                if (player.isConnected) {
                    player.stop()
                    player.clearMediaItems()
                }
                player.release()
            } }
            context.contentResolver.delete(uri, null, null)
        }
    }
}
