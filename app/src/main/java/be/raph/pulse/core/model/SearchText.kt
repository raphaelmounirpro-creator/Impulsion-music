package be.raph.pulse.core.model

import java.text.Normalizer
import java.util.Locale

object SearchText {
    fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
        .replace("œ", "oe").replace("æ", "ae").replace("ß", "ss")
    /** Indexed text of a track: title, artist, album, genre and file name (without its folder). */
    fun document(title: String, artist: String, album: String, genre: String = "", fileName: String = "") =
        normalize("$title $artist $album $genre ${fileName.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ')}").trim()
    fun query(value: String): String = Regex("[\\p{L}\\p{N}]+" ).findAll(normalize(value))
        .take(12).joinToString(" ") { "\"${it.value}*\"" }
}
