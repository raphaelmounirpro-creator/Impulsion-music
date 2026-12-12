package be.raph.pulse.data.metadata

import androidx.room.withTransaction
import be.raph.pulse.core.model.CoverOrigin
import be.raph.pulse.data.database.*
import be.raph.pulse.data.repository.searchDocument
import be.raph.pulse.data.repository.withOverride
import be.raph.pulse.data.source.ArtworkStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** User corrections in the edit dialog. Each value replaces the file's value in Impulsion Music only. */
data class MetadataEdit(val title: String, val artist: String, val album: String, val albumArtist: String, val genre: String, val year: Int)

enum class LookupOutcome { Identified, Pending, NotFound, Skipped }

/**
 * Corrections, covers and online lookups. Writes go to [MetadataOverride] so rescans keep them; the [Track] row
 * shows the result immediately. Track identities, favorites, playlists and statistics are never touched.
 */
class MetadataRepository(private val db: MusicDatabase, private val artwork: ArtworkStore, private val remote: MusicBrainzClient) {
    private val dao = db.musicDao()
    private val metadata = db.metadataDao()
    val pending = metadata.pending()
    val counts = metadata.counts()

    suspend fun override(trackId: String) = metadata.override(trackId)

    suspend fun edit(trackId: String, edit: MetadataEdit) = update(trackId) { current ->
        require(edit.title.isNotBlank() && edit.title.length <= 500 && edit.artist.length <= 500 && edit.album.length <= 500) { "Le titre est obligatoire (500 caractères au plus)." }
        require(edit.year in 0..9999) { "Année invalide." }
        current.copy(
            title = edit.title.trim(), artist = edit.artist.trim().ifBlank { be.raph.pulse.core.model.UNKNOWN_ARTIST },
            album = edit.album.trim().ifBlank { be.raph.pulse.core.model.UNKNOWN_ALBUM }, albumArtist = edit.albumArtist.trim(),
            genre = edit.genre.trim(), year = edit.year,
        )
    }

    /** Forgets corrections and online values; the next scan reads the file's own tags again. */
    suspend fun reset(trackId: String) = db.withTransaction {
        metadata.deleteOverride(trackId)
        metadata.deleteLookups(listOf(trackId))
        dao.track(trackId)?.let { dao.upsertTracks(listOf(it.copy(tagsVersion = 0))) }
    }

    /** Stores [image] as the cover chosen for [trackId]. Returns false when it is not a readable image. */
    suspend fun setCover(trackId: String, image: ByteArray, origin: String): Boolean {
        val path = withContext(Dispatchers.IO) { artwork.save("$origin:$trackId:${System.nanoTime()}", image) } ?: return false
        update(trackId) { it.copy(coverPath = path, coverOrigin = origin) }
        return true
    }

    /** Deletes every stored cover. Covers found in files and folders come back on the next scan; online covers need a new lookup. */
    suspend fun clearCovers() {
        db.withTransaction {
            metadata.clearOverrideCovers()
            metadata.forgetAllCovers()
        }
        withContext(Dispatchers.IO) { artwork.clear() }
    }

    fun coverCacheBytes() = artwork.sizeBytes()

    suspend fun forgetFailures() = metadata.forgetFailures()

    suspend fun lookedUpIds(): Set<String> = metadata.lookedUpIds().toSet()

    suspend fun identifiedIds(): Set<String> = metadata.identifiedIds().toSet()

    /**
     * Looks [track] up on MusicBrainz. A certain match fills missing fields only; a plausible one is kept for
     * validation. With [covers], a missing cover is fetched from the Cover Art Archive.
     */
    suspend fun lookup(track: Track, covers: Boolean): LookupOutcome {
        val query = MetadataMatching.query(track)
        if (query == null) {
            metadata.saveLookup(MetadataLookup(track.trackId, MetadataLookup.NOT_FOUND, System.currentTimeMillis()))
            return LookupOutcome.NotFound
        }
        val decision = try {
            MetadataMatching.decide(track, remote.searchRecordings(query))
        } catch (failure: RemoteServiceException) {
            metadata.saveLookup(MetadataLookup(track.trackId, MetadataLookup.FAILED, System.currentTimeMillis()))
            throw failure
        }
        return when (decision) {
            is MatchDecision.Certain -> {
                apply(track.trackId, MetadataMatching.missingOnly(track, decision.proposal))
                if (covers && track.coverPath == null) fetchCover(track.trackId, decision.proposal)
                metadata.saveLookup(MetadataLookup(track.trackId, MetadataLookup.IDENTIFIED, System.currentTimeMillis()))
                LookupOutcome.Identified
            }
            is MatchDecision.Uncertain -> {
                metadata.saveLookup(MetadataLookup(track.trackId, MetadataLookup.PENDING, System.currentTimeMillis(), decision.proposal.toJson()))
                LookupOutcome.Pending
            }
            MatchDecision.NotFound -> {
                metadata.saveLookup(MetadataLookup(track.trackId, MetadataLookup.NOT_FOUND, System.currentTimeMillis()))
                LookupOutcome.NotFound
            }
        }
    }

