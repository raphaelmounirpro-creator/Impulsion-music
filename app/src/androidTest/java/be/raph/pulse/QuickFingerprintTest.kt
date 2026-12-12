package be.raph.pulse

import android.Manifest
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import be.raph.pulse.data.database.Favorite
import be.raph.pulse.data.database.MusicDatabase
import be.raph.pulse.data.database.MusicSourceEntity
import be.raph.pulse.data.database.Track
import be.raph.pulse.data.repository.MusicRepository
import be.raph.pulse.data.source.FileFingerprint
import be.raph.pulse.data.source.LocalDeleteResult
import be.raph.pulse.data.source.LocalMusicSource
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Real MediaStore files: tracks created before quick fingerprints (full SHA-256) keep their identity and user data
 * once their files are fingerprinted the quick way.
 */
@RunWith(AndroidJUnit4::class)
class QuickFingerprintTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val created = mutableListOf<Uri>()
    private lateinit var db: MusicDatabase
    private lateinit var source: LocalMusicSource
    private lateinit var repository: MusicRepository

    @Before fun setUp() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName,
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        source = LocalMusicSource(context)
        repository = MusicRepository(db, source)
    }

    @After fun tearDown() {
        db.close()
        created.forEach { runCatching { context.contentResolver.delete(it, null, null) } }
    }

    @Test fun trackFromBeforeQuickFingerprintsKeepsItsIdentity() = runBlocking {
        val uri = tone(frequency = 523, seconds = 150)
        val legacy = context.contentResolver.openInputStream(uri)!!.use { FileFingerprint.full(it) }
        // The row as version 1.1 left it, after the 5 → 6 migration; the empty stamp makes the scan hash the file again.
        val dao = db.musicDao()
        dao.upsertSource(MusicSourceEntity(source.sourceId, "Musique du téléphone"))
        dao.upsertTracks(listOf(Track("stable", source.sourceId, uri.lastPathSegment!!, uri.toString(), "Titre", "Artiste", "Album", 0, null,
            fingerprint = legacy, sha256 = legacy)))
        dao.addFavorite(Favorite("stable"))

        repository.refresh()

        val track = requireNotNull(dao.track("stable")) { "The identity must survive" }
        assertTrue(track.available)
        assertTrue("The fingerprint becomes quick: ${track.fingerprint}", FileFingerprint.isQuick(track.fingerprint))
        assertEquals("The full hash stays, for old backups", legacy, track.sha256)
        assertTrue(dao.isFavorite("stable"))
        assertEquals(1, dao.allTracks().count { it.contentUri == uri.toString() })

        repository.refresh()
        assertEquals(track.fingerprint, dao.track("stable")!!.fingerprint)
    }

    @Test fun restoredRowFromAnOldBackupJoinsTheFileScannedSince() = runBlocking {
        val uri = tone(frequency = 659, seconds = 140)
        repository.refresh()
        val dao = db.musicDao()
        val present = dao.allTracks().single { it.contentUri == uri.toString() }
        assertTrue(FileFingerprint.isQuick(present.fingerprint))
        val legacy = context.contentResolver.openInputStream(uri)!!.use { FileFingerprint.full(it) }
        // What restoring a version 1.1 backup leaves when no current fingerprint matched: an unavailable row.
        dao.upsertTracks(listOf(Track("ancien", source.sourceId, "999999", "", "Titre", "Artiste", "Album", present.durationMs, null,
            fingerprint = legacy, available = false, sha256 = legacy)))
        dao.addFavorite(Favorite("ancien"))

        repository.refresh()

        assertNull("The old row is merged into the present file", dao.track("ancien"))
        assertTrue("Its favorite moved", dao.isFavorite(present.trackId))
        assertEquals(legacy, dao.track(present.trackId)!!.sha256)
    }

    @Test fun deletionChecksTheQuickFingerprint() = runBlocking {
        val uri = tone(frequency = 784, seconds = 135)
        repository.refresh()
        val track = db.musicDao().allTracks().single { it.contentUri == uri.toString() }

        val wrong = runCatching { source.delete(track.externalId, track.contentUri, track.mediaPath, "q1:" + "0".repeat(64), retry = false) }
        assertTrue("A different file is never deleted", wrong.isFailure)
        val result = source.delete(track.externalId, track.contentUri, track.mediaPath, track.fingerprint, retry = false)
        assertTrue("$result", Build.VERSION.SDK_INT < 30 || result is LocalDeleteResult.NeedsConsent)
    }

    /** A mono 8 kHz WAV over 2 MiB, so the quick fingerprint reads only both ends. */
    private fun tone(frequency: Int, seconds: Int): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "Pulse_QA_${UUID.randomUUID().toString().take(8)}.wav")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/PulseQA")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)!!
        created += uri
        val rate = 8000
        val samples = rate * seconds
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + samples * 2); put("WAVEfmt ".toByteArray()); putInt(16)
            putShort(1); putShort(1); putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(samples * 2)
        }
        context.contentResolver.openOutputStream(uri)!!.use { stream ->
            stream.write(header.array())
            val second = ByteBuffer.allocate(rate * 2).order(ByteOrder.LITTLE_ENDIAN)
            repeat(rate) { sample -> second.putShort((kotlin.math.sin(2 * Math.PI * frequency * sample / rate) * 1000).toInt().toShort()) }
            repeat(seconds) { stream.write(second.array()) }
        }
        context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        assertTrue(samples * 2 > 2 * FileFingerprint.EDGE)
        return uri
    }
}
