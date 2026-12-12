package be.raph.pulse.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import be.raph.pulse.core.model.SearchText

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Track ADD COLUMN scanStamp TEXT NOT NULL DEFAULT ''")
        db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS TrackSearch USING FTS4(trackId TEXT NOT NULL, text TEXT NOT NULL, tokenize=unicode61)")
        db.execSQL("CREATE TABLE IF NOT EXISTS MoodTag (trackId TEXT NOT NULL, mood TEXT NOT NULL, PRIMARY KEY(trackId,mood), FOREIGN KEY(trackId) REFERENCES Track(trackId) ON UPDATE NO ACTION ON DELETE NO ACTION)")
        db.query("SELECT trackId, title, artist, album FROM Track").use { cursor ->
            val insert = db.compileStatement("INSERT INTO TrackSearch(trackId, text) VALUES(?, ?)")
            while (cursor.moveToNext()) {
                insert.bindString(1, cursor.getString(0))
                insert.bindString(2, SearchText.document(cursor.getString(1), cursor.getString(2), cursor.getString(3)))
                insert.executeInsert()
            }
            insert.close()
        }
    }
}

/** Adds album ordering metadata. Existing rows keep their identity; the next scan fills the values. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf(
            "trackNumber INTEGER NOT NULL DEFAULT 0",
            "discNumber INTEGER NOT NULL DEFAULT 0",
            "albumArtist TEXT NOT NULL DEFAULT ''",
            "year INTEGER NOT NULL DEFAULT 0",
            "dateAdded INTEGER NOT NULL DEFAULT 0",
        ).forEach { column -> db.execSQL("ALTER TABLE Track ADD COLUMN $column") }
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Track ADD COLUMN mediaPath TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE MusicSourceEntity ADD COLUMN scanToken TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_ListeningEvent_startedAt ON ListeningEvent(startedAt)")
    }
}



/**
 * Adds genre and Impulsion Music covers, user corrections and online lookup results. tagsVersion 0 makes the next
 * scan read each file's tags again (without recomputing fingerprints); the search index gains file names.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Track ADD COLUMN genre TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE Track ADD COLUMN coverPath TEXT")
        db.execSQL("ALTER TABLE Track ADD COLUMN coverOrigin TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE Track ADD COLUMN tagsVersion INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS MetadataOverride (trackId TEXT NOT NULL, title TEXT, artist TEXT, album TEXT, albumArtist TEXT, genre TEXT, year INTEGER, " +
                "coverPath TEXT, coverOrigin TEXT, PRIMARY KEY(trackId), FOREIGN KEY(trackId) REFERENCES Track(trackId) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS MetadataLookup (trackId TEXT NOT NULL, status TEXT NOT NULL, attemptedAt INTEGER NOT NULL, proposalJson TEXT, " +
                "PRIMARY KEY(trackId), FOREIGN KEY(trackId) REFERENCES Track(trackId) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_MetadataLookup_status ON MetadataLookup(status)")
        db.execSQL("DELETE FROM TrackSearch")
        db.query("SELECT trackId, title, artist, album, mediaPath FROM Track").use { cursor ->
            val insert = db.compileStatement("INSERT INTO TrackSearch(trackId, text) VALUES(?, ?)")
            while (cursor.moveToNext()) {
                insert.bindString(1, cursor.getString(0))
                insert.bindString(2, SearchText.document(cursor.getString(1), cursor.getString(2), cursor.getString(3), fileName = cursor.getString(4)))
                insert.executeInsert()
            }
            insert.close()
        }
    }
}

/**
 * Quick fingerprints (version 1.2). Every fingerprint stored so far is a full SHA-256: it is copied into the new
 * sha256 column, which lets later scans and backups recognise these tracks once their fingerprint becomes quick.
 * No identity changes here: fingerprints are only replaced by the scan, track by track, when a file is hashed again.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Track ADD COLUMN sha256 TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE Track SET sha256 = fingerprint WHERE fingerprint != '' AND fingerprint NOT LIKE 'q1:%'")
    }
}

val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
