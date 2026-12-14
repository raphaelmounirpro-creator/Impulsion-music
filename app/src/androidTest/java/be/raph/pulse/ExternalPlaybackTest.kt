package be.raph.pulse

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.media.session.MediaController as PlatformController
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionToken
import androidx.media3.session.legacy.MediaBrowserCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import be.raph.pulse.playback.PlaybackService
import be.raph.pulse.playback.PlaybackSessionCallback
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class ExternalPlaybackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun untrustedControllersReceiveNavigationWithoutQueueMutation() {
        instrumentation.runOnMainSync {
            val player = ExoPlayer.Builder(context).build()
            val callback = PlaybackSessionCallback((context.applicationContext as PulseApplication).diagnostics, Process.myUid())
            val session = MediaSession.Builder(context, player).setId("transport-permissions-test").setCallback(callback).build()
            try {
                val untrusted = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
                    "be.raph.externaltest", 0, Process.myUid() + 1,
                    MediaSession.ControllerInfo.LEGACY_CONTROLLER_VERSION, 0, false, Bundle.EMPTY, false,
                )
                // The queue is empty at connection time. Grants must stay valid for later playlist updates.
                assertFalse(player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
                val result = callback.onConnectAsync(session, untrusted).get(1, TimeUnit.SECONDS)
                assertTrue(result.isAccepted)
                with(result.availablePlayerCommands) {
                    assertTrue(contains(Player.COMMAND_PLAY_PAUSE))
                    assertTrue(contains(Player.COMMAND_SEEK_TO_PREVIOUS))
                    assertTrue(contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
                    assertTrue(contains(Player.COMMAND_SEEK_TO_NEXT))
                    assertTrue(contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
                    assertFalse(contains(Player.COMMAND_SET_MEDIA_ITEM))
                    assertFalse(contains(Player.COMMAND_CHANGE_MEDIA_ITEMS))
                    assertFalse(contains(Player.COMMAND_RELEASE))
                }
            } finally {
                session.release()
                player.release()
            }
        }
    }

    @Test fun media3AndPlatformTransportFollowTheSameLiveQueue() = runBlocking {
        val settings = (context.applicationContext as PulseApplication).settings
        val shouldRestore = settings.restoreQueue.first()
        settings.setRestoreQueue(false)
        try {
            verifyLiveQueueTransport()
        } finally {
            settings.setRestoreQueue(shouldRestore)
        }
    }

    @SuppressLint("RestrictedApi")
    private fun verifyLiveQueueTransport() {
        val component = ComponentName(context, PlaybackService::class.java)
        val token = SessionToken(context, component)
        val editor = MediaController.Builder(context, token).buildAsync().get(15, TimeUnit.SECONDS)
        var observer: MediaController? = null
        var browser: MediaBrowserCompat? = null
        val audio = File.createTempFile("external-playback-", ".wav", context.cacheDir)
        try {
            val remote = MediaController.Builder(context, token).buildAsync().get(15, TimeUnit.SECONDS)
            observer = remote
            var commandUpdates = 0
            var platform: PlatformController? = null
            var browsedTitles: List<String?> = emptyList()
            val connected = CountDownLatch(1)
            instrumentation.runOnMainSync {
                remote.addListener(object : Player.Listener {
                    override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                        commandUpdates++
                    }
                })
                browser = MediaBrowserCompat(context, component, object : MediaBrowserCompat.ConnectionCallback() {
                    override fun onConnected() {
                        val library = requireNotNull(browser)
                        platform = PlatformController(context, library.sessionToken.token)
                        val page = Bundle().apply {
                            putInt(MediaBrowserCompat.EXTRA_PAGE, 0)
                            putInt(MediaBrowserCompat.EXTRA_PAGE_SIZE, 100)
                        }
                        library.subscribe(library.root, page, object : MediaBrowserCompat.SubscriptionCallback() {
                            override fun onChildrenLoaded(parentId: String?, children: List<MediaBrowserCompat.MediaItem>?, options: Bundle?) {
                                val playlists = children?.singleOrNull { it.mediaId == "playlists" && it.isBrowsable } ?: return
                                library.subscribe(playlists.mediaId!!, page, object : MediaBrowserCompat.SubscriptionCallback() {
                                    override fun onChildrenLoaded(parentId: String?, children: List<MediaBrowserCompat.MediaItem>?, options: Bundle?) {
                                        val queueId = children?.singleOrNull { it.mediaId == "queue" && it.isBrowsable }?.mediaId ?: return
                                        library.subscribe(queueId, page, object : MediaBrowserCompat.SubscriptionCallback() {
                                            override fun onChildrenLoaded(parentId: String?, children: List<MediaBrowserCompat.MediaItem>?, options: Bundle?) {
                                                browsedTitles = children.orEmpty().map { it.description.title?.toString() }
                                            }
                                        })
                                    }
                                })
                            }
                        })
                        connected.countDown()
                    }
                    override fun onConnectionFailed() { connected.countDown() }
                }, null).also { it.connect() }
                editor.pause()
                editor.repeatMode = Player.REPEAT_MODE_OFF
                editor.shuffleModeEnabled = false
                editor.clearMediaItems()
            }
            assertTrue("Platform media browser did not respond", connected.await(15, TimeUnit.SECONDS))
            val platformController = requireNotNull(platform) { "Platform media browser was rejected" }
            await("Empty queue before adding media") {
                remote.mediaItemCount == 0 && !remote.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            }

            writeSilentWave(audio)
            val items = listOf("a", "b", "c").map { id ->
                MediaItem.Builder().setMediaId(id).setUri(Uri.fromFile(audio))
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(id).build()).build()
            }
            instrumentation.runOnMainSync {
                editor.setMediaItems(items, 1, 0)
                editor.prepare()
            }
            await("Initial Media3 queue and skip commands") {
                remote.playbackState == Player.STATE_READY && remote.currentMediaItem?.mediaId == "b" &&
                    remote.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) &&
                    remote.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) && commandUpdates > 0
            }
            await("Initial browsable queue") { browsedTitles == listOf("a", "b", "c") }
            val skipActions = PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS
            await("Platform skip actions") { (platformController.playbackState?.actions ?: 0L) and skipActions == skipActions }

            fun commandThenExpect(id: String, command: () -> Unit) {
                instrumentation.runOnMainSync(command)
                await("Expected media item $id in both controllers") {
                    remote.currentMediaItem?.mediaId == id && editor.currentMediaItem?.mediaId == id
                }
            }
            commandThenExpect("c") { remote.seekToNextMediaItem() }
            await {
                !remote.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) &&
                    (platformController.playbackState?.actions ?: 0L) and PlaybackState.ACTION_SKIP_TO_NEXT == 0L
            }
            if (Build.VERSION.SDK_INT < 33) {
                await("Initial notification at end of queue") { mediaNotificationActions() == 2 }
                instrumentation.runOnMainSync { editor.repeatMode = Player.REPEAT_MODE_ALL }
                await("Next added to notification with repeat all") { mediaNotificationActions() == 3 }
                instrumentation.runOnMainSync { editor.repeatMode = Player.REPEAT_MODE_OFF }
                await("Next removed from notification with repeat off") { mediaNotificationActions() == 2 }
            }
            commandThenExpect("b") { remote.seekToPreviousMediaItem() }
            commandThenExpect("c") { remote.seekToNext() }
            commandThenExpect("b") { remote.seekToPrevious() }
            commandThenExpect("c") { platformController.transportControls.skipToNext() }
            commandThenExpect("b") { platformController.transportControls.skipToPrevious() }

            instrumentation.runOnMainSync {
                editor.moveMediaItem(2, 0)
                editor.removeMediaItem(1)
                editor.repeatMode = Player.REPEAT_MODE_ONE
            }
            await("Reordered Media3 queue") {
                remote.mediaItemCount == 2 && remote.getMediaItemAt(0).mediaId == "c" &&
                    remote.getMediaItemAt(1).mediaId == "b" && remote.repeatMode == Player.REPEAT_MODE_ONE
            }
            await("Reordered browsable queue") { browsedTitles == listOf("c", "b") }
            commandThenExpect("c") { remote.seekToPreviousMediaItem() }
            commandThenExpect("b") { remote.seekToNextMediaItem() }
            instrumentation.runOnMainSync { editor.repeatMode = Player.REPEAT_MODE_ALL }
            await { remote.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) }
            commandThenExpect("c") { platformController.transportControls.skipToNext() }

            instrumentation.runOnMainSync {
                editor.addMediaItem(items.first())
                editor.shuffleModeEnabled = true
            }
            await { remote.shuffleModeEnabled && remote.mediaItemCount == 3 }
            var shuffledNext = ""
            instrumentation.runOnMainSync {
                shuffledNext = remote.getMediaItemAt(remote.nextMediaItemIndex).mediaId
            }
            commandThenExpect(shuffledNext) { platformController.transportControls.skipToNext() }
            commandThenExpect("c") { remote.seekToPreviousMediaItem() }
            instrumentation.runOnMainSync { assertFalse(remote.playWhenReady) }
        } finally {
            instrumentation.runOnMainSync {
                editor.stop()
                editor.clearMediaItems()
                browser?.disconnect()
                observer?.release()
                editor.release()
            }
            audio.delete()
        }
    }

    private fun mediaNotificationActions(): Int? =
        context.getSystemService(NotificationManager::class.java).activeNotifications
            .firstOrNull { it.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) }
            ?.notification?.actions?.size

    private fun await(description: String = "Playback condition", condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 15_000
        while (SystemClock.elapsedRealtime() < deadline) {
            var satisfied = false
            instrumentation.runOnMainSync { satisfied = condition() }
            if (satisfied) return
            Thread.sleep(50)
        }
        fail("$description timed out")
    }

    private fun writeSilentWave(file: File) {
        val sampleRate = 8_000
        val audioBytes = sampleRate * 2 * 10
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + audioBytes)
            put("WAVEfmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(audioBytes)
        }
        file.outputStream().use { stream ->
            stream.write(header.array())
            stream.write(ByteArray(audioBytes))
        }
    }
}
