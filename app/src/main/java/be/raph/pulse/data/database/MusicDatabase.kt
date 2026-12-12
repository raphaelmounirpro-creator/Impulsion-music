package be.raph.pulse.data.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(indices = [Index(value = ["sourceId", "externalId"]), Index("fingerprint"), Index("title"), Index("artist"), Index("album")])
data class Track(
    @PrimaryKey val trackId: String,
    val sourceId: String,
    val externalId: String,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUri: String?,
    val fingerprint: String,
    val available: Boolean = true,
    @ColumnInfo(defaultValue = "''") val scanStamp: String = "",
    @ColumnInfo(defaultValue = "0") val trackNumber: Int = 0,
    @ColumnInfo(defaultValue = "0") val discNumber: Int = 0,
    @ColumnInfo(defaultValue = "''") val albumArtist: String = "",
    @ColumnInfo(defaultValue = "0") val year: Int = 0,
    /** Seconds since epoch, as reported by MediaStore. */
    @ColumnInfo(defaultValue = "0") val dateAdded: Long = 0,
    @ColumnInfo(defaultValue = "''") val mediaPath: String = "",
    @ColumnInfo(defaultValue = "''") val genre: String = "",
    /** Cover stored by Impulsion Music (see [be.raph.pulse.data.source.ArtworkStore]); [artworkUri] remains the MediaStore album link. */
    val coverPath: String? = null,
    @ColumnInfo(defaultValue = "''") val coverOrigin: String = "",
    /** Version of the tag reader that filled the descriptive fields; older rows are read again without rehashing. */
    @ColumnInfo(defaultValue = "0") val tagsVersion: Int = 0,
    /** Full SHA-256 of the file when known: the fingerprint of rows created before quick fingerprints, kept to recognise them. */
    @ColumnInfo(defaultValue = "''") val sha256: String = "",
)

