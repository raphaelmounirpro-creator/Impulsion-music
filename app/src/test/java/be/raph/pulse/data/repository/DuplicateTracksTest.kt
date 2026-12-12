package be.raph.pulse.data.repository

import be.raph.pulse.data.database.Track
import org.junit.Assert.*
import org.junit.Test

class DuplicateTracksTest {
    private fun track(id: String, fingerprint: String, added: Long = 0, available: Boolean = true, title: String = "Titre", externalId: String = id, sha256: String = "") =
        Track(id, "local", externalId, "content://$externalId", title, "Artiste", "Album", 180_000, null, fingerprint, available, "", dateAdded = added, sha256 = sha256)

    @Test fun rowFromBeforeQuickFingerprintsJoinsItsCopyByFullHash() {
        val plan = DuplicateTracks.plan(listOf(
            track("ancien", "sha-full", added = 10, available = false, sha256 = "sha-full"),
            track("present", "q1:quick", added = 90, sha256 = "sha-full"),
        ))
        assertEquals(mapOf("ancien" to "present"), plan)
    }

    @Test fun equalQuickFingerprintsWithDifferentFullHashesAreNotCopies() {
        val tracks = listOf(track("a", "q1:same", added = 10, sha256 = "sha-1"), track("b", "q1:same", added = 20, sha256 = "sha-2"))
        assertTrue(DuplicateTracks.plan(tracks).isEmpty())
        assertTrue(DuplicateTracks.plan(tracks.reversed()).isEmpty())
    }

    @Test fun copyWithoutFullHashJoinsTheMatchingGroupWhateverTheOrder() {
        val tracks = listOf(
            track("a", "q1:same", added = 10, sha256 = "sha-1"),
            track("b", "q1:same", added = 20),
            track("c", "sha-1", added = 30, available = false, sha256 = "sha-1"),
        )
        val expected = mapOf("b" to "a", "c" to "a")
        assertEquals(expected, DuplicateTracks.plan(tracks))
        assertEquals(expected, DuplicateTracks.plan(tracks.reversed()))
    }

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
