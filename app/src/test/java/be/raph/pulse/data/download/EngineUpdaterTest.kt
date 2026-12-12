package be.raph.pulse.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.file.Files

class EngineUpdaterTest {
    private val base = "https://github.com/yt-dlp/yt-dlp/releases/download/2026.11.30"
    private fun release(binaryUrl: String = "$base/yt-dlp", sumsUrl: String = "$base/SHA2-256SUMS", tag: String = "2026.11.30") = """
        {"tag_name":"$tag","name":"yt-dlp $tag","assets":[
          {"name":"yt-dlp.exe","browser_download_url":"$base/yt-dlp.exe"},
          {"name":"yt-dlp","browser_download_url":"$binaryUrl"},
          {"name":"SHA2-256SUMS","browser_download_url":"$sumsUrl"}]}
    """.trimIndent()

    @Test
    fun releaseKeepsOnlyTheBinaryAndItsChecksumFile() {
        assertEquals(EngineRelease("2026.11.30", "yt-dlp 2026.11.30", "$base/yt-dlp", "$base/SHA2-256SUMS"), parseEngineRelease(release()))
    }

    @Test
    fun assetsOutsideTheYtDlpReleasesAreRefused() {
        assertThrows(EngineException::class.java) { parseEngineRelease(release(binaryUrl = "https://evil.example/yt-dlp")) }
        assertThrows(EngineException::class.java) { parseEngineRelease(release(sumsUrl = "http://github.com/yt-dlp/yt-dlp/releases/download/x/SHA2-256SUMS")) }
        assertThrows(EngineException::class.java) { parseEngineRelease(release(tag = "../../etc")) }
    }

    @Test
    fun checksumIsReadForTheExactFileName() {
        val hash = "a".repeat(64)
        val sums = "${"b".repeat(64)}  yt-dlp.exe\n${hash.uppercase()}  yt-dlp\n${"c".repeat(64)}  yt-dlp_linux\n"
        assertEquals(hash, expectedSha256(sums, "yt-dlp"))
        assertEquals(hash, expectedSha256("$hash *yt-dlp", "yt-dlp"))
        assertNull(expectedSha256("${"b".repeat(64)}  yt-dlp.exe", "yt-dlp"))
        assertNull(expectedSha256("not-a-hash  yt-dlp", "yt-dlp"))
    }

    @Test
    fun boundedReadRefusesOversizedAnswers() {
        assertEquals(10, ByteArrayInputStream(ByteArray(10)).readBounded(10).size)
        assertThrows(IOException::class.java) { ByteArrayInputStream(ByteArray(11)).readBounded(10) }
    }

    @Test
    fun plainHttpIsRefusedBeforeAnyConnection() {
        assertThrows(IllegalArgumentException::class.java) { httpsGet("http://example.com", "test", 10) }
    }

    @Test
    fun atomicWriteReplacesTheWholeFileAndLeavesNoTemporary() {
        val folder = Files.createTempDirectory("atomic").toFile()
        val file = java.io.File(folder, "queue.json")
        file.writeTextAtomically("first")
        file.writeTextAtomically("second")
        assertEquals("second", file.readText())
        assertTrue(folder.list()!!.contentEquals(arrayOf("queue.json")))
        folder.deleteRecursively()
    }
}
