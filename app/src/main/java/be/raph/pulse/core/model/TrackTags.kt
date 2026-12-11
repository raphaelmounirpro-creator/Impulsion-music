package be.raph.pulse.core.model

/** Descriptive metadata of one file. Blank or 0 means "unknown". */
data class TrackTags(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val genre: String = "",
    val year: Int = 0,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
) {
    /** Each blank field of this value is filled from [fallback]. */
    fun orElse(fallback: TrackTags) = TrackTags(
        title.ifBlank { fallback.title },
        artist.ifBlank { fallback.artist },
        album.ifBlank { fallback.album },
        albumArtist.ifBlank { fallback.albumArtist },
        genre.ifBlank { fallback.genre },
        year.takeIf { it > 0 } ?: fallback.year,
        trackNumber.takeIf { it > 0 } ?: fallback.trackNumber,
        discNumber.takeIf { it > 0 } ?: fallback.discNumber,
    )
}

/**
 * Builds the tags of a file from, in order of trust: the tags read in the file itself (ID3, Vorbis comments,
 * MP4 atoms), the MediaStore index, then the file name. MediaStore writes the file name as title when a file has
 * no tag, so such a title is treated as unknown and the file name is parsed instead.
 */
object LocalTagRules {
    fun merge(fromFile: TrackTags, fromMediaStore: TrackTags, fileName: String): TrackTags {
        val baseName = fileName.substringBeforeLast('.').trim()
        val store = fromMediaStore.copy(
            title = fromMediaStore.title.takeUnless { it.isPlaceholder() || it.equals(baseName, ignoreCase = true) || it.equals(fileName, ignoreCase = true) }.orEmpty(),
            artist = fromMediaStore.artist.takeUnless { it.isPlaceholder() }.orEmpty(),
            album = fromMediaStore.album.takeUnless { it.isPlaceholder() }.orEmpty(),
            albumArtist = fromMediaStore.albumArtist.takeUnless { it.isPlaceholder() }.orEmpty(),
            genre = fromMediaStore.genre.takeUnless { it.isPlaceholder() }.orEmpty(),
        )
        val preferred = fromFile.clean().orElse(store)
        val fromName = fromFileName(baseName)
        if (preferred.artist.isNotBlank()) return preferred.orElse(fromName)

        val fromTitle = fromFileName(preferred.title)
        if (fromTitle.artist.isBlank()) return preferred.orElse(fromName)
        return preferred.copy(title = fromTitle.title, artist = fromTitle.artist)
            .orElse(fromTitle).orElse(fromName)
    }

    /** "01 - Artiste - Titre", "Artiste - Titre", "03. Titre" or "Titre". The track number is kept. */
    fun fromFileName(baseName: String): TrackTags {
        val number = LEADING_NUMBER.find(baseName)
        val rest = (if (number != null) baseName.substring(number.range.last + 1) else baseName).replace('_', ' ').trim()
        val parts = rest.split(ARTIST_SEPARATOR, limit = 2).map(String::trim)
        val track = number?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..999 } ?: 0
        return when {
            parts.size == 2 && parts.all(String::isNotBlank) -> TrackTags(title = parts[1], artist = parts[0], trackNumber = track)
            parts.size == 1 -> TrackTags(title = parts.single(), trackNumber = track)
            else -> TrackTags(title = baseName, trackNumber = track)
        }
    }

    /** Year from "2001", "2001-05-12" or "20010512". */
    fun year(text: String?): Int = text?.trim()?.take(4)?.toIntOrNull()?.takeIf { it in 1000..9999 } ?: 0

    /** Track or disc number from "3" or "3/12". */
    fun number(text: String?): Int = text?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it in 1..999 } ?: 0

    /** Old ID3v1 genres are stored as "(17)" or "17". Only the most common indices are named; others stay unknown. */
    fun genre(text: String?): String {
        val value = text?.trim().orEmpty()
        val index = Regex("^\\((\\d+)\\)$|^(\\d+)$").find(value)?.groupValues?.drop(1)?.firstOrNull(String::isNotEmpty)?.toIntOrNull()
        return if (index != null) ID3_GENRES.getOrElse(index) { "" } else value
    }

    private fun TrackTags.clean() = copy(
        title = title.trim().takeUnless { it.isPlaceholder() }.orEmpty(),
        artist = artist.trim().takeUnless { it.isPlaceholder() }.orEmpty(),
        album = album.trim().takeUnless { it.isPlaceholder() }.orEmpty(),
        albumArtist = albumArtist.trim().takeUnless { it.isPlaceholder() }.orEmpty(),
        genre = genre.trim().takeUnless { it.isPlaceholder() }.orEmpty(),
    )

    private fun String.isPlaceholder() = isBlank() || this == "<unknown>" || this == UNKNOWN_TITLE || this == UNKNOWN_ARTIST || this == UNKNOWN_ALBUM

    private val LEADING_NUMBER = Regex("^(\\d{1,3})\\s*(?:[-._)]\\s*|\\s+)")
    private val ARTIST_SEPARATOR = Regex("\\s+[-–—]\\s+")

    private val ID3_GENRES = listOf(
        "Blues", "Classic Rock", "Country", "Dance", "Disco", "Funk", "Grunge", "Hip-Hop", "Jazz", "Metal",
        "New Age", "Oldies", "Other", "Pop", "R&B", "Rap", "Reggae", "Rock", "Techno", "Industrial",
        "Alternative", "Ska", "Death Metal", "Pranks", "Soundtrack", "Euro-Techno", "Ambient", "Trip-Hop", "Vocal", "Jazz+Funk",
        "Fusion", "Trance", "Classical", "Instrumental", "Acid", "House", "Game", "Sound Clip", "Gospel", "Noise",
    )
}
