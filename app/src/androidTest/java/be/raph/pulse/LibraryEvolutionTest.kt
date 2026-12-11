package be.raph.pulse

import android.Manifest
import android.content.ContentValues
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.filters.SdkSuppress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import android.util.Log
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import be.raph.pulse.core.model.MusicSource
import be.raph.pulse.core.model.PlaybackResource
import be.raph.pulse.core.model.SourceTrack
import be.raph.pulse.data.database.ListeningEvent
import be.raph.pulse.data.database.MusicDatabase
import be.raph.pulse.data.repository.M3uEntry
import be.raph.pulse.data.repository.MusicRepository
import be.raph.pulse.data.source.LocalDeleteResult
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryEvolutionTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private class Collection(size: Int) : MusicSource {
        override val sourceId = "test"
        var generation = "one"
        var scans = 0
        var items = List(size) { index ->
            SourceTrack("$index", "content://test/$index", "Titre $index", "Artiste", "Album", 60_000, null,
                "hash-$index", mediaPath = "/storage/Music/Test/$index.wav")
        }
        override suspend fun changeToken() = generation
        override suspend fun scan(): List<SourceTrack> {
            scans++
            return items
        }
        override suspend fun resolvePlayback(externalId: String) = PlaybackResource("content://test/$externalId")
    }

    @Test fun persistsTokenAcrossDatabaseReopenAndMeasuresUnchangedCollection() = runBlocking {
        val name = "library-evolution-test.db"
        val source = Collection(10_000)
        context.deleteDatabase(name)
        try {
            Room.databaseBuilder(context, MusicDatabase::class.java, name).build().useDatabase { db ->
                MusicRepository(db, source).refresh()
            }
            Room.databaseBuilder(context, MusicDatabase::class.java, name).build().useDatabase { db ->
                val repository = MusicRepository(db, source)
                val start = SystemClock.elapsedRealtimeNanos()
                assertNull(repository.refreshIfChanged { fail("No scan expected") })
                val reopenMs = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
                assertEquals(1, source.scans)
                val skip = medianMillis { assertNull(repository.refreshIfChanged {}) }
                val rescan = medianMillis { repository.refresh() }
                Log.i("PulseQa", "10k library: cold check=$reopenMs ms, warm median skip=$skip ms, rescan=$rescan ms")
                source.items = source.items.dropLast(1)
                source.generation = "two"
                assertNotNull(repository.refreshIfChanged {})
                assertEquals(1, repository.tracks.first().count { !it.available })
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test fun retainsMissingM3uEntriesAndMeasuresPeriodQueriesOnLongHistory() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build().useDatabase { db ->
            val source = Collection(1000)
            val repository = MusicRepository(db, source)
            repository.refresh()
            val entries = listOf(M3uEntry("Test/5.wav", null, 0), M3uEntry("6.wav", null, 0), M3uEntry("absent.wav", null, 0))
            val preview = repository.previewM3u(entries)
            assertNull(preview[1].automatic)
            val manuallySelected = preview[1].candidates.single().trackId
            val id = repository.importM3u("Essai", preview, mapOf(1 to manuallySelected))
            val playlist = repository.playlistTracks(id).first()
            assertTrue(playlist.first().available)
            assertEquals(manuallySelected, playlist[1].trackId)
            assertFalse(playlist.last().available)
            assertEquals("absent.wav", playlist.last().mediaPath)

            val dao = db.musicDao()
            val tracks = dao.allTracks().filter { it.available }
            db.withTransaction {
                repeat(100_000) { index ->
                    dao.saveEvent(ListeningEvent("e$index", tracks[index % tracks.size].trackId, index.toLong(), 500, index % 2 == 0))
                }
            }
            assertEquals(50_000L, dao.statistics().first().sumOf { it.plays })
            assertEquals(25L, dao.statisticsBetween(99_900, 99_950).first().sumOf { it.plays })
            assertEquals(50L, dao.statisticsBetween(99_900, 100_000).first().sumOf { it.plays })
            assertEquals(50_000L, dao.statisticsBetween(99_900, 100_000).first().sumOf { it.listenedMs })
            val all = medianMillis { dao.statistics().first() }
            val period = medianMillis { dao.statisticsBetween(99_900, 100_000).first() }
            Log.i("PulseQa", "100k events: median all=$all ms, last 100 events=$period ms")
        }
        Unit
    }

    @SdkSuppress(minSdkVersion = 30)
    @Test fun mediaStoreNotifiesWhileAFileIsAddedAndRemoved() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val resolver = context.contentResolver
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, permission)
        val app = context.applicationContext as PulseApplication
        val signals = Channel<Unit>(Channel.CONFLATED)
        val observer = launch { app.localMusicSource.changes().collect { signals.trySend(Unit) } }
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "Pulse-observer-QA.wav")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/PulseQA")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        var created: android.net.Uri? = null
        try {
            withTimeout(15_000) { signals.receive() } // Registration completed.
            val uri = requireNotNull(resolver.insert(collection, values))
            created = uri
            val wav = ByteBuffer.allocate(16044).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()); putInt(16036); put("WAVEfmt ".toByteArray())
                putInt(16); putShort(1); putShort(1); putInt(8000); putInt(16000)
                putShort(2); putShort(16); put("data".toByteArray()); putInt(16000)
            }
            resolver.openOutputStream(uri)!!.use { it.write(wav.array()) }
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            withTimeout(15_000) {
                do {
                    signals.receive()
                    app.repository.refreshIfChanged {}
                } while (app.repository.tracks.first().none { it.available && it.contentUri == uri.toString() })
            }
            val added = app.repository.tracks.first().single { it.available && it.contentUri == uri.toString() }
            assertTrue(added.mediaPath.endsWith("/Music/PulseQA/Pulse-observer-QA.wav"))
            val source = app.localMusicSource
            assertTrue(runCatching {
                source.delete(added.externalId, added.contentUri, added.mediaPath, "empreinte obsolète", retry = false)
            }.exceptionOrNull() is IllegalStateException)
            assertTrue(source.delete(added.externalId, added.contentUri, added.mediaPath, added.fingerprint, retry = false)
                is LocalDeleteResult.NeedsConsent)
            resolver.openFileDescriptor(uri, "r")!!.close() // Preparing consent has not deleted the file.
            resolver.delete(uri, null, null)
            created = null
            withTimeout(15_000) {
                do {
                    signals.receive()
                    app.repository.refreshIfChanged {}
                } while (app.repository.tracks.first().single { it.trackId == added.trackId }.available)
            }
        } finally {
            observer.cancel()
            created?.let { resolver.delete(it, null, null) }
        }
    }

    private inline fun MusicDatabase.useDatabase(block: (MusicDatabase) -> Unit) {
        try {
            block(this)
        } finally {
            close()
        }
    }

    private suspend fun medianMillis(block: suspend () -> Unit): Double =
        List(7) {
            val start = SystemClock.elapsedRealtimeNanos()
            block()
            (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
        }.sorted()[3]
}
