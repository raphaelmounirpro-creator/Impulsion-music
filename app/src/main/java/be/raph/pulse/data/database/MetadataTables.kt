package be.raph.pulse.data.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/**
 * Values chosen by the user (or a validated online proposal) that replace the file's tags in Impulsion Music only.
 * Null means "keep the file's value". Rescans re-apply these values; audio files are never modified.
 */
@Entity(foreignKeys = [ForeignKey(entity = Track::class, parentColumns = ["trackId"], childColumns = ["trackId"], onDelete = ForeignKey.CASCADE)])
data class MetadataOverride(
    @PrimaryKey val trackId: String,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val coverPath: String? = null,
    val coverOrigin: String? = null,
)

/** Result of the last online lookup of a track, kept so the same request is not sent again. */
@Entity(
    foreignKeys = [ForeignKey(entity = Track::class, parentColumns = ["trackId"], childColumns = ["trackId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("status")],
)
data class MetadataLookup(
    @PrimaryKey val trackId: String,
    val status: String,
    val attemptedAt: Long,
    /** Proposal awaiting user validation, as JSON ([be.raph.pulse.data.metadata.MetadataProposal]). */
    val proposalJson: String? = null,
) {
    companion object {
        const val IDENTIFIED = "identified"
        const val PENDING = "pending"
        const val NOT_FOUND = "not_found"
        const val FAILED = "failed"
        const val REJECTED = "rejected"
    }
}

data class LookupCount(val status: String, val count: Int)

@Dao
interface MetadataDao {
    @Query("SELECT * FROM MetadataOverride WHERE trackId IN (:ids)")
    suspend fun overrides(ids: List<String>): List<MetadataOverride>

    @Query("SELECT * FROM MetadataOverride WHERE trackId = :id")
    suspend fun override(id: String): MetadataOverride?

    @Upsert
    suspend fun saveOverride(value: MetadataOverride)

    @Query("DELETE FROM MetadataOverride WHERE trackId = :id")
    suspend fun deleteOverride(id: String)

    @Query("UPDATE MetadataOverride SET coverPath = NULL, coverOrigin = NULL")
    suspend fun clearOverrideCovers()

    @Query("SELECT * FROM MetadataLookup WHERE trackId = :id")
    suspend fun lookup(id: String): MetadataLookup?

    @Upsert
    suspend fun saveLookup(value: MetadataLookup)

    @Query("SELECT * FROM MetadataLookup WHERE status = 'pending' ORDER BY attemptedAt")
    fun pending(): Flow<List<MetadataLookup>>

    @Query("SELECT status, COUNT(*) AS count FROM MetadataLookup GROUP BY status")
    fun counts(): Flow<List<LookupCount>>

    /** Tracks the service already answered; a failed request is no answer and is tried again. */
    @Query("SELECT trackId FROM MetadataLookup WHERE status != 'failed'")
    suspend fun lookedUpIds(): List<String>

    @Query("SELECT trackId FROM MetadataLookup WHERE status = 'identified'")
    suspend fun identifiedIds(): List<String>

    @Query("DELETE FROM MetadataLookup WHERE status IN ('not_found', 'failed')")
    suspend fun forgetFailures()

    @Query("UPDATE Track SET coverPath = :path, coverOrigin = :origin WHERE trackId = :id")
    suspend fun setCover(id: String, path: String?, origin: String)

    @Query("UPDATE Track SET coverPath = NULL, coverOrigin = '', tagsVersion = 0")
    suspend fun forgetAllCovers()

    @Query("DELETE FROM MetadataLookup WHERE trackId IN (:ids)")
    suspend fun deleteLookups(ids: List<String>)

    @Query("DELETE FROM MetadataOverride WHERE trackId IN (:ids)")
    suspend fun deleteOverrides(ids: List<String>)
}
