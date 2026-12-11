package be.raph.pulse.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalTagRulesTest {
    @Test fun infersArtistFromEmbeddedTitleWhenItIsMissing() {
        val tags = LocalTagRules.merge(
            TrackTags(title = "Artiste — Morceau – Version live"),
            TrackTags(artist = "<unknown>"),
            "audio-123.mp3",
        )
        assertEquals("Artiste", tags.artist)
        assertEquals("Morceau – Version live", tags.title)
    }

    @Test fun preservesAnExplicitArtistAndTitle() {
        val embedded = TrackTags(title = "Titre - Partie II", artist = "Artiste confirmé")
        assertEquals(embedded, LocalTagRules.merge(embedded, TrackTags(), "Autre - Piste.mp3"))
    }

    @Test fun stillUsesTheFileNameWhenMediaStoreOnlyCopiesIt() {
        val tags = LocalTagRules.merge(TrackTags(), TrackTags(title = "01 - Artiste - Morceau"), "01 - Artiste - Morceau.mp3")
        assertEquals(TrackTags(title = "Morceau", artist = "Artiste", trackNumber = 1), tags)
    }
}
