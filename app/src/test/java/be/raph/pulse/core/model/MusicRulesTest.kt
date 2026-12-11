package be.raph.pulse.core.model

import org.junit.Assert.*
import org.junit.Test

class MusicRulesTest {
    private fun track(id: String = "7", hash: String = "hash") = SourceTrack(id, "content://audio/$id", "Titre", "Artiste", "Album", 120_000, null, hash)
    @Test fun movedFileKeepsIdentity() {
        assertEquals("stable", TrackIdentity.match(track("99"), listOf(IdentityCandidate("stable", "7", "hash")), emptySet()))
    }
    @Test fun reusedExternalIdCannotInheritIdentity() {
        assertNull(TrackIdentity.match(track(hash = "replacement"), listOf(IdentityCandidate("old", "7", "hash")), emptySet()))
    }
    @Test fun ambiguousDuplicatesAreNotMerged() {
        assertNull(TrackIdentity.match(track("99"), listOf(IdentityCandidate("a", "1", "hash"), IdentityCandidate("b", "2", "hash")), emptySet()))
    }
    @Test fun existingDuplicateKeepsItsOwnIdentity() {
        assertEquals("b", TrackIdentity.match(track("2"), listOf(IdentityCandidate("a", "1", "hash"), IdentityCandidate("b", "2", "hash")), emptySet()))
    }
    @Test fun identityCannotBeClaimedTwice() {
        assertNull(TrackIdentity.match(track(), listOf(IdentityCandidate("a", "7", "hash")), setOf("a")))
    }
    @Test fun fullTrackCountsAfterThirtyActualSeconds() {
        val counter = ListeningCounter(180_000)
        counter.add(29_999); assertFalse(counter.counted)
        counter.add(1); assertTrue(counter.counted)
        counter.add(100_000); assertTrue(counter.counted)
    }
    @Test fun shortTrackCountsAfterHalfItsDuration() {
        val counter = ListeningCounter(20_000)
        counter.add(9_999); assertFalse(counter.counted)
        counter.add(1); assertTrue(counter.counted)
    }
    @Test fun negativeElapsedTimeIsIgnored() {
        val counter = ListeningCounter(180_000)
        counter.add(-50); assertEquals(0L, counter.listenedMs)
    }
    @Test fun unknownDurationRequiresThirtySeconds() {
        val counter = ListeningCounter(0)
        counter.add(1000); assertFalse(counter.counted)
        counter.add(29000); assertTrue(counter.counted)
    }
}
