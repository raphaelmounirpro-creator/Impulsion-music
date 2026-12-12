package be.raph.pulse.feature.library

import be.raph.pulse.core.model.TrackSort
import be.raph.pulse.data.database.Track
import org.junit.Assert.*
import org.junit.Test

class LibraryIndexTest {
    private fun track(
        id: String, title: String = id, album: String = "Album", artist: String = "Artiste", albumArtist: String = "",
        disc: Int = 0, number: Int = 0, available: Boolean = true, added: Long = 0, artwork: String? = "art:$album", year: Int = 0,
        duration: Long = 180_000, fingerprint: String = "hash-$id",
    ) = Track(id, "local", id, "content://$id", title, artist, album, duration, artwork, fingerprint, available, "", number, disc, albumArtist, year, added)

    @Test fun identicalCopiesAreShownOnce() {
        val index = LibraryIndex.build(listOf(
            track("original", title = "Été", added = 10, fingerprint = "same"),
            track("copie", title = "Été", added = 20, fingerprint = "same"),
            track("ancienne", title = "Été", added = 5, fingerprint = "same", available = false),
            track("autre", title = "Été", fingerprint = "different"),
        ))
        assertEquals(listOf("autre", "original"), index.available.map { it.trackId }.sorted())
        assertTrue(index.unavailable.isEmpty())
        assertEquals(mapOf("copie" to "original", "ancienne" to "original"), index.duplicates)
        assertEquals(2, index.albums.single().tracks.size)
        assertEquals(2, index.artists.single().tracks.size)
        assertEquals(listOf("original"), index.recentlyAdded.map { it.trackId })
    }

    @Test fun excludingTheOldestCopyDoesNotHideTheOtherFolder() {
        val a = track("a", added = 10, fingerprint = "same").copy(mediaPath = "/music/hidden/a.mp3")
        val b = track("b", added = 20, fingerprint = "same").copy(mediaPath = "/music/visible/b.mp3")
        val index = LibraryIndex.build(listOf(a,b), setOf("/music/hidden"))
        assertEquals("b", index.available.single().trackId)
        assertEquals("a", index.canonicalIds["b"])
    }

    @Test fun eachSortOrdersTheTracks() {
        val tracks = listOf(
            track("b2", title = "Zèbre", artist = "Bénabar", album = "Bouquet", number = 2, added = 30, duration = 200_000),
            track("a1", title = "École", artist = "Arno", album = "Zinc", number = 1, added = 10, duration = 300_000),
            track("b1", title = "avion", artist = "Bénabar", album = "Bouquet", number = 1, added = 20, duration = 100_000),
        )
        fun order(sort: TrackSort) = LibraryIndex.sort(tracks, sort).map { it.trackId }
        assertEquals(listOf("b1", "a1", "b2"), order(TrackSort.Title))
        assertEquals(listOf("a1", "b1", "b2"), order(TrackSort.Artist))
        assertEquals(listOf("b1", "b2", "a1"), order(TrackSort.Album))
        assertEquals(listOf("b2", "b1", "a1"), order(TrackSort.Recent))
        assertEquals(listOf("b1", "b2", "a1"), order(TrackSort.Duration))
    }

    @Test fun albumSortKeepsSameNamedAlbumsApart() {
        val tracks = listOf(
            track("x2", artist = "X", album = "Best of", artwork = "art:x", number = 2),
            track("y1", artist = "Y", album = "Best of", artwork = "art:y", number = 1),
            track("x1", artist = "X", album = "Best of", artwork = "art:x", number = 1),
        )
        assertEquals(listOf("x1", "x2", "y1"), LibraryIndex.sort(tracks, TrackSort.Album).map { it.trackId })
    }

    @Test fun savedSortFallsBackToTitle() {
        assertEquals(TrackSort.Recent, TrackSort.fromName("Recent"))
        assertEquals(TrackSort.Title, TrackSort.fromName("inconnu"))
        assertEquals(TrackSort.Title, TrackSort.fromName(null))
    }

    @Test fun compilationWithAlbumArtistStaysOneAlbum() {
        val index = LibraryIndex.build(listOf(
            track("a", artist = "Un", album = "Été", albumArtist = "Artistes variés", artwork = "art:1"),
            track("b", artist = "Deux", album = "Été", albumArtist = "Artistes variés", artwork = "art:2"),
        ))
        val album = index.albums.single()
        assertEquals("Artistes variés", album.artist)
        assertEquals(2, album.tracks.size)
    }

    @Test fun albumWithoutAlbumArtistAndSeveralArtistsIsLabelledVarious() {
        val album = LibraryIndex.build(listOf(track("a", artist = "Un"), track("b", artist = "Deux"))).albums.single()
        assertEquals(LibraryIndex.VARIOUS_ARTISTS, album.artist)
    }

    @Test fun doubleAlbumPlaysInDiscAndTrackOrder() {
        val index = LibraryIndex.build(listOf(
            track("d2t1", title = "A", disc = 2, number = 1),
            track("d1t2", title = "B", disc = 1, number = 2),
            track("bonus", title = "C", disc = 1, number = 0),
            track("d1t1", title = "Z", disc = 1, number = 1),
        ))
        assertEquals(listOf("d1t1", "d1t2", "bonus", "d2t1"), index.albums.single().tracks.map { it.trackId })
    }

    @Test fun unavailableTracksAreSeparatedFromCollections() {
        val index = LibraryIndex.build(listOf(track("present"), track("ghost", album = "Perdu", available = false)))
        assertEquals(listOf("present"), index.available.map { it.trackId })
        assertEquals(listOf("ghost"), index.unavailable.map { it.trackId })
        assertEquals(listOf("Album"), index.albums.map { it.title })
        assertTrue(index.artists.single().tracks.all { it.available })
    }

    @Test fun titlesSortWithFrenchAccents() {
        val index = LibraryIndex.build(listOf(track("z", title = "Zèbre"), track("e", title = "École"), track("a", title = "avion")))
        assertEquals(listOf("avion", "École", "Zèbre"), index.available.map { it.title })
    }

    @Test fun recentlyAddedUsesRealDatesOnly() {
        val index = LibraryIndex.build(listOf(track("old", added = 10), track("new", added = 20), track("unknown", added = 0)))
        assertEquals(listOf("new", "old"), index.recentlyAdded.map { it.trackId })
        assertTrue(LibraryIndex.build(listOf(track("unknown"))).recentlyAdded.isEmpty())
    }

    @Test fun albumYearAndLookups() {
        val index = LibraryIndex.build(listOf(track("a", year = 1999), track("b", year = 0)))
        val album = index.albums.single()
        assertEquals(1999, album.year)
        assertSame(album, index.album(album.key))
        assertNull(index.album("missing"))
        assertEquals("Artiste", index.artist("Artiste")?.name)
    }
}
