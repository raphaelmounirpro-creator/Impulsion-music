package be.raph.pulse.data.download

import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    @Test fun deezerPlaylistLinksWorkInSharedTextAndShortLinkRedirects() {
        val playlist = ImportLink.Deezer(CatalogKind.PLAYLIST, "908622995")
        val url = "https://www.deezer.com/fr/playlist/908622995?utm_source=share"
        assertEquals(playlist, parseImportLink("Écoute cette playlist sur Deezer !\n$url"))
        assertEquals(playlist, parseImportLink("https://deezer.com/playlist/908622995"))
        assertEquals(playlist, resolveCatalogTarget(url, ""))
        assertEquals(playlist, resolveCatalogTarget("https://link.deezer.com/s/example", """<link rel="canonical" href="$url">"""))
        assertEquals(ImportLink.Deezer(CatalogKind.TRACK, "908622995"), parseImportLink(url.replace("/playlist/", "/track/")))
    }

    @Test fun playlistSharingKeepsThePlaylistInsteadOfOneTrack() {
        val playlist = ImportLink.Spotify(CatalogKind.PLAYLIST, "0123456789ABCDEFGHIJKL")
        val url = "https://open.spotify.com/intl-fr/playlist/${playlist.id}?si=share"
        assertEquals(playlist, parseImportLink("Voici ma playlist !\n$url"))
        assertEquals(playlist, parseImportLink(url.replace("intl-fr/", "")))
        assertEquals(playlist, resolveCatalogTarget(url, ""))
        assertEquals(playlist, resolveCatalogTarget("https://spotify.link/example", """<link rel="canonical" href="$url">"""))
    }

    @Test fun artistPagesUseTheCatalogInsteadOfDirectAudio() {
        val artist = ImportLink.Spotify(CatalogKind.ARTIST, "0123456789ABCDEFGHIJKL")
        val url = "https://open.spotify.com/intl-fr/artist/${artist.id}"
        assertEquals(artist, parseImportLink(url))
        assertEquals(artist, parseImportLink("Écoute $url?si=share"))
        assertEquals(artist, parseImportLink("https://open.spotify.com/embed/artist/${artist.id}/"))
        assertEquals(artist, resolveCatalogTarget("https://spotify.link/short", """<a href="https://example.org"></a><a href="$url"></a>"""))
        assertEquals(ImportLink.Deezer(CatalogKind.ARTIST, "27"), parseImportLink("https://www.deezer.com/fr/artist/27"))
        assertEquals(ImportLink.UnsupportedCatalog, parseImportLink("https://open.spotify.com/show/abcd"))
        assertEquals(ImportLink.UnsupportedCatalog, parseImportLink("https://open.spotify.com/artist/"))
    }

    @Test fun artistSelectionRetainsTrackCreditsAndNoSpotifyAudioUrl() {
        val client = CatalogClient("test")
        val link = ImportLink.Spotify(CatalogKind.ARTIST, "example")
        val song = """{"uri":"spotify:track:one","title":"Horizon","subtitle":"The North, Invité","duration":180000,"audioPreview":{"url":"https://example.org/preview"}}"""
        val entity = """{"name":"Invité","trackList":[$song,$song,{"title":"Absente"}]}"""
        val html = """<script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":$entity}}}}}</script>"""
        val result = client.parseSpotifyEmbed(link, html)
        assertEquals("Invité", result.name)
        assertEquals(ImportItem("spotify:track:one", "Horizon", "The North, Invité", durationMs = 180000), result.items.single())
        assertNull(result.spotifyPlaylist)
        assertTrue(result.notice!!.contains("populaires"))
        assertThrows(java.io.IOException::class.java) { client.parseSpotifyEmbed(link, html.replace(entity, """{"trackList":[]}""")) }
    }

    @Test fun drmErrorsAreExplainedInFrenchWithoutExposingTheLink() {
        val message = readableError("ERROR: [generic] The requested site is known to use DRM protection. It will NOT be supported.")
        assertTrue(message.startsWith("Ce contenu est protégé par DRM"))
    }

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

    @Test fun rejectsNamesakesAndUnrequestedVersions() {
        val item = ImportItem("k", "Horizon", "The North", durationMs = 180000)
        assertFalse(sameSong("Horizon", "The North", "Horizon", "The South"))
        assertFalse(sameSong("Horizon", "", "Horizon", ""))
        assertEquals(Presence.NONE, presence(item, listOf(LibraryFile("Horizon","The North",240000,"/song")), emptyMap()))
        assertNull(scoreCandidate(item, SourceCandidate("a", "Horizon", "Elsewhere", 180.0)))
        assertNull(scoreCandidate(item, SourceCandidate("b", "Horizon (Live Cover)", "The North", 180.0)))
        assertNull(scoreCandidate(item, SourceCandidate("c", "Horizon", "The North", null)))
        assertNull(scoreCandidate(item, SourceCandidate("e", "Horizon II", "The North", 180.0)))
        assertNull(scoreCandidate(item, SourceCandidate("f", "Horizon (Acoustic)", "The North", 180.0)))
        assertNotNull(scoreCandidate(item, SourceCandidate("g", "The North - Horizon (Official Audio)", "Label", 180.0)))
        val live = SourceCandidate("d", "Horizon (Live)", "The North - Topic", 180.0)
        assertNotNull(scoreCandidate(item.copy(title = "Horizon (Live)"), live))
    }

    @Test fun buildsSafeFileNames() {
        assertEquals("AC_DC - Back In Black_", fileName(ImportItem("k", "Back In Black?", "AC/DC")))
    }
}
