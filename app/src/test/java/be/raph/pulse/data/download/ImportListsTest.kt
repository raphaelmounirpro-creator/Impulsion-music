package be.raph.pulse.data.download

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImportListsTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun linkListKeepsHttpsLinksInOrderOnce() {
        val text = "\uFEFF#EXTM3U\n#EXTINF:120,Titre\nhttps://www.deezer.com/track/1\n/sdcard/Music/a.mp3\n" +
            "http://insecure.example/x\nhttps://youtu.be/abc commentaire\nhttps://www.deezer.com/track/1\nhttps://cdn.example/live.m3u8?x=1\n"
        assertEquals(listOf("https://www.deezer.com/track/1", "https://youtu.be/abc"), parseLinkList(text))
    }

    @Test fun estimateUsesDurationAndFormat() {
        val items = listOf(ImportItem("a", "A", "X", durationMs = 60_000), ImportItem("b", "B", "Y"))
        assertEquals((60_000L + 240_000L) * 245 / 8, estimateBytes(items, AudioFormat.MP3))
        assertTrue(estimateBytes(items, AudioFormat.FLAC) > estimateBytes(items, AudioFormat.OPUS))
    }

    @Test fun isrcRecognizesARenamedDownloadOfSameLength() {
        val item = ImportItem("deezer:1", "Song (Remastered 2011)", "Band", durationMs = 200_000, isrc = "gbaye0000001")
        val library = listOf(LibraryFile("Autre nom", "Autre", 201_500, "/storage/emulated/0/Music/Impulsion/Band - Song.mp3", "q1:recording"))
        val index = mapOf("GBAYE0000001" to "q1:recording")
        assertEquals(Presence.NONE, presence(item, library, mapOf("GBAYE0000001" to "Band - Song.mp3")))
        assertEquals(Presence.NONE, presence(item, library + library, index))
        assertEquals(Presence.SAME_ISRC, presence(item, library, index))
        assertEquals(Presence.NONE, presence(item, library.map { it.copy(durationMs = 210_000) }, index))
        assertEquals(Presence.NONE, presence(item, emptyList(), index))
    }

    @Test fun titleAndArtistStillMatchWithoutIsrc() {
        val item = ImportItem("k", "Été", "Artiste feat. X")
        assertEquals(Presence.NONE, presence(item, listOf(LibraryFile("ete", "Artiste", 0, "/a.mp3")), emptyMap()))
        assertEquals(Presence.SAME_SONG, presence(item.copy(durationMs = 180000), listOf(LibraryFile("ete", "Artiste", 180000, "/a.mp3")), emptyMap()))
    }

    @Test fun isrcIndexKeepsValidCodesOnly() {
        val index = IsrcIndex(folder.root.resolve("isrc.json"))
        index.record("fr-abc-00-00001", "x.mp3")
        index.record("FRABC0000001", "a.mp3")
        index.record("frabc0000002", "b.mp3")
        assertEquals(mapOf("FRABC0000001" to "a.mp3", "FRABC0000002" to "b.mp3"), index.all())
    }

    @Test fun spotifySnapshotRowsBecomeItems() {
        val json = """{"count":3,"rows":[{"position":1,"path":"/track/0123456789abcdefABCDEF","title":"Un","artists":"A, B","seconds":185},{"position":2},{"position":0,"path":"/track/x"}]}"""
        val (count, rows) = parseSpotifySnapshot(json)!!
        assertEquals(3, count)
        assertEquals(2, rows.size)
        assertEquals(ImportItem("spotify:track:0123456789abcdefABCDEF", "Un", "A, B", durationMs = 185_000), rows[0].item)
        assertNull(rows[1].item)
        assertNull(parseSpotifySnapshot("null"))
    }
}
