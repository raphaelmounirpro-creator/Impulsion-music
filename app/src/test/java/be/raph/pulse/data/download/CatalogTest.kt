package be.raph.pulse.data.download

import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    @Test fun recognisesCatalogAndMediaLinks() {
        assertEquals(ImportLink.Deezer(CatalogKind.PLAYLIST, "908622995"), parseImportLink("https://www.deezer.com/fr/playlist/908622995"))
        assertEquals(ImportLink.Deezer(CatalogKind.TRACK, "3135556"), parseImportLink("Écoute ça : https://deezer.com/track/3135556?utm=x"))
        assertEquals(ImportLink.Spotify(CatalogKind.ALBUM, "4aawyAB9vmqN3uQ7FjRGTy"), parseImportLink("https://open.spotify.com/intl-fr/album/4aawyAB9vmqN3uQ7FjRGTy?si=abc"))
        assertEquals(ImportLink.Short("https://link.deezer.com/s/30abc"), parseImportLink("https://link.deezer.com/s/30abc"))
        assertEquals(ImportLink.Media("https://youtu.be/dQw4w9WgXcQ"), parseImportLink("https://youtu.be/dQw4w9WgXcQ."))
        assertNull(parseImportLink("pas de lien"))
        // Unencrypted links are not accepted.
        assertNull(parseImportLink("http://youtu.be/dQw4w9WgXcQ"))
    }

    @Test fun prefersMatchingDurationAndOfficialSource() {
        val item = ImportItem("k", "One Dance", "Drake, Wizkid, Kyla", durationMs = 173_000)
        val live = SourceCandidate("live", "Drake - One Dance (Live)", "Fan", 175.0)
        val long = SourceCandidate("long", "Drake - One Dance (Official Video)", "DrakeVEVO", 260.0)
        val topic = SourceCandidate("topic", "One Dance", "Drake - Topic", 174.0)
        assertNull(scoreCandidate(item, long))
        assertEquals("topic", bestCandidate(item, listOf(live, long, topic))?.url)
    }

    @Test fun rejectsUnrelatedTitles() {
        val item = ImportItem("k", "Serrano", "SCH", durationMs = 200_000)
        assertNull(scoreCandidate(item, SourceCandidate("x", "Totally different song", "SCH", 200.0)))
    }

    @Test fun comparesSongsWithoutAccentsOrFeaturing() {
        assertTrue(sameSong("Elle pleut (feat. Nemir)", "Nekfeu", "elle pleut", "Nekfeu, Nemir"))
        assertFalse(sameSong("Elle pleut", "Nekfeu", "Elle pleut", "Nemir"))
    }

    @Test fun buildsSafeFileNames() {
        assertEquals("AC_DC - Back In Black_", fileName(ImportItem("k", "Back In Black?", "AC/DC")))
    }
}
