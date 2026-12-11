package be.raph.pulse.data.download

import kotlin.math.abs

/** Most links read from one TXT/M3U file, as AudioForge. */
const val LIST_LIMIT = 2000

/**
 * Links of a TXT report (one link per line) or of a UTF-8 M3U/M3U8 playlist. Comments, local paths and HLS
 * manifests are ignored; duplicates are kept once, in order.
 */
fun parseLinkList(text: String): List<String> = text.removePrefix("\uFEFF").lineSequence()
    .map(String::trim)
    .filter { it.startsWith("https://", ignoreCase = true) }
    .map { it.substringBefore(' ').trimEnd('.', ',', ')', '»', '"') }
    .filterNot { it.substringBefore('?').endsWith(".m3u8", true) || it.substringBefore('?').endsWith(".m3u", true) }
    .distinct()
    .take(LIST_LIMIT)
    .toList()

/** Average bitrate of a file produced in [format], in kbit/s, for a size estimate only. */
fun estimatedKbps(format: AudioFormat) = when (format) {
    AudioFormat.MP3 -> 245
    AudioFormat.M4A -> 160
    AudioFormat.OPUS -> 130
    AudioFormat.FLAC -> 900
}

/** Estimated size of the output files; titles of unknown length count as 4 minutes. */
fun estimateBytes(items: List<ImportItem>, format: AudioFormat): Long =
    items.sumOf { (if (it.durationMs > 0) it.durationMs else 240_000L) * estimatedKbps(format) / 8 }

/** A library file seen by the importer: its name, length and descriptive tags. */
data class LibraryFile(val title: String, val artist: String, val durationMs: Long, val path: String)

enum class Presence { NONE, SAME_SONG, SAME_ISRC }

/**
 * Whether [item] is already on the phone. An ISRC recorded for a file Impulsion downloaded wins when that file is
 * still present and lasts as long (±2 s); otherwise title and artist must match.
 */
fun presence(item: ImportItem, library: List<LibraryFile>, isrcFiles: Map<String, String>): Presence {
    val known = item.isrc.takeIf(String::isNotBlank)?.let { isrcFiles[it.uppercase()] }
    if (known != null && library.any { file ->
            file.path.substringAfterLast('/') == known && (item.durationMs <= 0 || file.durationMs <= 0 || abs(file.durationMs - item.durationMs) <= 2_000)
        }) return Presence.SAME_ISRC
    return if (library.any { sameSong(item.title, item.artist, it.title, it.artist) }) Presence.SAME_SONG else Presence.NONE
}
