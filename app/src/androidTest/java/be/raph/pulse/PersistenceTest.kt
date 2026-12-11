package be.raph.pulse

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import be.raph.pulse.core.model.*
import be.raph.pulse.data.database.*
import be.raph.pulse.data.repository.MusicRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersistenceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private class Source : MusicSource {
        override val sourceId = "test"
        var items = listOf(SourceTrack("1", "content://test/1", "100%_Test", "Artiste", "Album", 60_000, null, "hash"))
        var fail = false
        override suspend fun scan(): List<SourceTrack> { if (fail) throw SecurityException(); return items }
        override suspend fun resolvePlayback(externalId: String) = PlaybackResource("content://test/$externalId")
    }
    @Test fun favoritesAndOrderedPlaylistsSurviveRescanAndReopen() = runBlocking {
        val file = "persistence-test.db"
        context.deleteDatabase(file)
        var db = Room.databaseBuilder(context, MusicDatabase::class.java, file).build()
        try {
            val source = Source()
            var repository = MusicRepository(db, source)
            repository.refresh()
            val track = repository.tracks.first().single()
            repository.toggleFavorite(track.trackId)
            repository.savePlaylist("p", "Sélection")
            repository.addToPlaylist("p", track.trackId)
            repository.addToPlaylist("p", track.trackId)
            assertEquals(1, repository.playlistTracks("p").first().size)
            source.items = emptyList()
            repository.refresh()
            assertFalse(repository.tracks.first().single().available)
            assertEquals(listOf(track.trackId), repository.favorites.first())
            assertEquals(track.trackId, repository.playlistTracks("p").first().single().trackId)
            db.close()
            db = Room.databaseBuilder(context, MusicDatabase::class.java, file).build()
            repository = MusicRepository(db, source)
            assertEquals(listOf(track.trackId), repository.favorites.first())
            assertEquals("Sélection", repository.playlists.first().single().name)
            source.items = listOf(SourceTrack("99", "content://test/99", "100%_Test", "Artiste", "Album", 60_000, null, "hash"))
            repository.refresh()
            assertEquals(track.trackId, repository.tracks.first().single().trackId)
            assertTrue(repository.tracks.first().single().available)
            assertEquals(1, repository.search("%_").first().size)
            source.fail = true
            try { repository.refresh(); fail("Permission must fail") } catch (_: SecurityException) { }
            assertTrue(repository.tracks.first().single().available)
            repository.deletePlaylist("p")
            assertTrue(repository.playlistTracks("p").first().isEmpty())
            assertEquals(1, repository.tracks.first().size)
        } finally { db.close(); context.deleteDatabase(file) }
    }

    @Test fun playlistOrderAndListeningEventsArePersistedWithoutDoubleCounting() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        try {
            val source = Source().apply { items = items + items.single().copy(externalId = "2", fingerprint = "second", title = "Autre") }
            val repository = MusicRepository(db, source)
            repository.refresh()
            val tracks = repository.tracks.first()
            repository.savePlaylist("p", "Ordre")
            tracks.forEach { repository.addToPlaylist("p", it.trackId) }
            repository.moveInPlaylist("p", tracks.last().trackId, -1)
            assertEquals(tracks.last().trackId, repository.playlistTracks("p").first().first().trackId)
            repository.removeFromPlaylist("p", tracks.first().trackId)
            assertEquals(1, repository.playlistTracks("p").first().size)
            val event = ListeningEvent("session", tracks.first().trackId, 100L, 30_000, true)
            db.musicDao().saveEvent(event)
            db.musicDao().saveEvent(event.copy(listenedMs = 40_000))
            val stats = repository.statistics.first().single()
            assertEquals(1L, stats.plays)
            assertEquals(40_000L, stats.listenedMs)
            val state = PlaybackSnapshot(queueJson = "[]", index = 0, positionMs = 125L, repeatMode = 2, shuffle = true)
            db.musicDao().savePlayback(state)
            assertEquals(state, db.musicDao().playback())
        } finally { db.close() }
    }
}
