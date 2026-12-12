package be.raph.pulse.data.source

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.IntentSender
import android.content.pm.PackageManager

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.database.ContentObserver
import android.media.MediaExtractor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.net.toUri
import be.raph.pulse.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import android.os.ParcelFileDescriptor
import java.io.IOException

internal sealed interface LocalDeleteResult {
    data object Deleted : LocalDeleteResult
    data object NeedsStoragePermission : LocalDeleteResult
    data class NeedsConsent(val sender: IntentSender) : LocalDeleteResult
}

class LocalMusicSource(private val context: Context, private val artwork: ArtworkStore = ArtworkStore(java.io.File(context.filesDir, "artwork"))) : MusicSource {
    override val sourceId = "local:mediastore"
    private val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

    fun changes() = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) { trySend(Unit) }
        }
        context.contentResolver.registerContentObserver(collection, true, observer)
        trySend(Unit) // Check after registration, so no change goes unobserved between the two.
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }

    override suspend fun scan(): List<SourceTrack> = scan(emptyList()).tracks

    override suspend fun changeToken(): String? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 30) return@withContext null
        try {
            val generations = MediaStore.getExternalVolumeNames(context).sorted()
                .joinToString(",") { volume -> "$volume:${MediaStore.getVersion(context, volume)}:${MediaStore.getGeneration(context, volume)}" }
            "${MediaStore.getVersion(context)}|$generations|tags:$TAGS_VERSION"
        } catch (_: RuntimeException) {
            null // Unknown state: the caller performs a normal scan.
        }
    }

    override suspend fun scan(cached: List<CachedTrack>, progress: (ScanProgress) -> Unit): ScanResult = withContext(Dispatchers.IO) {
        val permission = if (Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO
            else android.Manifest.permission.READ_EXTERNAL_STORAGE
        if (context.checkSelfPermission(permission) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("Music permission missing")
        }
        val cache = cached.associateBy { it.externalId }
        val result = mutableListOf<SourceTrack>()
        val issues = mutableListOf<ScanIssue>()
        var reused = 0
        val modern = Build.VERSION.SDK_INT >= 30
        val projection = mutableListOf("_id", "title", "artist", "album", "duration", "album_id", "_size", "date_modified", "_display_name", "track", "year", "date_added", "_data")
        if (modern) projection += listOf("generation_modified", "album_artist", "disc_number", "genre")
        val cursor = context.contentResolver.query(collection, projection.toTypedArray(), "is_music != 0", null, "_id ASC")
            ?: throw IOException("La bibliothèque Android est inaccessible. Réessayez.")
        cursor.use {
            val columns = Columns(it, modern)
            val total = it.count
            var done = 0
            progress(ScanProgress(0, total))
            while (it.moveToNext()) {
                currentCoroutineContext().ensureActive()
                done++
                val id = it.getLong(columns.id).toString()
                val uri = ContentUris.withAppendedId(collection, id.toLong())
                val size = it.getLong(columns.size)
                val modified = it.getLong(columns.modified)
                val generation = if (modern) it.getLong(columns.generation) else 0
                val stamp = "$size:$modified:$generation"
                val old = cache[id]?.takeIf { previous ->
                    previous.contentUri == uri.toString() && previous.scanStamp == stamp && previous.fingerprint.isNotEmpty() && size > 0 && modified > 0
                }
                val hash = try {
                    if (old != null) {
                        reused++
                        old.fingerprint
                    } else {
                        validateAudio(uri)
                        quickFingerprint(uri)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (denied: SecurityException) {
                    throw denied
                } catch (_: Exception) {
                    issues += ScanIssue(it.getString(columns.displayName) ?: "Fichier audio", "Fichier illisible ou format non reconnu")
                    continue
                } finally {
                    if (old == null || done % 50 == 0 || done == total) progress(ScanProgress(done, total))
                }
                val position = TrackNumbering.decode(it.getInt(columns.track), columns.disc?.let(it::getString))
                val path = it.getString(columns.path).orEmpty()
                val fileName = it.getString(columns.displayName) ?: path.substringAfterLast('/')
                val indexed = TrackTags(
                    title = it.getString(columns.title).orEmpty(),
                    artist = it.getString(columns.artist).orEmpty(),
                    album = it.getString(columns.album).orEmpty(),
                    albumArtist = columns.albumArtist?.let(it::getString).orEmpty(),
                    genre = columns.genre?.let(it::getString).orEmpty(),
                    year = it.getInt(columns.year).coerceIn(0, 9999),
                    trackNumber = position.track,
                    discNumber = position.disc,
                )
                // Unchanged files keep the tags and cover read earlier: only new, modified or not yet read files are opened.
                val readTags = old == null || old.tagsVersion < TAGS_VERSION
                val embedded = if (readTags) readEmbedded(uri) else null
                val tags = LocalTagRules.merge(embedded?.tags ?: TrackTags(), indexed, fileName)
                val cover = if (readTags) resolveCover(hash, embedded?.picture, path) else null
                result += SourceTrack(
                    externalId = id,
                    contentUri = uri.toString(),
                    title = tags.title.ifBlank { UNKNOWN_TITLE },
                    artist = tags.artist.ifBlank { UNKNOWN_ARTIST },
                    album = tags.album.ifBlank { UNKNOWN_ALBUM },
                    durationMs = it.getLong(columns.duration).takeIf { duration -> duration > 0 } ?: embedded?.durationMs ?: 0,
                    artworkUri = ContentUris.withAppendedId(ALBUM_ART, it.getLong(columns.albumId)).toString(),
                    fingerprint = hash,
                    scanStamp = stamp,
                    trackNumber = tags.trackNumber,
                    discNumber = tags.discNumber,
                    albumArtist = tags.albumArtist,
                    year = tags.year,
                    dateAddedSeconds = it.getLong(columns.dateAdded).coerceAtLeast(0),
                    mediaPath = path,
                    genre = tags.genre,
                    coverPath = cover?.first,
                    coverOrigin = cover?.second.orEmpty(),
                    tagsFresh = readTags,
                    sha256 = old?.sha256.orEmpty(),
                )
            }
        }
        ScanResult(withFullHashes(result, cached, progress), issues, reused)
    }

    /**
     * Adds the full SHA-256 where the quick fingerprint is not enough: to recognise a row created before quick
     * fingerprints (only files of about the same duration are read), or to tell apart files that share a quick
     * fingerprint. Computed once per file: the hash is then stored with the track. A file that cannot be read keeps
     * its quick fingerprint alone.
     */
    private suspend fun withFullHashes(tracks: List<SourceTrack>, stored: List<CachedTrack>, progress: (ScanProgress) -> Unit): List<SourceTrack> {
        val recognised = tracks.flatMapTo(HashSet()) { listOf(it.fingerprint, it.sha256) }
        val unrecognised = stored.filter { FileFingerprint.isLegacy(it.fingerprint) && it.fingerprint !in recognised }
        val anyDuration = unrecognised.any { it.durationMs <= 0 }
        val durations = unrecognised.map { it.durationMs }.sorted()
        fun nearUnrecognised(duration: Long): Boolean {
            if (unrecognised.isEmpty()) return false
            if (anyDuration || duration <= 0) return true
            val index = durations.binarySearch(duration - DURATION_TOLERANCE_MS).let { if (it < 0) -it - 1 else it }
            return index < durations.size && durations[index] <= duration + DURATION_TOLERANCE_MS
        }
        val sharedFingerprints = tracks.groupingBy { it.fingerprint }.eachCount().filterValues { it > 1 }.keys
        val presentIds = tracks.mapTo(HashSet()) { it.externalId }
        val hashedElsewhere = stored.filter { it.externalId !in presentIds && it.sha256.isNotEmpty() }.mapTo(HashSet()) { it.fingerprint }
        val needed = tracks.indices.filter { index ->
            val track = tracks[index]
            track.sha256.isEmpty() &&
                (track.fingerprint in sharedFingerprints || track.fingerprint in hashedElsewhere || nearUnrecognised(track.durationMs))
        }
        if (needed.isEmpty()) return tracks
        val job = currentCoroutineContext()
        val completed = tracks.toMutableList()
        needed.forEachIndexed { done, index ->
            progress(ScanProgress(done, needed.size))
            val track = tracks[index]
            try {
                val hash = context.contentResolver.openInputStream(track.contentUri.toUri())?.use { FileFingerprint.full(it) { job.ensureActive() } }
                if (hash != null) completed[index] = track.copy(sha256 = hash)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Unreadable now: the quick fingerprint alone is kept, the full hash is tried at a later scan.
            }
        }
        progress(ScanProgress(needed.size, needed.size))
        return completed
    }

    private class Columns(cursor: Cursor, modern: Boolean) {
        val id = cursor.getColumnIndexOrThrow("_id")
        val title = cursor.getColumnIndexOrThrow("title")
        val artist = cursor.getColumnIndexOrThrow("artist")
        val album = cursor.getColumnIndexOrThrow("album")
        val duration = cursor.getColumnIndexOrThrow("duration")
        val albumId = cursor.getColumnIndexOrThrow("album_id")
        val size = cursor.getColumnIndexOrThrow("_size")
        val modified = cursor.getColumnIndexOrThrow("date_modified")
        val displayName = cursor.getColumnIndexOrThrow("_display_name")
        val track = cursor.getColumnIndexOrThrow("track")
        val year = cursor.getColumnIndexOrThrow("year")
        val path = cursor.getColumnIndexOrThrow("_data")
        val dateAdded = cursor.getColumnIndexOrThrow("date_added")
        val generation = if (modern) cursor.getColumnIndexOrThrow("generation_modified") else -1
        val albumArtist = if (modern) cursor.getColumnIndexOrThrow("album_artist") else null
        val disc = if (modern) cursor.getColumnIndexOrThrow("disc_number") else null
        val genre = if (modern) cursor.getColumnIndex("genre").takeIf { it >= 0 } else null
    }

    private class Embedded(val tags: TrackTags, val picture: ByteArray?, val durationMs: Long?)

    /** Tags and picture stored in the file (ID3, Vorbis comments, MP4), read by Android without decoding audio. */
    private fun readEmbedded(uri: Uri): Embedded? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            fun text(key: Int) = retriever.extractMetadata(key)?.trim().orEmpty()
            Embedded(
                TrackTags(
                    title = text(MediaMetadataRetriever.METADATA_KEY_TITLE),
                    artist = text(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                    album = text(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                    albumArtist = text(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                    genre = LocalTagRules.genre(text(MediaMetadataRetriever.METADATA_KEY_GENRE)),
                    year = LocalTagRules.year(text(MediaMetadataRetriever.METADATA_KEY_YEAR)).takeIf { it > 0 }
                        ?: LocalTagRules.year(text(MediaMetadataRetriever.METADATA_KEY_DATE)),
                    trackNumber = LocalTagRules.number(text(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)),
                    discNumber = LocalTagRules.number(text(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)),
                ),
                retriever.embeddedPicture?.takeIf { it.size <= ArtworkStore.MAX_INPUT },
                text(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull()?.takeIf { it > 0 },
            )
        } catch (_: Exception) {
            null // MediaStore values and the file name remain.
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }

    /** Embedded picture first, then cover.jpg, folder.jpg, front.jpg… in the same folder. */
    private fun resolveCover(fingerprint: String, picture: ByteArray?, audioPath: String): Pair<String, String>? {
        val embedded = try {
            picture?.let { artwork.save("embedded:$fingerprint", it) }
        } catch (_: IOException) {
            null
        }
        if (embedded != null) return embedded to CoverOrigin.EMBEDDED

        return try {
            audioPath.takeIf(String::isNotBlank)?.let(ArtworkStore::folderCover)
                ?.takeIf { it.length() in 1..ArtworkStore.MAX_INPUT.toLong() }
                ?.let { file -> artwork.save("folder:${file.absolutePath}:${file.lastModified()}", file.readBytes()) }
                ?.let { it to CoverOrigin.FOLDER }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private fun validateAudio(uri: Uri) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            require((0 until extractor.trackCount).any { extractor.getTrackFormat(it).getString("mime")?.startsWith("audio/") == true })
        } finally {
            extractor.release()
        }
    }

    private fun quickFingerprint(uri: Uri): String =
        context.contentResolver.openFileDescriptor(uri, "r")?.let { descriptor ->
            val size = descriptor.statSize
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { FileFingerprint.quick(it, size) }
        } ?: throw IOException("Fichier inaccessible")

    /** The file's fingerprint in the same form as [expected]: quick, or full SHA-256 for rows created before. */
    private suspend fun fingerprintLike(expected: String, uri: Uri): String {
        if (FileFingerprint.isQuick(expected)) return quickFingerprint(uri)
        val job = currentCoroutineContext()
        return context.contentResolver.openInputStream(uri)?.use { FileFingerprint.full(it) { job.ensureActive() } }
            ?: throw IOException("Fichier inaccessible")
    }

    internal suspend fun delete(
        externalId: String,
        expectedUri: String,
        expectedPath: String,
        expectedFingerprint: String,
        retry: Boolean,
    ): LocalDeleteResult = withContext(Dispatchers.IO) {
        val uri = ContentUris.withAppendedId(collection, externalId.toLong())
        require(uri.toString() == expectedUri && expectedFingerprint.isNotBlank())
        val resolver = context.contentResolver
        val modern = Build.VERSION.SDK_INT >= 30
        val columns = if (modern) arrayOf("_data", "volume_name") else arrayOf("_data")
        val volume = checkNotNull(resolver.query(uri, columns, "is_music != 0", null, null)).use { cursor ->
            check(cursor.moveToFirst() && cursor.getString(0).orEmpty() == expectedPath)
            if (modern) cursor.getString(1) else null
        }
        check(fingerprintLike(expectedFingerprint, uri) == expectedFingerprint)
        if (Build.VERSION.SDK_INT >= 30) {
            val concreteUri = ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(checkNotNull(volume)), externalId.toLong())
            return@withContext LocalDeleteResult.NeedsConsent(MediaStore.createDeleteRequest(resolver, listOf(concreteUri)).intentSender)
        }
        if (Build.VERSION.SDK_INT < 29 &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) return@withContext LocalDeleteResult.NeedsStoragePermission
        try {
            check(resolver.delete(uri, null, null) == 1)
            LocalDeleteResult.Deleted
        } catch (denied: SecurityException) {
            if (Build.VERSION.SDK_INT == 29 && !retry && denied is RecoverableSecurityException) {
                LocalDeleteResult.NeedsConsent(denied.userAction.actionIntent.intentSender)
            } else {
                throw denied
            }
        }
    }

    override suspend fun resolvePlayback(externalId: String) =
        PlaybackResource(ContentUris.withAppendedId(collection, externalId.toLong()).toString())

    private companion object {
        val ALBUM_ART: Uri = "content://media/external/audio/albumart".toUri()

        /** Durations Android reports for the same file may differ slightly between two indexings. */
        const val DURATION_TOLERANCE_MS = 2_000L
    }
}
