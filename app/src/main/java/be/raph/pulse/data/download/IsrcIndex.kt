package be.raph.pulse.data.download

import org.json.JSONObject
import java.io.File

/**
 * ISRC of each title Impulsion downloaded, with the name of the file it produced, stored on the phone only.
 * Lets a later import recognize the same recording even when its catalog title is written differently.
 */
class IsrcIndex(private val file: File) {
    @Synchronized
    fun all(): Map<String, String> = runCatching {
        val json = JSONObject(file.readText())
        json.keys().asSequence().associateWith { json.getString(it) }
    }.getOrDefault(emptyMap())

    @Synchronized
    fun record(isrc: String, fileName: String) {
        val code = isrc.trim().uppercase()
        if (!ISRC.matches(code) || fileName.isBlank()) return
        val updated = JSONObject(all()).put(code, fileName)
        file.parentFile?.mkdirs()
        val temporary = File(file.path + ".tmp")
        temporary.writeText(updated.toString())
        if (!temporary.renameTo(file)) { file.delete(); temporary.renameTo(file) }
    }

    private companion object { val ISRC = Regex("[A-Z]{2}[A-Z0-9]{3}\\d{7}") }
}
