package be.raph.pulse

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import be.raph.pulse.core.model.*
import be.raph.pulse.data.SettingsStore
import be.raph.pulse.data.backup.BackupManager
import be.raph.pulse.data.database.*
import be.raph.pulse.data.repository.MusicRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class LibraryBackupTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule val migration=MigrationTestHelper(InstrumentationRegistry.getInstrumentation(),MusicDatabase::class.java.canonicalName!!,FrameworkSQLiteOpenHelperFactory())
    private class Source(private val count: Int): MusicSource {
        override val sourceId="test"
        override suspend fun scan()=(0 until count).map { SourceTrack("$it","content://test/$it","École $it","Cœur","Été",60_000,null,"hash-$it") }
        override suspend fun resolvePlayback(externalId: String)=PlaybackResource("content://test/$externalId")
    }
    @Test fun migrationPreservesFavoritesPlaylistsAndBuildsAccentIndex() {
        val name="migration-pulse.db"
        migration.createDatabase(name,1).apply {
            execSQL("INSERT INTO Track VALUES('stable','test','1','content://test/1','École','Cœur','Été',60000,NULL,'hash',1)")
            execSQL("INSERT INTO Favorite VALUES('stable')")
            execSQL("INSERT INTO Playlist VALUES('p','À garder')")
            execSQL("INSERT INTO PlaylistTrack VALUES('p','stable',0)")
            close()
        }
        migration.runMigrationsAndValidate(name,2,true,MIGRATION_1_2).apply {
            query("SELECT COUNT(*) FROM Favorite").use { assertTrue(it.moveToFirst()); assertEquals(1,it.getInt(0)) }
            query("SELECT COUNT(*) FROM PlaylistTrack").use { assertTrue(it.moveToFirst()); assertEquals(1,it.getInt(0)) }
            query("SELECT trackId FROM TrackSearch WHERE TrackSearch MATCH '\"ecole\"*'").use { assertTrue(it.moveToFirst()); assertEquals("stable",it.getString(0)) }
            close()
        }
        context.deleteDatabase(name)
    }
    @Test fun migrationToVersionThreeKeepsUserDataAndAddsOrderingColumns() {
        val name="migration-pulse-3.db"
        migration.createDatabase(name,2).apply {
            execSQL("INSERT INTO Track VALUES('stable','test','1','content://test/1','École','Cœur','Été',60000,NULL,'hash',1,'stamp')")
            execSQL("INSERT INTO Favorite VALUES('stable')")
            execSQL("INSERT INTO MoodTag VALUES('stable','Calme')")
            close()
        }
        migration.runMigrationsAndValidate(name,3,true,MIGRATION_2_3).apply {
            query("SELECT trackNumber, discNumber, albumArtist, year, dateAdded, scanStamp FROM Track WHERE trackId='stable'").use {
                assertTrue(it.moveToFirst())
                assertEquals(0,it.getInt(0)); assertEquals(0,it.getInt(1)); assertEquals("",it.getString(2)); assertEquals(0,it.getInt(3)); assertEquals(0L,it.getLong(4)); assertEquals("stamp",it.getString(5))
            }
            query("SELECT COUNT(*) FROM Favorite").use { assertTrue(it.moveToFirst()); assertEquals(1,it.getInt(0)) }
            query("SELECT COUNT(*) FROM MoodTag").use { assertTrue(it.moveToFirst()); assertEquals(1,it.getInt(0)) }
            close()
        }
        context.deleteDatabase(name)
    }
    @Test fun migrationToVersionSixKeepsFullHashesForRecognition() {
        val name="migration-pulse-6.db"
        val columns="trackId, sourceId, externalId, contentUri, title, artist, album, durationMs, artworkUri, fingerprint, available"
        migration.createDatabase(name,5).apply {
            execSQL("INSERT INTO Track($columns) VALUES('ancien','test','1','content://test/1','École','Cœur','Été',60000,NULL,'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad',1)")
            execSQL("INSERT INTO Track($columns) VALUES('vide','test','2','content://test/2','B','B','B',60000,NULL,'',1)")
            execSQL("INSERT INTO Favorite VALUES('ancien')")
            close()
        }
        migration.runMigrationsAndValidate(name,6,true,MIGRATION_5_6).apply {
            query("SELECT trackId, fingerprint, sha256 FROM Track ORDER BY trackId").use {
                assertTrue(it.moveToFirst())
                assertEquals("ancien",it.getString(0))
                assertEquals("Fingerprints are not rewritten by the migration","ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",it.getString(1))
                assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",it.getString(2))
                assertTrue(it.moveToNext())
                assertEquals("",it.getString(2))
            }
            query("SELECT COUNT(*) FROM Favorite").use { assertTrue(it.moveToFirst()); assertEquals(1,it.getInt(0)) }
            close()
        }
        context.deleteDatabase(name)
    }
    @Test fun backupFromBeforeQuickFingerprintsFindsTheConvertedTrack() = runBlocking {
        val db=Room.inMemoryDatabaseBuilder(context,MusicDatabase::class.java).build()
        val legacy="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        try {
            db.musicDao().upsertSource(MusicSourceEntity("local","Musique"))
            db.musicDao().upsertTracks(listOf(Track("ici","local","5","content://x/5","Titre","Artiste","Album",60_000,null,"q1:quick",sha256=legacy)))
            val backup=JSONObject().put("format","PulseMusic").put("version",1).put("playlistsOnly",false)
                .put("tracks",org.json.JSONArray().put(JSONObject().put("id","autre-appareil").put("source","local").put("external","12")
                    .put("title","Titre").put("artist","Artiste").put("album","Album").put("duration",60_000).put("fingerprint",legacy)))
                .put("playlists",org.json.JSONArray()).put("entries",org.json.JSONArray())
                .put("favorites",org.json.JSONArray().put("autre-appareil")).put("events",org.json.JSONArray())
            BackupManager(db,SettingsStore(context)).restore(ByteArrayInputStream(backup.toString().toByteArray()))
            assertEquals(listOf("ici"),db.musicDao().allTracks().map { it.trackId })
            assertTrue(db.musicDao().isFavorite("ici"))
        } finally { db.close() }
    }
    @Test fun fullMigrationChainOpensWithRoom() = runBlocking {
        val name="migration-pulse-chain.db"
        migration.createDatabase(name,1).apply {
            execSQL("INSERT INTO Track VALUES('stable','test','1','content://test/1','École','Cœur','Été',60000,NULL,'hash',1)")
            execSQL("INSERT INTO Playlist VALUES('p','À garder')")
            execSQL("INSERT INTO PlaylistTrack VALUES('p','stable',0)")
            close()
        }
        val db=Room.databaseBuilder(context,MusicDatabase::class.java,name).addMigrations(*ALL_MIGRATIONS).build()
        try {
            assertEquals("stable",db.musicDao().playlistTracks("p").first().single().trackId)
            assertEquals("stable",db.musicDao().searchIndexed("\"ecole*\"").first().single().trackId)
        } finally { db.close(); context.deleteDatabase(name) }
    }
    @Test fun tenThousandTracksRemainStableAndSearchWithoutAccents() = runBlocking {
        val db=Room.inMemoryDatabaseBuilder(context,MusicDatabase::class.java).build()
        try {
            val repository=MusicRepository(db,Source(10_000))
            val start=System.nanoTime()
            repository.refresh()
            val tracks=repository.tracks.first()
            assertEquals(10_000,tracks.size)
            val selected=repository.search("ecole 9999").first().single()
            assertEquals("École 9999",selected.title)
            assertEquals(500,repository.search("coeur").first().size)
            val original=tracks.associate { it.externalId to it.trackId }
            repository.refresh()
            assertEquals(original,repository.tracks.first().associate { it.externalId to it.trackId })
            android.util.Log.i("PulseBenchmark","10000 tracks, two scans and search: ${(System.nanoTime()-start)/1_000_000} ms")
            Unit
        } finally { db.close() }
    }
    @Test fun backupsMergeAcrossIdentitiesWithoutDuplicatesAndRejectBrokenData() = runBlocking {
        val sourceDb=Room.inMemoryDatabaseBuilder(context,MusicDatabase::class.java).build()
        val destination=Room.inMemoryDatabaseBuilder(context,MusicDatabase::class.java).build()
        val settings=SettingsStore(context)
        val original=settings.exportEqualizer()
        try {
            val repository=MusicRepository(sourceDb,Source(2))
            repository.refresh()
            val track=repository.tracks.first().first()
            repository.savePlaylist("mix","Ma playlist")
            repository.addToPlaylist("mix",track.trackId)
            repository.toggleFavorite(track.trackId)
            repository.toggleMood(track.trackId,Mood.Focus)
            sourceDb.metadataDao().saveOverride(MetadataOverride(track.trackId, title = "Correction locale", genre = "Jazz"))
            sourceDb.musicDao().saveEvent(ListeningEvent("event",track.trackId,1,40_000,true))
            settings.setEqualizer(EqualizerSettings(true,3,-1,2,listOf(EqualizerProfile("profile","Mon son",3,-1,2))))
            val stream=ByteArrayOutputStream()
            BackupManager(sourceDb,settings).export(stream,false)
            val target=MusicRepository(destination,Source(2))
            target.refresh()
            val local=target.tracks.first().first { it.fingerprint==track.fingerprint }
            assertNotEquals(track.trackId,local.trackId)
            val manager=BackupManager(destination,settings)
            repeat(2) { manager.restore(ByteArrayInputStream(stream.toByteArray())) }
            assertEquals(2,target.tracks.first().size)
            assertEquals(listOf(local.trackId),target.favorites.first())
            assertEquals(local.trackId,target.playlistTracks("mix").first().single().trackId)
            assertEquals(1L,target.statistics.first().single().plays)
            assertEquals(local.trackId,target.moods.first().single().trackId)
            assertEquals("Mon son",settings.equalizer.first().profiles.single().name)
            target.refresh()
            assertEquals("Correction locale",destination.musicDao().track(local.trackId)?.title)
            assertEquals("Jazz",destination.metadataDao().override(local.trackId)?.genre)
            val old = JSONObject(stream.toString("UTF-8")).put("version", 1)
            old.remove("corrections")
            manager.restore(old.toString().byteInputStream())
            assertEquals("Correction locale",destination.musicDao().track(local.trackId)?.title)
            val broken=JSONObject(stream.toString("UTF-8"))
            broken.getJSONArray("entries").getJSONObject(0).put("track","does-not-exist")
            try { manager.restore(ByteArrayInputStream(broken.toString().toByteArray())); fail("Invalid backup must fail") } catch (_: IllegalArgumentException) { }
            assertEquals(1,target.playlists.first().size)
            assertEquals(2,target.tracks.first().size)
            val empty=Room.inMemoryDatabaseBuilder(context,MusicDatabase::class.java).build()
            try {
                val restore=BackupManager(empty,settings)
                restore.restore(ByteArrayInputStream(stream.toByteArray()))
                assertTrue(empty.musicDao().allTracks().all { !it.available && it.contentUri.isBlank() })
            } finally { empty.close() }
        } finally { settings.importEqualizer(original); sourceDb.close(); destination.close() }
    }
    @Test fun playlistsOnlyBackupOmitsHistoryAndProfiles() = runBlocking {
        val db=Room.inMemoryDatabaseBuilder(context,MusicDatabase::class.java).build()
        try {
            val repository=MusicRepository(db,Source(2)); repository.refresh()
            repository.savePlaylist("p","Sélection"); repository.addToPlaylist("p",repository.tracks.first().first().trackId)
            val output=ByteArrayOutputStream(); BackupManager(db,SettingsStore(context)).export(output,true)
            val root=JSONObject(output.toString("UTF-8"))
            assertEquals(1,root.getJSONArray("tracks").length())
            assertEquals(0,root.getJSONArray("events").length())
            assertFalse(root.has("equalizer"))
        } finally { db.close() }
    }
}
