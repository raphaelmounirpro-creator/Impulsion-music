package be.raph.pulse.data.repository

import androidx.room.withTransaction
import be.raph.pulse.core.model.*
import be.raph.pulse.data.database.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/** Rows a scan must write. Unchanged rows are not rewritten, so observers are not invalidated for nothing. */
internal data class LibraryWrite(val upserts: List<Track>, val searchChanges: List<Track>, val lost: List<String>) {
    val isEmpty get() = upserts.isEmpty() && lost.isEmpty()
}

internal fun planLibraryWrite(stored: List<Track>, discovered: List<Track>): LibraryWrite {
    val storedById = stored.associateBy { it.trackId }
    val discoveredIds = discovered.mapTo(HashSet()) { it.trackId }
    val upserts = discovered.filter { storedById[it.trackId] != it }
    val searchChanges = upserts.filter { track ->
        storedById[track.trackId]?.let { old -> old.searchDocument() != track.searchDocument() } ?: true
    }
    val lost = stored.filter { it.available && it.trackId !in discoveredIds }.map { it.trackId }
    return LibraryWrite(upserts, searchChanges, lost)
}

class MusicRepository(private val db: MusicDatabase, private val source: MusicSource, private val awaitRecovery: suspend () -> Unit = {}) {
    private val dao = db.musicDao()
    private val metadata = db.metadataDao()
    private val scanMutex = Mutex()
    val tracks = dao.observeTracks()
    val favorites = dao.favorites()
    val playlists = dao.playlists()
    val statistics = dao.statistics()
    fun statisticsBetween(since: Long, before: Long) =
        if (since == 0L && before == Long.MAX_VALUE) statistics else dao.statisticsBetween(since, before)
    val moods = dao.moods()

    suspend fun toggleMood(id: String, mood: Mood) = db.withTransaction {
        if (dao.hasMood(id, mood.label)) dao.removeMood(id, mood.label) else dao.addMood(MoodTag(id, mood.label))
    }

    suspend fun refresh(full: Boolean = false, progress: (ScanProgress) -> Unit = {}): ScanResult =
        checkNotNull(scan(full, false, progress))

    suspend fun refreshIfChanged(progress: (ScanProgress) -> Unit): ScanResult? = scan(false, true, progress)

    private suspend fun scan(full: Boolean, onlyIfChanged: Boolean, progress: (ScanProgress) -> Unit): ScanResult? = scanMutex.withLock {
        awaitRecovery()
        val token = source.changeToken()
        val previousToken = dao.scanToken(source.sourceId)
        if (onlyIfChanged && token != null && token == previousToken) return@withLock null
        // A full rescan reuses no fingerprint (blank stamps) but still lists the identities to recognise.
        val cached = dao.sourceTracks(source.sourceId).map {
            CachedTrack(it.externalId, it.contentUri, it.fingerprint, if (full) "" else it.scanStamp, it.tagsVersion, it.sha256, it.durationMs)
        }
        val scan = source.scan(cached, progress) // Never mark unavailable if permission/query fails.
        db.withTransaction {
            val stored = dao.sourceTracks(source.sourceId)
            val storedById = stored.associateBy { it.trackId }
            val candidates = stored.map { IdentityCandidate(it.trackId, it.externalId, it.fingerprint, it.sha256) }
            val byFingerprint = candidates.groupBy { it.fingerprint }
            val bySha256 = candidates.filter { it.sha256.isNotEmpty() }.groupBy { it.sha256 }
            val claimed = mutableSetOf<String>()
            val matched = scan.tracks.map {
                val sameHash = if (it.sha256.isEmpty()) emptyList() else bySha256[it.sha256].orEmpty()
                val id = TrackIdentity.match(it, (byFingerprint[it.fingerprint].orEmpty() + sameHash).distinct(), claimed) ?: UUID.randomUUID().toString()
                claimed += id
                id to it
            }
            val overrides = matched.map { it.first }.chunked(SQL_CHUNK).flatMap { metadata.overrides(it) }.associateBy { it.trackId }
            val discovered = matched.map { (id, found) -> libraryTrack(id, source.sourceId, found, storedById[id], overrides[id]) }
            val write = planLibraryWrite(stored, discovered)
            val savedToken = token.takeIf { scan.issues.isEmpty() }
            if (savedToken != previousToken || !write.isEmpty) {
                dao.upsertSource(MusicSourceEntity(source.sourceId, "Musique du téléphone", savedToken))
            }
            if (!write.isEmpty) {
                write.lost.chunked(SQL_CHUNK).forEach { dao.markUnavailable(it) }
                dao.upsertTracks(write.upserts)
                write.searchChanges.map { it.trackId }.chunked(SQL_CHUNK).forEach { dao.deleteSearch(it) }
                dao.insertSearch(write.searchChanges.map { TrackSearch(it.trackId, it.searchDocument()) })
            }
            // Runs even when the scan wrote nothing: duplicates found earlier may still carry user data.
            val discoveredIds = discovered.mapTo(HashSet()) { it.trackId }
            mergeDuplicates(discovered + stored.filter { it.trackId !in discoveredIds }.map { it.copy(available = false) })
        }
        scan
    }

