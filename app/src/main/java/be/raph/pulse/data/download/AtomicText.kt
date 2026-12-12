package be.raph.pulse.data.download

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Replaces the content of this file in one step: the text goes to a temporary file first, which then takes its place.
 * If the app is killed meanwhile, the file keeps its previous content instead of being cut in the middle.
 */
internal fun File.writeTextAtomically(text: String) {
    parentFile?.mkdirs()
    val temporary = File(path + ".tmp")
    temporary.writeText(text)
    Files.move(temporary.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
}
