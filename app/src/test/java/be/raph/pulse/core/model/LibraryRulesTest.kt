package be.raph.pulse.core.model

import org.junit.Assert.*
import org.junit.Test

class LibraryRulesTest {
    @Test fun mediaStoreTrackNumberEncodesDisc() {
        assertEquals(TrackPosition(1, 3), TrackNumbering.decode(1003, null))
        assertEquals(TrackPosition(2, 12), TrackNumbering.decode(2012, null))
        assertEquals(TrackPosition(0, 7), TrackNumbering.decode(7, null))
    }

    @Test fun explicitDiscNumberWins() {
        assertEquals(TrackPosition(2, 4), TrackNumbering.decode(4, "2/3"))
        assertEquals(TrackPosition(1, 5), TrackNumbering.decode(1005, "abc"))
        assertEquals(TrackPosition(0, 0), TrackNumbering.decode(-4, ""))
    }

    @Test fun moodsKeepTheirStoredLabels() {
        assertEquals(listOf("Calme", "Énergie", "Concentration", "Entraînement"), Mood.entries.map { it.label })
        assertEquals(Mood.Focus, Mood.fromLabel("Concentration"))
        assertNull(Mood.fromLabel("Inventé"))
    }

    @Test fun frenchPluralUsesSingularForZeroAndOne() {
        assertEquals("0 écoute", countLabel(0, "écoute", "écoutes"))
        assertEquals("1 titre", countLabel(1, "titre", "titres"))
        assertEquals("2 titres", countLabel(2L, "titre", "titres"))
    }

    @Test fun relinkNeedsTitleArtistAndCloseDuration() {
        assertTrue(RelinkRule.matches("École", "Cœur", 180_000, "ecole", "COEUR", 181_500))
        assertFalse(RelinkRule.matches("École", "Cœur", 180_000, "École", "Autre artiste", 180_000))
        assertFalse(RelinkRule.matches("École", "Cœur", 180_000, "École", "Cœur", 182_001))
        assertFalse(RelinkRule.matches("École", "Cœur", 180_000, "Autre titre", "Cœur", 180_000))
    }

    @Test fun relinkRejectsPlaceholdersAndUnknownDurations() {
        assertFalse(RelinkRule.matches(UNKNOWN_TITLE, "Cœur", 180_000, UNKNOWN_TITLE, "Cœur", 180_000))
        assertFalse(RelinkRule.matches("École", UNKNOWN_ARTIST, 180_000, "École", UNKNOWN_ARTIST, 180_000))
        assertFalse(RelinkRule.matches("École", "Cœur", 0, "École", "Cœur", 0))
    }
}
