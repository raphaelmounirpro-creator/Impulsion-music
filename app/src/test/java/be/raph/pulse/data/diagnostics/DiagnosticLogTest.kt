package be.raph.pulse.data.diagnostics

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException

class DiagnosticLogTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun entriesKeepTypeAndCodeButNeverMessages() = runBlocking {
        val log = DiagnosticLog(folder.root.resolve("logs/diagnostics.log")) { 0L }
        log.record("Lecture", FileNotFoundException("/storage/emulated/0/Music/Mon titre secret.mp3"), "ERROR_CODE_IO_FILE_NOT_FOUND")
        log.record("Analyse")
        assertEquals(2, log.lineCount())
        val output = ByteArrayOutputStream()
        log.export(output, "En-tête")
        val text = output.toString("UTF-8")
        assertTrue(text.startsWith("En-tête"))
        assertTrue(text.contains("Lecture | code ERROR_CODE_IO_FILE_NOT_FOUND | FileNotFoundException"))
        assertFalse(text.contains("secret"))
        assertFalse(text.contains("/storage"))
    }

    @Test fun logIsBoundedAndCanBeCleared() = runBlocking {
        val log = DiagnosticLog(folder.root.resolve("diagnostics.log")) { 0L }
        repeat(5_000) { log.record("Zone $it") }
        val lines = log.lineCount()
        assertTrue(lines in DiagnosticLog.KEPT_LINES until 5_000)
        assertTrue(folder.root.resolve("diagnostics.log").length() <= DiagnosticLog.MAX_BYTES + 200)
        log.clear()
        assertEquals(0, log.lineCount())
        val output = ByteArrayOutputStream()
        log.export(output, "En-tête")
        assertTrue(output.toString("UTF-8").contains("Aucune erreur"))
    }
}
