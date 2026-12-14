package be.raph.pulse

import android.Manifest
import android.content.ComponentName
import android.content.ContentValues
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSessionManager.RemoteUserInfo
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import be.raph.pulse.data.database.folder
import be.raph.pulse.playback.PlaybackService
import be.raph.pulse.playback.normalizeController
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class RemotePlaybackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as PulseApplication

    @Test @SdkSuppress(minSdkVersion = 28)
    @androidx.annotation.OptIn(UnstableApi::class)
    fun missingPackagePreservesFrameworkCallerWithoutClaimingAnApp() {
        val known = RemoteUserInfo("test.controller", 1024, 2034)
        assertSame(known, normalizeController(known))
        val unknown = normalizeController(RemoteUserInfo("", known.pid, known.uid))
        assertEquals(MediaSession.ControllerInfo.LEGACY_CONTROLLER_PACKAGE_NAME, unknown.packageName)
        assertEquals(known.pid, unknown.pid)
        assertEquals(known.uid, unknown.uid)
    }

    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
    }

    private fun children(browser: MediaBrowser, parent: String): List<MediaBrowser.MediaItem> {
        val result = CompletableFuture<List<MediaBrowser.MediaItem>>()
        instrumentation.runOnMainSync {
            browser.subscribe(parent, object : MediaBrowser.SubscriptionCallback() {
                override fun onChildrenLoaded(parentId: String, children: MutableList<MediaBrowser.MediaItem>) {
                    result.complete(children)
                }
                override fun onError(parentId: String) { result.completeExceptionally(AssertionError(parentId)) }
            })
        }
        return result.get(15, TimeUnit.SECONDS)
    }

    private fun await(message: String, condition: () -> Boolean) {
        repeat(150) {
            if (condition()) return
            Thread.sleep(100)
        }
        fail(message)
    }

    @Test @SdkSuppress(minSdkVersion = 30)
    fun frameworkBrowserPlaysPlaylistAndLockedPhoneAcceptsRemoteControls() = runBlocking {
        instrumentation.uiAutomation.grantRuntimePermission(app.packageName,
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
        val playlistId = UUID.randomUUID().toString()
        val files = mutableListOf<Uri>()
        var pendingBrowser: MediaBrowser? = null
        var controls: MediaController.TransportControls? = null
        var favorite: String? = null
        try {
            for (seconds in 60..61) {
                val uri = app.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, "RemoteQA-$seconds.wav")
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/PulseQA")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                })!!
                files += uri
                val bytes = 16_000 * seconds
                val wav = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put("RIFF".toByteArray()); putInt(bytes + 36); put("WAVEfmt ".toByteArray())
                    putInt(16); putShort(1); putShort(1); putInt(8000); putInt(16000)
                    putShort(2); putShort(16); put("data".toByteArray()); putInt(bytes)
                }
                app.contentResolver.openOutputStream(uri)!!.use { it.write(wav.array()) }
                app.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            }
            app.repository.refresh()
            val library = app.repository.tracks.first()
            val tracks = files.reversed().map { uri -> library.first { it.contentUri == uri.toString() } }
            app.repository.savePlaylist(playlistId, "QA controls")
            tracks.forEach { app.repository.addToPlaylist(playlistId, it.trackId) }
            if (tracks.first().trackId !in app.repository.favorites.first()) {
                favorite = tracks.first().trackId
                app.repository.toggleFavorite(favorite)
            }
            val connected = CompletableFuture<Unit>()
            instrumentation.runOnMainSync {
                pendingBrowser = MediaBrowser(app, ComponentName(app, PlaybackService::class.java),
                    object : MediaBrowser.ConnectionCallback() {
                        override fun onConnected() { connected.complete(Unit) }
                        override fun onConnectionFailed() { connected.completeExceptionally(AssertionError("Browser rejected")) }
                    }, null)
                pendingBrowser!!.connect()
            }
            connected.get(15, TimeUnit.SECONDS)
            val browser = checkNotNull(pendingBrowser)
            val root = children(browser, browser.root)
            assertEquals(listOf("tracks", "favorites", "playlists", "albums"), root.map { it.mediaId })
            assertTrue(root.all { it.isBrowsable && !it.isPlayable })
            assertTrue(children(browser, "favorites").any { it.mediaId == "favorites/${tracks.first().trackId}" })
            assertTrue(children(browser, "albums").any { it.isBrowsable })
            val folder = checkNotNull(tracks.first().folder)
            app.settings.setFolderExcluded(folder, true)
            try {
                assertFalse(children(browser, "tracks").any { song -> tracks.any { song.mediaId == "tracks/${it.trackId}" } })
            } finally {
                app.settings.setFolderExcluded(folder, false)
            }
            val playlist = children(browser, "playlists").first { it.mediaId == "playlists/$playlistId" }
            val songs = children(browser, playlist.mediaId!!)
            assertEquals(tracks.map { it.trackId }, songs.map { it.mediaId!!.substringAfterLast('/') })
            assertTrue(songs.all { it.isPlayable && !it.isBrowsable && it.description.mediaUri == null })
            val remote = MediaController(app, browser.sessionToken)
            controls = remote.transportControls
            fun current(index: Int) = remote.metadata?.description?.mediaId == tracks[index].trackId
            fun playing() = remote.playbackState?.state == PlaybackState.STATE_PLAYING
            controls.playFromMediaId(songs[0].mediaId!!, null)
            await("Selected song with queue") { playing() && current(0) && remote.queue?.size == 2 }
            await("Next advertised") { (remote.playbackState?.actions ?: 0L) and PlaybackState.ACTION_SKIP_TO_NEXT != 0L }
            shell("input keyevent 223")
            controls.skipToNext()
            await("Next via transport") { current(1) && playing() }
            controls.skipToPrevious()
            await("Previous via transport") { current(0) && playing() }
            shell("cmd media_session dispatch next")
            await("Next via media key") { current(1) && playing() }
            shell("cmd media_session dispatch previous")
            await("Previous via media key") { current(0) && playing() }
            shell("cmd media_session dispatch pause")
            await("Pause via media key") { remote.playbackState?.state == PlaybackState.STATE_PAUSED }
            shell("cmd media_session dispatch play")
            await("Play via media key") { playing() }
            controls.playFromMediaId(songs[1].mediaId!!, null)
            await("Selected second song") { current(1) && playing() }
        } finally {
            shell("input keyevent 224")
            controls?.stop()
            instrumentation.runOnMainSync { pendingBrowser?.disconnect() }
            favorite?.let { app.repository.toggleFavorite(it) }
            app.repository.deletePlaylist(playlistId)
            files.forEach { app.contentResolver.delete(it, null, null) }
        }
    }
}
