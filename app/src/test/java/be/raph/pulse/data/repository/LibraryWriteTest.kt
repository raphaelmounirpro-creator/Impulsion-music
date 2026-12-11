package be.raph.pulse.data.repository

import be.raph.pulse.data.database.Track
import org.junit.Assert.*
import org.junit.Test

class LibraryWriteTest {
    private fun track(id: String, title: String = "Titre $id", available: Boolean = true, number: Int = 0) =
        Track(id, "local", id, "content://$id", title, "Artiste", "Album", 60_000, null, "hash-$id", available, "stamp", number)

    @Test fun unchangedScanWritesNothing() {
        val stored = listOf(track("a"), track("b"))
        assertTrue(planLibraryWrite(stored, stored.map { it.copy() }).isEmpty)
    }

    @Test fun missingTracksAreMarkedUnavailableOnce() {
        val write = planLibraryWrite(listOf(track("a"), track("gone"), track("ghost", available = false)), listOf(track("a")))
        assertEquals(listOf("gone"), write.lost)
        assertTrue(write.upserts.isEmpty())
    }

    @Test fun newOrReturningTracksAreUpserted() {
        val write = planLibraryWrite(listOf(track("back", available = false)), listOf(track("back"), track("new")))
        assertEquals(setOf("back", "new"), write.upserts.map { it.trackId }.toSet())
        assertEquals(listOf("new"), write.searchChanges.map { it.trackId })
    }

    @Test fun onlyTitleArtistOrAlbumChangesRebuildSearch() {
        val stored = listOf(track("a"), track("b"))
        val write = planLibraryWrite(stored, listOf(track("a", number = 4), track("b", title = "Renommé")))
        assertEquals(setOf("a", "b"), write.upserts.map { it.trackId }.toSet())
        assertEquals(listOf("b"), write.searchChanges.map { it.trackId })
    }
}
