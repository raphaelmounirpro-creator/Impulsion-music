package be.raph.pulse.data.backup

import androidx.room.withTransaction
import be.raph.pulse.core.model.Mood
import be.raph.pulse.core.model.SearchText
import be.raph.pulse.core.model.TrackIdentity
import be.raph.pulse.core.model.TrackSort
import be.raph.pulse.data.repository.withOverride
import be.raph.pulse.data.repository.searchDocument
import be.raph.pulse.data.source.FileFingerprint
import be.raph.pulse.data.SettingsStore
import be.raph.pulse.data.database.*
import be.raph.pulse.data.repository.M3U_SOURCE
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** Portable user data only. Music bytes and URI permissions are never exported. */
class BackupManager(private val db: MusicDatabase, private val settings: SettingsStore) {
    suspend fun export(output: OutputStream, playlistsOnly: Boolean) {
        output.write(prepare(playlistsOnly))
        output.flush()
    }

    /** Build and validate before opening any document provider in truncate mode. */
    suspend fun prepare(playlistsOnly: Boolean): ByteArray {
        val root = db.withTransaction {
            val dao = db.musicDao()
            val entries = dao.allEntries()
            val ids = entries.map { it.trackId }.toSet()
            val allTracks = dao.allTracks()
            val known = allTracks.mapTo(HashSet()) { it.trackId }
            JSONObject().put("format", "PulseMusic").put("version", 2).put("playlistsOnly", playlistsOnly)
                .put("corrections", JSONArray().apply {
                    if (!playlistsOnly) known.chunked(800).forEach { chunk ->
                        db.metadataDao().overrides(chunk).forEach { value ->
                            put(JSONObject().put("track", value.trackId).put("title", value.title).put("artist", value.artist)
                                .put("album", value.album).put("albumArtist", value.albumArtist).put("genre", value.genre).put("year", value.year))
                        }
                    }
                })
                .put("tracks", JSONArray().apply { allTracks.filter { !playlistsOnly || it.trackId in ids }.forEach { track ->
                    put(JSONObject().put("id", track.trackId).put("source", track.sourceId).put("external", track.externalId)
                        .put("title", track.title).put("artist", track.artist).put("album", track.album).put("duration", track.durationMs).put("fingerprint", track.fingerprint)
                        .apply { if (track.sha256.isNotEmpty()) put("sha256", track.sha256) }
                        .apply { if (track.sourceId == M3U_SOURCE) put("playlistPath", track.mediaPath) })
                } })
                .put("playlists", JSONArray().apply { dao.allPlaylists().forEach { put(JSONObject().put("id", it.playlistId).put("name", it.name)) } })
                .put("entries", JSONArray().apply { entries.forEach { put(JSONObject().put("playlist", it.playlistId).put("track", it.trackId).put("position", it.position)) } })
                .put("favorites", JSONArray(if (playlistsOnly) emptyList<String>() else dao.allFavorites().map { it.trackId }))
                .put("events", JSONArray().apply { if (!playlistsOnly) dao.allEvents().filter { it.trackId in known }.forEach { put(JSONObject().put("id", it.eventId).put("track", it.trackId).put("at", it.startedAt).put("ms", it.listenedMs).put("counted", it.counted)) } })
                .put("moods", JSONArray().apply { if (!playlistsOnly) dao.allMoods().forEach { put(JSONObject().put("track", it.trackId).put("mood", it.mood)) } })
        }
        if (!playlistsOnly) root.put("restoreQueue", settings.restoreQueue.first()).put("equalizer", settings.exportEqualizer())
        if (!playlistsOnly) root.put("sort", settings.trackSort.first().name)
        parseAndMerge(root, validateOnly = true)
        val bytes = root.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_BYTES) { "Sauvegarde trop volumineuse (limite 32 Mo)." }
        return bytes
    }

    suspend fun restore(input: InputStream): String {
        val buffer = java.io.ByteArrayOutputStream()
        val block = ByteArray(8192)
        while (true) {
            val count = input.read(block)
            if (count < 0) break
            require(buffer.size() + count <= MAX_BYTES) { "Sauvegarde trop volumineuse (limite 32 Mo)." }
            buffer.write(block, 0, count)
        }
        return parseAndMerge(JSONObject(buffer.toString("UTF-8")), validateOnly = false)
    }

    private suspend fun parseAndMerge(root: JSONObject, validateOnly: Boolean): String {
        val version = root.getInt("version")
        require(root.getString("format") == "PulseMusic" && version in 1..2) { "Format de sauvegarde non reconnu." }
        fun rows(name: String, maximum: Int): List<JSONObject> = root.getJSONArray(name).let { array ->
            require(array.length() <= maximum) { "Trop de données dans la sauvegarde." }
            (0 until array.length()).map { array.getJSONObject(it) }
        }
        fun JSONObject.text(key: String, max: Int = 2048): String = getString(key).also { require(it.length in 1..max) { "Champ de sauvegarde invalide : $key" } }
        val tracks = rows("tracks", 100_000).map { row ->
            val source = row.text("source", 160)
            val fingerprint = row.text("fingerprint", 160)
            Track(
                row.text("id", 160), source, row.text("external", 160), "",
                row.text("title"), row.text("artist"), row.text("album"),
                row.getLong("duration").also { require(it >= 0) }, null,
                fingerprint, available = false,
                mediaPath = if (source == M3U_SOURCE) row.optString("playlistPath").take(4096) else "",
                // Backups made before version 1.2 hold full SHA-256 fingerprints, as the database migration assumes.
                sha256 = row.optString("sha256").take(160).ifEmpty { fingerprint.takeIf(FileFingerprint::isLegacy).orEmpty() },
            )
        }
        require(tracks.map { it.trackId }.distinct().size == tracks.size)
        val trackIds = tracks.map { it.trackId }.toSet()
        val playlists = rows("playlists", 10_000).map { Playlist(it.text("id", 160), it.text("name", 200)) }
        require(playlists.map { it.playlistId }.distinct().size == playlists.size)
        val playlistIds = playlists.map { it.playlistId }.toSet()
        val entries = rows("entries", 300_000).map { PlaylistTrack(it.text("playlist", 160), it.text("track", 160), it.getInt("position")) }
        require(entries.all { it.trackId in trackIds && it.playlistId in playlistIds && it.position >= 0 })
        require(entries.map { it.playlistId to it.trackId }.distinct().size == entries.size)
        val favorites = root.getJSONArray("favorites").let { array ->
            require(array.length() <= 100_000)
            (0 until array.length()).map { array.getString(it).also { id -> require(id in trackIds) } }
        }
        val events = rows("events", 200_000).map { ListeningEvent(it.text("id", 160), it.text("track", 160), it.getLong("at"), it.getLong("ms"), it.getBoolean("counted")) }
        require(events.all { it.trackId in trackIds && it.listenedMs >= 0 && it.startedAt >= 0 })
        require(events.distinctBy { it.eventId }.size == events.size)
        val moods = (root.optJSONArray("moods") ?: JSONArray()).let { array ->
            require(array.length() <= 400_000)
            (0 until array.length()).map { array.getJSONObject(it).let { row -> MoodTag(row.text("track", 160), row.text("mood", 100)) } }
        }
        require(moods.all { it.trackId in trackIds && Mood.fromLabel(it.mood) != null })
        val sort = if (version == 2 && root.has("sort")) TrackSort.valueOf(root.getString("sort")) else null
        val corrections = if (version == 1) emptyList() else rows("corrections", 100_000).map { row ->
            fun field(key: String) = if (row.isNull(key)) null else row.getString(key).also { require(it.length <= 2048) }
            val id = row.text("track", 160)
            require(id in trackIds)
            MetadataOverride(id, field("title"), field("artist"), field("album"), field("albumArtist"), field("genre"),
                if (row.isNull("year")) null else row.getInt("year").also { require(it in 0..9999) })
                .also { require(listOfNotNull(it.title, it.artist, it.album).none(String::isBlank)) }
        }
        require(corrections.distinctBy { it.trackId }.size == corrections.size)
        // Validate settings before touching the database, so malformed imports are rejected atomically.
        val equalizer = root.optString("equalizer", "")
        val restorePreference = if (root.has("restoreQueue")) root.getBoolean("restoreQueue") else null
        if (equalizer.isNotBlank()) settings.validateEqualizerMerge(equalizer)
        if (validateOnly) return ""
        db.withTransaction {
            val dao = db.musicDao()
            val current = dao.allTracks()
            val byId = current.associateBy { it.trackId }
            val byHash = current.groupBy { it.fingerprint }
            val bySha256 = current.filter { it.sha256.isNotEmpty() }.groupBy { it.sha256 }
            fun Track.sameContent(other: Track) = sourceId == other.sourceId &&
                TrackIdentity.sameContent(fingerprint, sha256, other.fingerprint, other.sha256)
            val mapping = mutableMapOf<String, String>()
            val claimed = mutableSetOf<String>()
            val added = mutableListOf<Track>()
            tracks.forEach { track ->
                val exact = byId[track.trackId]?.takeIf { it.sameContent(track) && it.trackId !in claimed }
                val sameHash = if (track.sha256.isEmpty()) emptyList() else bySha256[track.sha256].orEmpty()
                val match = exact ?: (byHash[track.fingerprint].orEmpty() + sameHash).distinct()
                    .filter { it.trackId !in claimed && it.sameContent(track) }.singleOrNull()
                val id = match?.trackId ?: if (track.trackId !in byId && track.trackId !in claimed) track.trackId else UUID.randomUUID().toString()
                mapping[track.trackId] = id
                claimed += id
                if (match == null) added += track.copy(trackId = id)
            }
            added.map { it.sourceId }.distinct().forEach { dao.upsertSource(MusicSourceEntity(it, "Source restaurée")) }
            dao.upsertTracks(added)
            dao.insertSearch(added.map { TrackSearch(it.trackId, SearchText.document(it.title, it.artist, it.album)) })
            val metadata = db.metadataDao()
            corrections.forEach { incoming ->
                val id = mapping.getValue(incoming.trackId)
                val local = metadata.override(id)
                val merged = incoming.copy(trackId = id, title = local?.title ?: incoming.title,
                    artist = local?.artist ?: incoming.artist, album = local?.album ?: incoming.album,
                    albumArtist = local?.albumArtist ?: incoming.albumArtist, genre = local?.genre ?: incoming.genre,
                    year = local?.year ?: incoming.year, coverPath = local?.coverPath, coverOrigin = local?.coverOrigin)
                if (merged != local && merged != MetadataOverride(id)) {
                    metadata.saveOverride(merged)
                    val track = requireNotNull(dao.track(id)).withOverride(merged)
                    dao.upsertTracks(listOf(track))
                    dao.deleteSearch(listOf(id))
                    dao.insertSearch(listOf(TrackSearch(id, track.searchDocument())))
                }
            }
            val existingPlaylists = dao.allPlaylists().map { it.playlistId }.toSet()
            playlists.filter { it.playlistId !in existingPlaylists }.forEach { dao.savePlaylist(it) }
            val existingEntries = dao.allEntries().groupBy { it.playlistId }
            entries.groupBy { it.playlistId }.forEach { (playlist, incoming) ->
                val old = existingEntries[playlist].orEmpty()
                val existingIds = old.map { it.trackId }.toSet()
                val start = (old.maxOfOrNull { it.position } ?: -1) + 1
                dao.saveEntries(incoming.sortedBy { it.position }.map { mapping.getValue(it.trackId) }.filter { it !in existingIds }.distinct().mapIndexed { index, id -> PlaylistTrack(playlist, id, start + index) })
            }
            favorites.forEach { dao.addFavorite(Favorite(mapping.getValue(it))) }
            val existingEvents = dao.allEvents().map { it.eventId }.toSet()
            events.filter { it.eventId !in existingEvents }.forEach { dao.saveEvent(it.copy(trackId = mapping.getValue(it.trackId))) }
            moods.forEach { dao.addMood(it.copy(trackId = mapping.getValue(it.trackId))) }
        }
        sort?.let { settings.setTrackSort(it) }
        restorePreference?.let { settings.setRestoreQueue(it) }
        if (equalizer.isNotBlank()) settings.mergeEqualizer(equalizer)
        return "Sauvegarde fusionnée : ${playlists.size} playlists. Actualisez la musique pour retrouver les fichiers."
    }
    companion object { const val MAX_BYTES = 32 * 1024 * 1024 }
}
