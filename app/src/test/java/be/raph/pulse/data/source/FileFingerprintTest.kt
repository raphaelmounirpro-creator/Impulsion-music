package be.raph.pulse.data.source

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.IOException

class FileFingerprintTest {
    @get:Rule val folder = TemporaryFolder()

    private fun file(bytes: ByteArray) = folder.newFile().apply { writeBytes(bytes) }
    private fun large() = ByteArray(3 * FileFingerprint.EDGE) { (it % 251).toByte() }

    @Test fun fullHashIsTheStandardSha256() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", FileFingerprint.full(file("abc".toByteArray())))
    }

    @Test fun quickAndLegacyFormatsAreTold() {
        val quick = FileFingerprint.quick(file("abc".toByteArray()))
        assertTrue(FileFingerprint.isQuick(quick))
        assertFalse(FileFingerprint.isLegacy(quick))
        assertTrue(FileFingerprint.isLegacy("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"))
        assertFalse(FileFingerprint.isLegacy(""))
    }

    @Test fun smallFilesAreHashedWhole() {
        val bytes = ByteArray(2 * FileFingerprint.EDGE) { 1 }
        val changed = bytes.copyOf().also { it[FileFingerprint.EDGE] = 2 }
        assertNotEquals(FileFingerprint.quick(file(bytes)), FileFingerprint.quick(file(changed)))
    }

    @Test fun largeFilesAreReadAtBothEndsOnly() {
        val bytes = large()
        val reference = FileFingerprint.quick(file(bytes))
        assertEquals(reference, FileFingerprint.quick(file(bytes.copyOf())))
        assertNotEquals(reference, FileFingerprint.quick(file(bytes.copyOf().also { it[0] = 9 })))
        assertNotEquals(reference, FileFingerprint.quick(file(bytes.copyOf().also { it[it.size - 1] = 9 })))
        assertNotEquals(reference, FileFingerprint.quick(file(bytes.copyOf(bytes.size + 1))))
        // Known limit, covered by the full hash on collisions: a change in the middle alone keeps the quick fingerprint.
        assertEquals(reference, FileFingerprint.quick(file(bytes.copyOf().also { it[it.size / 2] = 9 })))
    }

    @Test fun streamAndFileGiveTheSameFingerprint() {
        val bytes = large()
        assertEquals(FileFingerprint.quick(file(bytes)), FileFingerprint.quick(ByteArrayInputStream(bytes), bytes.size.toLong()))
    }

    @Test(expected = IOException::class) fun streamShorterThanAnnouncedIsRefused() {
        FileFingerprint.quick(ByteArrayInputStream(ByteArray(10)), 3L * FileFingerprint.EDGE)
    }

    @Test(expected = IOException::class) fun unknownSizeIsRefused() {
        FileFingerprint.quick(ByteArrayInputStream(ByteArray(10)), -1)
    }
}
