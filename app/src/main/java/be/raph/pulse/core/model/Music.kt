package be.raph.pulse.core.model

const val UNKNOWN_TITLE = "Titre inconnu"
const val UNKNOWN_ARTIST = "Artiste inconnu"
const val UNKNOWN_ALBUM = "Album inconnu"

data class SourceTrack(
    val externalId: String,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUri: String?,
    val fingerprint: String,
    val scanStamp: String = "",
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val albumArtist: String = "",
    val year: Int = 0,
    val dateAddedSeconds: Long = 0,
    val mediaPath: String = "",
    val genre: String = "",
    /** Cover file stored by Impulsion Music, or null when none was found in the file or its folder. */
    val coverPath: String? = null,
    val coverOrigin: String = "",
    /**
     * False when the file did not change since the previous scan: its descriptive tags were not read again and
     * the stored values (title, artist, album, genre, cover…) are kept.
     */
    val tagsFresh: Boolean = true,
    /** Full SHA-256 of the file when it is known (see [be.raph.pulse.data.source.FileFingerprint]), else empty. */
    val sha256: String = "",
)

object CoverOrigin {
    const val EMBEDDED = "embedded"
    const val FOLDER = "folder"
    const val ONLINE = "online"
    const val MANUAL = "manual"
}

/**
 * A stored row of the source, given to the next scan. A blank [scanStamp] means its fingerprint may not be reused
 * (full rescan); the row still tells the scan which identities it must be able to recognise.
 */
data class CachedTrack(
    val externalId: String,
    val contentUri: String,
    val fingerprint: String,
    val scanStamp: String,
    val tagsVersion: Int = TAGS_VERSION,
    val sha256: String = "",
    val durationMs: Long = 0,
)

/** Raise when the tag reader changes, so the next scan reads the tags of every file again (fingerprints are kept). */
const val TAGS_VERSION = 2
data class ScanIssue(val name: String, val reason: String)
data class ScanResult(val tracks: List<SourceTrack>, val issues: List<ScanIssue> = emptyList(), val reusedFingerprints: Int = 0)
data class ScanProgress(val done: Int, val total: Int)

data class PlaybackResource(val uri: String)

/** A source discovers media; only the repository owns persistent user identities. */
interface MusicSource {
    val sourceId: String
    suspend fun scan(): List<SourceTrack>
    suspend fun scan(cached: List<CachedTrack>, progress: (ScanProgress) -> Unit = {}): ScanResult = ScanResult(scan())

    /** Opaque value that changes whenever the source content may have changed, or null when the source cannot tell. */
    suspend fun changeToken(): String? = null
    suspend fun resolvePlayback(externalId: String): PlaybackResource
}

data class IdentityCandidate(val trackId: String, val externalId: String, val fingerprint: String, val sha256: String = "")

object TrackIdentity {
    /**
     * Same content: same fingerprint, or same full SHA-256 (rows created before quick fingerprints). Two files whose
     * full hashes are both known and differ are never the same, even with the same quick fingerprint.
     */
    fun sameContent(fingerprint: String, sha256: String, otherFingerprint: String, otherSha256: String): Boolean {
        if (sha256.isNotEmpty() && otherSha256.isNotEmpty()) return sha256 == otherSha256
        return fingerprint.isNotEmpty() && fingerprint == otherFingerprint
    }

    fun match(track: SourceTrack, existing: List<IdentityCandidate>, claimed: Set<String>): String? {
        val candidates = existing.filter { it.trackId !in claimed && sameContent(track.fingerprint, track.sha256, it.fingerprint, it.sha256) }
        return candidates.singleOrNull { it.externalId == track.externalId }?.trackId
            ?: candidates.singleOrNull()?.trackId
    }
}

/** Only actual elapsed playing time counts, never seeking or paused time. */
class ListeningCounter(private val durationMs: Long) {
    var listenedMs = 0L
        private set
    val counted: Boolean get() = listenedMs >= if (durationMs > 0) minOf(30_000L, (durationMs / 2).coerceAtLeast(1L)) else 30_000L
    fun add(elapsedMs: Long) {
        listenedMs += elapsedMs.coerceAtLeast(0L)
    }
}
