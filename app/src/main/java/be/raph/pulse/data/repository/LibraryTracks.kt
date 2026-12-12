package be.raph.pulse.data.repository

import be.raph.pulse.core.model.SearchText
import be.raph.pulse.core.model.SourceTrack
import be.raph.pulse.core.model.TAGS_VERSION
import be.raph.pulse.data.database.MetadataOverride
import be.raph.pulse.data.database.Track

/**
 * The library row for a scanned file: the file's tags (or, when the file was not read again, the stored ones),
 * then the user's corrections and validated online values on top. The identity [trackId] never changes here.
 */
internal fun libraryTrack(trackId: String, sourceId: String, found: SourceTrack, stored: Track?, override: MetadataOverride?): Track {
    val scanned = Track(
        trackId = trackId, sourceId = sourceId, externalId = found.externalId, contentUri = found.contentUri,
        title = found.title, artist = found.artist, album = found.album, durationMs = found.durationMs, artworkUri = found.artworkUri,
        fingerprint = found.fingerprint, scanStamp = found.scanStamp, trackNumber = found.trackNumber, discNumber = found.discNumber,
        albumArtist = found.albumArtist, year = found.year, dateAdded = found.dateAddedSeconds, mediaPath = found.mediaPath,
        genre = found.genre, coverPath = found.coverPath, coverOrigin = found.coverOrigin, tagsVersion = TAGS_VERSION,
        // A known full hash is kept while the fingerprint shows the content did not change.
        sha256 = found.sha256.ifEmpty { stored?.takeIf { it.fingerprint == found.fingerprint }?.sha256.orEmpty() },
    )
    val kept = stored?.takeIf { !found.tagsFresh }
    val described = if (kept == null) scanned else scanned.copy(
        title = kept.title, artist = kept.artist, album = kept.album, albumArtist = kept.albumArtist, genre = kept.genre,
        year = kept.year, trackNumber = kept.trackNumber, discNumber = kept.discNumber,
        coverPath = kept.coverPath, coverOrigin = kept.coverOrigin, tagsVersion = kept.tagsVersion,
    )
    return described.withOverride(override)
}

internal fun Track.withOverride(override: MetadataOverride?): Track = if (override == null) this else copy(
    title = override.title ?: title,
    artist = override.artist ?: artist,
    album = override.album ?: album,
    albumArtist = override.albumArtist ?: albumArtist,
    genre = override.genre ?: genre,
    year = override.year ?: year,
    coverPath = override.coverPath ?: coverPath,
    coverOrigin = if (override.coverPath != null) override.coverOrigin.orEmpty() else coverOrigin,
)

internal fun Track.searchDocument() = SearchText.document(title, artist, album, genre, mediaPath)
