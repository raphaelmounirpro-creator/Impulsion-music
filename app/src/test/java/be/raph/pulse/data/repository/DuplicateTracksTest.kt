package be.raph.pulse.data.repository

import be.raph.pulse.data.database.Track
import org.junit.Assert.*
import org.junit.Test

class DuplicateTracksTest {
    private fun track(id: String, fingerprint: String, added: Long = 0, available: Boolean = true, title: String = "Titre", externalId: String = id) =
        Track(id, "local", externalId, "content://$externalId", title, "Artiste", "Album", 180_000, null, fingerprint, available, "", dateAdded = added)

    @Test fun identicalCopiesKeepTheOldestFile() {
        val plan = DuplicateTracks.plan(listOf(track("copie", "same", added = 90), track("original", "same", added = 50), track("seul", "other")))
        assertEquals(mapOf("copie" to "original"), plan)
    }

    @Test fun keptCopyDoesNotDependOnScanOrder() {
        val tracks = listOf(track("a", "same", added = 10, externalId = "7"), track("b", "same", added = 10, externalId = "12"), track("c", "same", added = 0, externalId = "3"))
        val expected = mapOf("b" to "a", "c" to "a")
        assertEquals(expected, DuplicateTracks.plan(tracks))
        assertEquals(expected, DuplicateTracks.plan(tracks.reversed()))
    }

    @Test fun sameTitleArtistAndDurationIsNotADuplicate() {
        assertTrue(DuplicateTracks.plan(listOf(track("mp3", "bytes-1"), track("flac", "bytes-2"))).isEmpty())
    }

    @Test fun identicalUnavailableRowJoinsThePresentCopy() {
        val plan = DuplicateTracks.plan(listOf(track("efface", "same", added = 10, available = false), track("present", "same", added = 90)))
        assertEquals(mapOf("efface" to "present"), plan)
    }

    @Test fun withoutAPresentCopyUnavailableRowsAreKept() {
        assertTrue(DuplicateTracks.plan(listOf(track("a", "same", available = false), track("b", "same", available = false))).isEmpty())
    }

    @Test fun missingFingerprintsAreNeverGrouped() {
        assertTrue(DuplicateTracks.plan(listOf(track("a", ""), track("b", ""))).isEmpty())
    }
}
