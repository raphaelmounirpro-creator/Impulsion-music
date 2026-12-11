package be.raph.pulse

import androidx.room.InvalidationTracker
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import be.raph.pulse.core.model.*
import be.raph.pulse.data.SettingsStore
import be.raph.pulse.data.backup.BackupManager
import be.raph.pulse.data.database.ListeningEvent
import be.raph.pulse.data.database.MusicDatabase
import be.raph.pulse.data.repository.MusicRepository
import be.raph.pulse.feature.library.LibraryIndex
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger

/** Rescans without writes, manual relinking, duplicate merging and removal of unavailable tracks, on a real Room database. */
@RunWith(AndroidJUnit4::class)
class LibraryMaintenanceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private class Source : MusicSource {
        override val sourceId = "test"
        var items = listOf(
            SourceTrack("1", "content://test/1", "École", "Cœur", "Été", 180_000, null, "original", "s1", trackNumber = 2, discNumber = 1, albumArtist = "Cœur", year = 2001, dateAddedSeconds = 50),
            SourceTrack("2", "content://test/2", "Autre", "Cœur", "Été", 200_000, null, "other", "s2", trackNumber = 1, discNumber = 1),
        )
        override suspend fun scan() = items
        override suspend fun resolvePlayback(externalId: String) = PlaybackResource("content://test/$externalId")
    }

    @Test fun unchangedRescanDoesNotInvalidateTracksButChangesDo() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        try {
            val source = Source()
            val repository = MusicRepository(db, source)
            repository.refresh()
            val stored = repository.tracks.first().first { it.externalId == "1" }
            assertEquals(2, stored.trackNumber)
            assertEquals(1, stored.discNumber)
            assertEquals("Cœur", stored.albumArtist)
            assertEquals(2001, stored.year)
            assertEquals(50L, stored.dateAdded)
            val invalidations = AtomicInteger()
            val observer = object : InvalidationTracker.Observer("Track") {
                override fun onInvalidated(tables: Set<String>) { invalidations.incrementAndGet() }
            }
            db.invalidationTracker.addObserver(observer)
            repository.refresh()
            Thread.sleep(700)
            assertEquals("An unchanged scan must not write", 0, invalidations.get())
            source.items = source.items.map { if (it.externalId == "2") it.copy(trackNumber = 9) else it }
            repository.refresh()
            val deadline = System.currentTimeMillis() + 5_000
            while (invalidations.get() == 0 && System.currentTimeMillis() < deadline) Thread.sleep(50)
            assertTrue("A real change must still be written", invalidations.get() > 0)
            assertEquals(9, repository.tracks.first().first { it.externalId == "2" }.trackNumber)
            db.invalidationTracker.removeObserver(observer)
        } finally { db.close() }
    }

    @Test fun relinkTransfersUserDataAndKeepsBackupsImportable() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        val restored = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        try {
            val source = Source()
            val repository = MusicRepository(db, source)
            repository.refresh()
            val original = repository.tracks.first().first { it.externalId == "1" }
            repository.toggleFavorite(original.trackId)
            repository.savePlaylist("p", "Sélection")
            repository.addToPlaylist("p", original.trackId)
            repository.toggleMood(original.trackId, Mood.Calm)
            db.musicDao().saveEvent(ListeningEvent("e", original.trackId, 10, 40_000, true))
            // Tags edited elsewhere: new bytes, new MediaStore entry, same title, artist and almost the same duration.
            source.items = listOf(source.items[0].copy(externalId = "3", contentUri = "content://test/3", fingerprint = "retagged", durationMs = 181_000), source.items[1])
            repository.refresh()
            val all = repository.tracks.first()
            val ghost = all.single { it.trackId == original.trackId }
            assertFalse(ghost.available)
            val other = all.single { it.externalId == "2" }
            val candidates = repository.relinkCandidates(ghost, all)
            assertEquals(listOf("3"), candidates.map { it.externalId })
            assertTrue("A different title is never offered", other !in candidates)
            try { repository.relink(ghost.trackId, other.trackId); fail("Non-matching files must be refused") } catch (_: IllegalArgumentException) { }
            val target = candidates.single()
            repository.relink(ghost.trackId, target.trackId)
            assertNull(db.musicDao().track(ghost.trackId))
            assertEquals(listOf(target.trackId), repository.favorites.first())
            assertEquals(target.trackId, repository.playlistTracks("p").first().single().trackId)
            assertEquals(target.trackId, repository.moods.first().single().trackId)
            assertEquals(target.trackId, repository.statistics.first().single().trackId)
            val backup = ByteArrayOutputStream()
            BackupManager(db, SettingsStore(context)).export(backup, false)
            BackupManager(restored, SettingsStore(context)).restore(ByteArrayInputStream(backup.toByteArray()))
            assertEquals(1, restored.musicDao().allEvents().size)
        } finally { db.close(); restored.close() }
    }

    @Test fun identicalCopiesAreMergedAutomaticallyWithoutLosingUserData() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        try {
            val source = Source()
            source.items = source.items + source.items[0].copy(externalId = "3", contentUri = "content://test/3", scanStamp = "s3", dateAddedSeconds = 90)
            val repository = MusicRepository(db, source)
            repository.refresh()
            val kept = repository.tracks.first().single { it.externalId == "1" }
            val copy = repository.tracks.first().single { it.externalId == "3" }
            // User data on both copies, as recorded before duplicates were merged.
            repository.toggleFavorite(copy.trackId)
            repository.savePlaylist("p", "Sélection")
            repository.addToPlaylist("p", kept.trackId)
            repository.addToPlaylist("p", copy.trackId)
            repository.toggleMood(copy.trackId, Mood.Focus)
            db.musicDao().saveEvent(ListeningEvent("e", copy.trackId, 10, 40_000, true))
            repository.refresh()
            assertEquals("The copy is still on the phone: its row stays", 3, repository.tracks.first().size)
            assertEquals(listOf(kept.trackId), repository.favorites.first())
            assertEquals(listOf(kept.trackId), repository.playlistTracks("p").first().map { it.trackId })
            assertEquals(kept.trackId, repository.moods.first().single().trackId)
            assertEquals(kept.trackId, repository.statistics.first().single().trackId)
            val index = LibraryIndex.build(repository.tracks.first())
            assertEquals(listOf("1", "2"), index.available.map { it.externalId }.sorted())
            assertEquals(mapOf(copy.trackId to kept.trackId), index.duplicates)
            // The kept file is deleted outside the app: its data follows the identical copy still present.
            source.items = source.items.filter { it.externalId != "1" }
            repository.refresh()
            assertNull(db.musicDao().track(kept.trackId))
            assertEquals(listOf(copy.trackId), repository.favorites.first())
            assertEquals(listOf(copy.trackId), repository.playlistTracks("p").first().map { it.trackId })
            assertEquals(copy.trackId, repository.moods.first().single().trackId)
            assertEquals(copy.trackId, repository.statistics.first().single().trackId)
            val after = LibraryIndex.build(repository.tracks.first())
            assertTrue(after.unavailable.isEmpty())
            assertTrue(after.duplicates.isEmpty())
        } finally { db.close() }
    }

    @Test fun onlyUnavailableTracksCanBeRemoved() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        try {
            val source = Source()
            val repository = MusicRepository(db, source)
            repository.refresh()
            val tracks = repository.tracks.first()
            tracks.forEach { repository.toggleFavorite(it.trackId) }
            repository.savePlaylist("p", "Sélection")
            tracks.forEach { repository.addToPlaylist("p", it.trackId) }
            assertEquals(0, repository.removeUnavailable(tracks.map { it.trackId }))
            assertEquals(2, repository.tracks.first().size)
            source.items = source.items.take(1)
            repository.refresh()
            assertEquals(1, repository.removeAllUnavailable())
            val remaining = repository.tracks.first().single()
            assertEquals("1", remaining.externalId)
            assertEquals(listOf(remaining.trackId), repository.favorites.first())
            assertEquals(listOf(remaining.trackId), repository.playlistTracks("p").first().map { it.trackId })
            assertEquals(0, repository.removeAllUnavailable())
        } finally { db.close() }
    }
}