    /** The user accepted a proposal: its values replace the current ones. */
    suspend fun accept(lookup: MetadataLookup, covers: Boolean) {
        val proposal = MetadataProposal.fromJson(requireNotNull(lookup.proposalJson))
        apply(lookup.trackId, proposal)
        val track = dao.track(lookup.trackId)
        if (covers && track != null && track.coverPath == null) {
            try { fetchCover(lookup.trackId, proposal) } catch (_: java.io.IOException) { /* Retry missing cover later. */ }
        }
        metadata.saveLookup(lookup.copy(status = MetadataLookup.IDENTIFIED, proposalJson = null))
    }

    suspend fun reject(lookup: MetadataLookup) = metadata.saveLookup(lookup.copy(status = MetadataLookup.REJECTED, proposalJson = null))

    /**
     * Up to eight front covers from MusicBrainz releases matching the track's album. Many releases have no image of
     * their own, so their release group's cover serves as fallback; a failing release does not cancel the others.
     */
    suspend fun coverChoices(track: Track): List<ByteArray> {
        val album = track.album.takeUnless { it == be.raph.pulse.core.model.UNKNOWN_ALBUM } ?: track.title
        val artist = track.artist.takeUnless { it == be.raph.pulse.core.model.UNKNOWN_ARTIST }
        val releases = remote.searchReleases(album, artist).distinctBy { it.releaseGroupId ?: it.releaseId }
        val covers = mutableListOf<ByteArray>()
        for (release in releases) {
            if (covers.size >= 8) break
            try {
                remote.frontCover(release.releaseId, release.releaseGroupId)?.let(covers::add)
            } catch (failure: RemoteServiceException) {
                if (!failure.retryable) continue
                if (covers.isEmpty()) throw failure
                break
            }
        }
        return covers
    }

    private suspend fun fetchCover(trackId: String, proposal: MetadataProposal) {
        val image = remote.frontCover(proposal.releaseId, proposal.releaseGroupId) ?: return
        setCover(trackId, image, CoverOrigin.ONLINE)
    }

    private suspend fun apply(trackId: String, proposal: MetadataProposal) = update(trackId) { current ->
        current.copy(
            title = proposal.title.ifBlank { current.title },
            artist = proposal.artist.ifBlank { current.artist },
            album = proposal.album.ifBlank { current.album },
            genre = proposal.genre.ifBlank { current.genre },
            year = proposal.year.takeIf { it > 0 } ?: current.year,
        )
    }

    /** Records the fields that differ from the row as an override, then rewrites the row and its search entry. */
    private suspend fun update(trackId: String, change: (Track) -> Track) = db.withTransaction {
        val current = requireNotNull(dao.track(trackId)) { "Morceau introuvable" }
        val next = change(current)
        val previous = metadata.override(trackId) ?: MetadataOverride(trackId)
        val override = previous.copy(
            title = next.title.takeIf { it != current.title } ?: previous.title,
            artist = next.artist.takeIf { it != current.artist } ?: previous.artist,
            album = next.album.takeIf { it != current.album } ?: previous.album,
            albumArtist = next.albumArtist.takeIf { it != current.albumArtist } ?: previous.albumArtist,
            genre = next.genre.takeIf { it != current.genre } ?: previous.genre,
            year = next.year.takeIf { it != current.year } ?: previous.year,
            coverPath = next.coverPath.takeIf { it != current.coverPath } ?: previous.coverPath,
            coverOrigin = next.coverOrigin.takeIf { next.coverPath != current.coverPath } ?: previous.coverOrigin,
        )
        metadata.saveOverride(override)
        val row = current.withOverride(override)
        dao.upsertTracks(listOf(row))
        dao.deleteSearch(listOf(trackId))
        dao.insertSearch(listOf(TrackSearch(trackId, row.searchDocument())))
    }
}
