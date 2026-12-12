package be.raph.pulse.data.repository

import be.raph.pulse.data.database.Track
import be.raph.pulse.feature.library.LibraryIndex
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class M3uPlaylistTest {
    private fun track(id: String, path: String) = Track(
        id, "local", id, "content://test/$id", "Été", "Cœur", "Album", 123_000, null, "hash-$id", mediaPath = path,
    )

    @Test fun importRequiresConfirmationForBareNamesAndAmbiguousRelativePaths() {
        val first = track("1", "/phone/Music/Été.wav")
        val second = track("2", "/sd/Music/Été.wav")
        val entries = readM3u(("\uFEFF#EXTM3U\r\n#EXTINF:123,Cœur - Été\r\n" +
            "file:///phone/Music/%C3%89t%C3%A9.wav\nMusic/Été.wav\nÉté.wav\nTitre-absent.wav\n").byteInputStream())
        val matches = matchM3u(entries, listOf(first, second))
        assertEquals(first, matches[0].automatic)
        assertEquals("Cœur - Été", matches[0].entry.displayName)
        assertEquals(123_000L, matches[0].entry.durationMs)
        assertEquals(listOf(first, second), matches[1].candidates)
        assertNull(matches[1].automatic)
        assertNull(matches[2].automatic)
        assertTrue(matches[3].candidates.isEmpty())
    }

    @Test fun exportPreservesOrderUtf8AndMissingPaths() {
        val present = track("1", "/phone/Music/Été.wav")
        val absent = M3uEntry("Autre/absent.wav", "Cœur - Absent", 0).asUnavailableTrack()
        val output = ByteArrayOutputStream()
        writeM3u(output, listOf(present, absent))
        val entries = readM3u(output.toByteArray().inputStream())
        assertEquals(listOf(present.mediaPath, absent.mediaPath), entries.map { it.path })
        assertEquals("Cœur - Été", entries.first().label)
        assertFalse(absent.available)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsHlsManifests() {
        readM3u("#EXTM3U\n#EXT-X-TARGETDURATION:10\nsegment.ts".byteInputStream())
    }

    @Test fun folderFilterKeepsCanonicalDuplicateAndMatchesWholeSegments() {
        val original = track("1", "/phone/Music/Live/2026/Été.wav")
        val copy = track("2", "/phone/Music/Live Archives/Été.wav").copy(fingerprint = original.fingerprint)
        val other = track("3", "/phone/Music/Live Archives/Autre.wav")
        val index = LibraryIndex.build(listOf(original, copy, other), setOf("/phone/Music/Live"))
        assertEquals(setOf(copy, other), index.available.toSet())
        assertTrue(index.duplicates.isEmpty())
        assertEquals(original.trackId, index.canonicalIds[copy.trackId])
    }
}
