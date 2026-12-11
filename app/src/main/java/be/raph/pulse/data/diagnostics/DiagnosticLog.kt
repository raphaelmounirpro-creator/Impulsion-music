package be.raph.pulse.data.diagnostics

import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local technical log kept in the app's private storage. Each line holds a time, an area, an optional
 * error code and the error type only: never titles, file names, paths, URIs or exception messages.
 * Nothing leaves the device unless the user exports the file.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DiagnosticLog(private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val writer = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + writer)

    fun record(area: String, error: Throwable? = null, code: String? = null) {
        val line = buildString {
            append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date(clock())))
            append(" | ").append(area)
            code?.let { append(" | code ").append(it) }
            error?.let { append(" | ").append(it.javaClass.simpleName.ifBlank { "Erreur" }) }
        }
        scope.launch { append(line) }
    }

    suspend fun lineCount(): Int = withContext(writer) { safely { if (file.exists()) file.readLines().size else 0 } ?: 0 }

    suspend fun export(output: OutputStream, header: String) = withContext(writer) {
        val body = if (file.exists()) file.readText() else ""
        output.write("$header\n\n${body.ifBlank { "Aucune erreur enregistrée.\n" }}".toByteArray(Charsets.UTF_8))
        output.flush()
    }

    suspend fun clear() = withContext(writer) { safely { file.delete() } }

    private fun append(line: String) {
        safely {
            file.parentFile?.mkdirs()
            file.appendText(line + "\n")
            if (file.length() > MAX_BYTES) file.writeText(file.readLines().takeLast(KEPT_LINES).joinToString("\n", postfix = "\n"))
        }
    }

    /** Diagnostics must never break the app. */
    private fun <T> safely(block: () -> T): T? = try { block() } catch (_: IOException) { null } catch (_: SecurityException) { null }

    companion object {
        const val MAX_BYTES = 64 * 1024
        const val KEPT_LINES = 300
    }
}
