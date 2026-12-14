package be.raph.pulse.feature.library

import be.raph.pulse.core.model.TrackSort
import be.raph.pulse.data.database.Track
import be.raph.pulse.data.database.isExcludedBy
import be.raph.pulse.data.repository.DuplicateTracks
import be.raph.pulse.data.repository.MusicRepository
import kotlinx.coroutines.flow.first
import java.text.Collator
import java.util.Locale

data class AlbumGroup(val key: String, val title: String, val artist: String, val year: Int, val tracks: List<Track>) {
    val cover: Track get() = tracks.first()
}

data class ArtistGroup(val name: String, val tracks: List<Track>)

/** Library views derived once per database change, off the main thread, instead of on every recomposition. */
data class LibraryIndex(
    val available: List<Track> = emptyList(),
    val unavailable: List<Track> = emptyList(),
    val albums: List<AlbumGroup> = emptyList(),
    val artists: List<ArtistGroup> = emptyList(),
    val recentlyAdded: List<Track> = emptyList(),
    /** Hidden identical copies → the copy shown in their place. */
    val duplicates: Map<String, String> = emptyMap(),
    val canonicalIds: Map<String, String> = emptyMap(),
) {
    fun album(key: String?) = albums.firstOrNull { it.key == key }
    fun artist(name: String?) = artists.firstOrNull { it.name == name }

    suspend fun search(repository: MusicRepository, query: String): List<Track> {
        if (query.isBlank()) return available
        val ids = repository.search(query).first().mapTo(hashSetOf()) { it.trackId }
        return available.filter { it.trackId in ids }
    }

    companion object {
        const val VARIOUS_ARTISTS = "Artistes variés"

        /** Disc, then numbered tracks in order, then unnumbered tracks by title. */
        val albumOrder: Comparator<Track> = compareBy<Track>({ it.discNumber }, { it.trackNumber == 0 }, { it.trackNumber }, { it.title.lowercase(Locale.ROOT) })

        /** An album artist keeps a compilation together; otherwise the MediaStore album (via its artwork URI) is used. */
        fun albumKey(track: Track) = "${track.sourceId}:${track.albumArtist.ifBlank { track.artworkUri ?: track.artist }}:${track.album}"

        private fun collator() = Collator.getInstance(Locale.FRENCH).apply { strength = Collator.PRIMARY }

        fun build(tracks: List<Track>, excluded: Set<String> = emptySet()): LibraryIndex {
            val collator = collator()
            val eligible = tracks.filterNot { it.isExcludedBy(excluded) }
            val duplicates = DuplicateTracks.plan(eligible)
            val shown = eligible.filterNot { it.trackId in duplicates }
            val canonical = if (excluded.isEmpty()) duplicates else DuplicateTracks.plan(tracks)
            val available = shown.filter { it.available }.sortedWith { a, b -> collator.compare(a.title, b.title) }
            val albums = available.groupBy(::albumKey).map { (key, values) ->
                val sorted = values.sortedWith(albumOrder)
                val artists = sorted.map { it.artist }.distinct()
                AlbumGroup(
                    key = key,
                    title = sorted.first().album,
                    artist = sorted.first().albumArtist.ifBlank { artists.singleOrNull() ?: VARIOUS_ARTISTS },
                    year = sorted.maxOf { it.year },
                    tracks = sorted,
                )
            }.sortedWith { a, b -> collator.compare(a.title, b.title).takeIf { it != 0 } ?: collator.compare(a.artist, b.artist) }
            val artists = available.groupBy { it.artist }.map { (name, values) ->
                ArtistGroup(name, values.sortedWith { a, b -> collator.compare(a.album, b.album).takeIf { it != 0 } ?: albumOrder.compare(a, b) })
            }.sortedWith { a, b -> collator.compare(a.name, b.name) }
            val recentlyAdded = available.filter { it.dateAdded > 0 }.sortedByDescending { it.dateAdded }.take(20)
            return LibraryIndex(available, shown.filter { !it.available }, albums, artists, recentlyAdded, duplicates, canonical)
        }

        /** [tracks] in the chosen order; ties fall back to the title. Albums stay together, in disc and track order. */
        fun sort(tracks: List<Track>, sort: TrackSort): List<Track> {
            val collator = collator()
            val byTitle = Comparator<Track> { a, b -> collator.compare(a.title, b.title) }
            val byAlbum = Comparator<Track> { a, b -> collator.compare(a.album, b.album) }.thenBy(::albumKey).then(albumOrder)
            val order = when (sort) {
                TrackSort.Title -> byTitle
                TrackSort.Artist -> Comparator<Track> { a, b -> collator.compare(a.artist, b.artist) }.then(byAlbum)
                TrackSort.Album -> byAlbum
                TrackSort.Recent -> compareByDescending<Track> { it.dateAdded }.then(byTitle)
                TrackSort.Duration -> compareBy<Track> { it.durationMs }.then(byTitle)
            }
            return tracks.sortedWith(order)
        }
    }
}