@Fts4(tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity
data class TrackSearch(val trackId: String, val text: String)

@Entity
data class MusicSourceEntity(@PrimaryKey val sourceId: String, val name: String, val scanToken: String? = null)

@Entity(primaryKeys = ["trackId", "mood"], foreignKeys = [ForeignKey(entity = Track::class, parentColumns = ["trackId"], childColumns = ["trackId"])])
data class MoodTag(val trackId: String, val mood: String)

@Entity
data class Playlist(@PrimaryKey val playlistId: String, val name: String)

@Entity(
    primaryKeys = ["playlistId", "trackId"],
    indices = [Index("trackId")],
    foreignKeys = [
        ForeignKey(entity = Playlist::class, parentColumns = ["playlistId"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Track::class, parentColumns = ["trackId"], childColumns = ["trackId"], onDelete = ForeignKey.NO_ACTION),
    ],
)
data class PlaylistTrack(val playlistId: String, val trackId: String, val position: Int)

@Entity(foreignKeys = [ForeignKey(entity = Track::class, parentColumns = ["trackId"], childColumns = ["trackId"])])
data class Favorite(@PrimaryKey val trackId: String)

@Entity(indices = [Index("trackId"), Index("startedAt")])
data class ListeningEvent(@PrimaryKey val eventId: String, val trackId: String, val startedAt: Long, val listenedMs: Long, val counted: Boolean)

@Entity
data class PlaybackSnapshot(@PrimaryKey val id: Int = 1, val queueJson: String, val index: Int, val positionMs: Long, val repeatMode: Int, val shuffle: Boolean)

data class TrackStats(val trackId: String, val plays: Long, val listenedMs: Long, val lastPlayed: Long)

private const val TRACK_STAT_COLUMNS = "SELECT trackId, SUM(CASE WHEN counted THEN 1 ELSE 0 END) AS plays, SUM(listenedMs) AS listenedMs, MAX(startedAt) AS lastPlayed"
private const val TRACK_STAT_ORDER = "GROUP BY trackId ORDER BY plays DESC, lastPlayed DESC"

@Dao
interface MusicDao {
    @Query("SELECT * FROM Track ORDER BY title COLLATE NOCASE")
    fun observeTracks(): Flow<List<Track>>

    @Query("SELECT * FROM Track WHERE sourceId = :sourceId")
    suspend fun sourceTracks(sourceId: String): List<Track>

    @Query("SELECT * FROM Track WHERE trackId = :id")
    suspend fun track(id: String): Track?

    @Query("SELECT * FROM Track WHERE trackId IN (:ids)")
    suspend fun tracks(ids: List<String>): List<Track>

    @Upsert
    suspend fun upsertTracks(tracks: List<Track>)

    @Upsert
    suspend fun upsertSource(source: MusicSourceEntity)

    @Query("SELECT scanToken FROM MusicSourceEntity WHERE sourceId = :sourceId")
    suspend fun scanToken(sourceId: String): String?

    @Query("UPDATE Track SET available = 0 WHERE trackId IN (:ids)")
    suspend fun markUnavailable(ids: List<String>)

    @Query("SELECT * FROM Track WHERE title LIKE :pattern ESCAPE '!' OR artist LIKE :pattern ESCAPE '!' OR album LIKE :pattern ESCAPE '!' ORDER BY title COLLATE NOCASE LIMIT 500")
    fun search(pattern: String): Flow<List<Track>>

    @Query("SELECT Track.* FROM Track JOIN TrackSearch ON Track.trackId = TrackSearch.trackId WHERE TrackSearch.text MATCH :query ORDER BY title COLLATE NOCASE LIMIT 500")
    fun searchIndexed(query: String): Flow<List<Track>>

    @Query("DELETE FROM TrackSearch WHERE trackId IN (:ids)")
    suspend fun deleteSearch(ids: List<String>)

    @Insert
    suspend fun insertSearch(entries: List<TrackSearch>)

    @Query("SELECT * FROM Track")
    suspend fun allTracks(): List<Track>

    @Query("SELECT * FROM Favorite")
    suspend fun allFavorites(): List<Favorite>

    @Query("SELECT * FROM Playlist")
    suspend fun allPlaylists(): List<Playlist>

    @Query("SELECT * FROM PlaylistTrack ORDER BY playlistId, position")
    suspend fun allEntries(): List<PlaylistTrack>

    @Query("SELECT * FROM ListeningEvent")
    suspend fun allEvents(): List<ListeningEvent>

    @Query("SELECT * FROM MoodTag")
    fun moods(): Flow<List<MoodTag>>

    @Query("SELECT * FROM MoodTag")
    suspend fun allMoods(): List<MoodTag>

    @Query("SELECT EXISTS(SELECT 1 FROM MoodTag WHERE trackId = :id AND mood = :mood)")
    suspend fun hasMood(id: String, mood: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMood(tag: MoodTag)

    @Query("DELETE FROM MoodTag WHERE trackId = :id AND mood = :mood")
    suspend fun removeMood(id: String, mood: String)

    @Query("SELECT trackId FROM Favorite")
    fun favorites(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addFavorite(favorite: Favorite)

    @Query("DELETE FROM Favorite WHERE trackId = :id")
    suspend fun removeFavorite(id: String)

    @Query("SELECT EXISTS(SELECT 1 FROM Favorite WHERE trackId = :id)")
    suspend fun isFavorite(id: String): Boolean

    @Query("SELECT * FROM Playlist ORDER BY name COLLATE NOCASE")
    fun playlists(): Flow<List<Playlist>>

    @Upsert
    suspend fun savePlaylist(playlist: Playlist)

    @Query("DELETE FROM Playlist WHERE playlistId = :id")
    suspend fun deletePlaylist(id: String)

    @Query("SELECT Track.* FROM Track INNER JOIN PlaylistTrack ON Track.trackId = PlaylistTrack.trackId WHERE playlistId = :id ORDER BY position")
    fun playlistTracks(id: String): Flow<List<Track>>

    @Query("SELECT * FROM PlaylistTrack WHERE playlistId = :id ORDER BY position")
    suspend fun playlistEntries(id: String): List<PlaylistTrack>

    @Upsert
    suspend fun saveEntries(entries: List<PlaylistTrack>)

    @Query("DELETE FROM PlaylistTrack WHERE playlistId = :playlist AND trackId = :track")
    suspend fun removeEntry(playlist: String, track: String)

    @Upsert
    suspend fun saveEvent(event: ListeningEvent)

    @Query("$TRACK_STAT_COLUMNS FROM ListeningEvent $TRACK_STAT_ORDER")
    fun statistics(): Flow<List<TrackStats>>

    @Query("$TRACK_STAT_COLUMNS FROM ListeningEvent INDEXED BY index_ListeningEvent_startedAt WHERE startedAt >= :since AND startedAt < :before $TRACK_STAT_ORDER")
    fun statisticsBetween(since: Long, before: Long): Flow<List<TrackStats>>

    @Upsert
    suspend fun savePlayback(state: PlaybackSnapshot)

    @Query("UPDATE PlaybackSnapshot SET `index` = :index, positionMs = :positionMs WHERE id = 1")
    suspend fun savePlaybackPosition(index: Int, positionMs: Long)

    @Query("SELECT * FROM PlaybackSnapshot WHERE id = 1")
    suspend fun playback(): PlaybackSnapshot?

    // Relinking an unavailable track: user data moves to the confirmed target, duplicates are dropped.
    @Query("UPDATE OR IGNORE PlaylistTrack SET trackId = :to WHERE trackId = :from")
    suspend fun movePlaylistEntries(from: String, to: String)

    @Query("UPDATE OR IGNORE MoodTag SET trackId = :to WHERE trackId = :from")
    suspend fun moveMoods(from: String, to: String)

    @Query("UPDATE ListeningEvent SET trackId = :to WHERE trackId = :from")
    suspend fun moveEvents(from: String, to: String)

    @Query("DELETE FROM PlaylistTrack WHERE trackId IN (:ids)")
    suspend fun deletePlaylistEntries(ids: List<String>)

    @Query("DELETE FROM MoodTag WHERE trackId IN (:ids)")
    suspend fun deleteMoods(ids: List<String>)

    @Query("DELETE FROM Favorite WHERE trackId IN (:ids)")
    suspend fun deleteFavorites(ids: List<String>)

    @Query("DELETE FROM ListeningEvent WHERE trackId IN (:ids)")
    suspend fun deleteEvents(ids: List<String>)

    /** Only unavailable tracks can ever be removed. */
    @Query("DELETE FROM Track WHERE trackId IN (:ids) AND available = 0")
    suspend fun deleteUnavailableTracks(ids: List<String>): Int

    @Query("SELECT trackId FROM Track WHERE available = 0")
    suspend fun unavailableIds(): List<String>

    /** Tracks among [ids] that still carry a favorite, playlist entry, mood or listening history. */
    @Query(
        "SELECT trackId FROM Favorite WHERE trackId IN (:ids) UNION SELECT trackId FROM PlaylistTrack WHERE trackId IN (:ids) " +
            "UNION SELECT trackId FROM MoodTag WHERE trackId IN (:ids) UNION SELECT trackId FROM ListeningEvent WHERE trackId IN (:ids)",
    )
    suspend fun idsWithUserData(ids: List<String>): List<String>
}

@Database(
    entities = [Track::class, TrackSearch::class, MusicSourceEntity::class, MoodTag::class, Playlist::class, PlaylistTrack::class, Favorite::class, ListeningEvent::class, PlaybackSnapshot::class, MetadataOverride::class, MetadataLookup::class],
    version = 6,
    exportSchema = true,
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun musicDao(): MusicDao
    abstract fun metadataDao(): MetadataDao
}