    fun search(query: String) = SearchText.query(query).let { indexed ->
        if (indexed.isNotBlank()) dao.searchIndexed(indexed)
        else dao.search("%" + query.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%")
    }

    fun playlistTracks(id: String) = dao.playlistTracks(id)

    suspend fun previewM3u(entries: List<M3uEntry>): List<M3uMatch> = matchM3u(entries, dao.allTracks())

    suspend fun importM3u(name: String, matches: List<M3uMatch>, choices: Map<Int, String>) = db.withTransaction {
        require(name.isNotBlank() && name.length <= 200)
        val playlistId = UUID.randomUUID().toString()
        val chosenIds = matches.mapIndexedNotNull { index, match -> choices[index] ?: match.automatic?.trackId }
        val currentById = tracks(chosenIds).associateBy { it.trackId }
        val selected = matches.mapIndexed { index, match ->
            val id = choices[index] ?: match.automatic?.trackId
            if (id == null) return@mapIndexed match.entry.asUnavailableTrack()
            val candidate = requireNotNull(match.candidates.firstOrNull { it.trackId == id })
            val current = currentById[id]
            require(current != null && current.available && current.fingerprint == candidate.fingerprint &&
                current.mediaPath == candidate.mediaPath && current.contentUri == candidate.contentUri) { "La bibliothèque a changé. Ouvrez de nouveau le fichier M3U8." }
            current
        }.distinctBy { it.trackId }
        val unavailable = selected.filterNot(Track::available)
        if (unavailable.isNotEmpty()) {
            dao.upsertSource(MusicSourceEntity(M3U_SOURCE, "Import M3U8"))
            dao.upsertTracks(unavailable)
        }
        dao.savePlaylist(Playlist(playlistId, name.trim()))
        dao.saveEntries(selected.mapIndexed { index, track -> PlaylistTrack(playlistId, track.trackId, index) })
        playlistId
    }

    suspend fun tracks(ids: List<String>): List<Track> = ids.distinct().chunked(SQL_CHUNK).flatMap { dao.tracks(it) }

    suspend fun resolvePlayback(trackId: String): PlaybackResource {
        val track = requireNotNull(dao.track(trackId)) { "Morceau introuvable" }
        return resolveTrack(track)
    }

    suspend fun resolveTrack(track: Track): PlaybackResource {
        require(track.available && track.sourceId == source.sourceId) { "Source indisponible" }
        return source.resolvePlayback(track.externalId)
    }

    suspend fun toggleFavorite(id: String) = db.withTransaction {
        if (dao.isFavorite(id)) dao.removeFavorite(id) else dao.addFavorite(Favorite(id))
    }

    suspend fun savePlaylist(id: String = UUID.randomUUID().toString(), name: String) {
        require(name.isNotBlank())
        dao.savePlaylist(Playlist(id, name.trim()))
    }

    suspend fun deletePlaylist(id: String) = dao.deletePlaylist(id)

    suspend fun addToPlaylist(playlist: String, track: String) = db.withTransaction {
        val entries = dao.playlistEntries(playlist)
        if (entries.none { it.trackId == track }) dao.saveEntries(listOf(PlaylistTrack(playlist, track, (entries.maxOfOrNull { it.position } ?: -1) + 1)))
    }

    suspend fun removeFromPlaylist(playlist: String, track: String) = dao.removeEntry(playlist, track)

    suspend fun moveInPlaylist(playlist: String, track: String, delta: Int) = db.withTransaction {
        val entries = dao.playlistEntries(playlist).toMutableList()
        val from = entries.indexOfFirst { it.trackId == track }
        val to = from + delta
        if (from >= 0 && to in entries.indices) {
            entries.add(to, entries.removeAt(from))
            dao.saveEntries(entries.mapIndexed { index, entry -> entry.copy(position = index) })
        }
    }

    /** Candidates the user may confirm for an unavailable track; never applied automatically. */
    fun relinkCandidates(ghost: Track, library: List<Track>): List<Track> {
        if (ghost.available) return emptyList()
        if (ghost.sourceId == M3U_SOURCE) return matchM3u(listOf(M3uEntry(ghost.mediaPath, ghost.title, ghost.durationMs)), library).single().candidates
        return library.filter {
            it.available && it.trackId != ghost.trackId &&
                RelinkRule.matches(ghost.title, ghost.artist, ghost.durationMs, it.title, it.artist, it.durationMs)
        }.sortedWith(compareBy<Track>({ it.album != ghost.album }, { kotlin.math.abs(it.durationMs - ghost.durationMs) }))
    }

    /** Moves favorites, playlist entries, moods and listening history to the target, then removes the unavailable entry. */
    suspend fun relink(ghostId: String, targetId: String) = db.withTransaction {
        val ghost = requireNotNull(dao.track(ghostId)) { "Morceau introuvable" }
        val target = requireNotNull(dao.track(targetId)) { "Fichier cible introuvable" }
        require(!ghost.available && target.available && ghost.trackId != target.trackId) { "Liaison impossible" }
        require(relinkCandidates(ghost, listOf(target)).isNotEmpty()) { "Les fichiers ne correspondent pas" }
        if (dao.isFavorite(ghostId)) dao.addFavorite(Favorite(targetId))
        dao.movePlaylistEntries(ghostId, targetId)
        dao.moveMoods(ghostId, targetId)
        dao.moveEvents(ghostId, targetId)
        removeUnavailableRows(listOf(ghostId))
    }

    /**
     * Keeps the identity of a track whose file Impulsion just rewrote (new tags or cover): the stored fingerprint
     * becomes the new file's, so the next scan matches it with its favorites, playlists and history. The scan stamp
     * is cleared so tags are read again, and the old full SHA-256 no longer describes the file. Corrections of the
     * rewritten fields now live in the file and are dropped.
     */
    suspend fun <T> whileScanPaused(track: Track, write: suspend () -> T): T = scanMutex.withLock {
        awaitRecovery()
        val current = dao.track(track.trackId)
        require(current != null && current.available && current.contentUri == track.contentUri &&
            current.mediaPath == track.mediaPath && current.fingerprint == track.fingerprint) { "Fichier modifié. Actualisez la bibliothèque." }
        write()
    }

    suspend fun adoptRewrittenFile(trackId: String, oldFingerprint: String, newFingerprint: String, coverChanged: Boolean) = db.withTransaction {
        val track = requireNotNull(dao.track(trackId))
        require(track.fingerprint == oldFingerprint || track.fingerprint == newFingerprint)
        dao.upsertTracks(listOf(track.copy(fingerprint = newFingerprint, sha256 = "", scanStamp = "")))
        metadata.override(trackId)?.let { old ->
            val kept = old.copy(title = null, artist = null, album = null,
                coverPath = old.coverPath.takeUnless { coverChanged }, coverOrigin = old.coverOrigin.takeUnless { coverChanged })
            if (kept == MetadataOverride(trackId)) metadata.deleteOverride(trackId) else metadata.saveOverride(kept)
        }
    }

    suspend fun removeUnavailable(ids: List<String>): Int = db.withTransaction { removeUnavailableRows(ids) }

    suspend fun removeAllUnavailable(): Int = db.withTransaction { removeUnavailableRows(dao.unavailableIds()) }

    /**
     * Moves favorites, playlist entries, moods and listening history of identical copies to the kept copy
     * ([DuplicateTracks]). Present copies stay in the database, hidden; identical unavailable rows are removed.
     * Writes nothing when no redundant row carries user data. Never touches an audio file.
     */
    private suspend fun mergeDuplicates(current: List<Track>) {
        val redundant = DuplicateTracks.plan(current)
        if (redundant.isEmpty()) return
        redundant.keys.toList().chunked(USER_DATA_CHUNK).flatMap { dao.idsWithUserData(it) }.forEach { from ->
            val to = redundant.getValue(from)
            if (dao.isFavorite(from)) dao.addFavorite(Favorite(to))
            dao.movePlaylistEntries(from, to)
            dao.moveMoods(from, to)
            dao.moveEvents(from, to)
            // Entries the kept copy already had were ignored by the moves: the duplicate's leftovers go.
            listOf(from).let { dao.deleteFavorites(it); dao.deletePlaylistEntries(it); dao.deleteMoods(it) }
        }
        val unavailable = current.filter { !it.available && it.trackId in redundant }.map { it.trackId }
        if (unavailable.isNotEmpty()) removeUnavailableRows(unavailable)
    }

    private suspend fun removeUnavailableRows(ids: List<String>): Int {
        val unavailable = tracks(ids).filter { !it.available }.map { it.trackId }
        return unavailable.chunked(SQL_CHUNK).sumOf { chunk ->
            dao.deletePlaylistEntries(chunk)
            dao.deleteMoods(chunk)
            dao.deleteFavorites(chunk)
            dao.deleteEvents(chunk) // Keeps backups importable: no event may reference a missing track.
            dao.deleteSearch(chunk)
            metadata.deleteLookups(chunk)
            metadata.deleteOverrides(chunk)
            dao.deleteUnavailableTracks(chunk)
        }
    }

    private companion object {
        /** Below SQLite's 999 bound-variable limit on older Android versions. */
        const val SQL_CHUNK = 900

        /** [MusicDao.idsWithUserData] binds its list four times. */
        const val USER_DATA_CHUNK = 200
    }
}
