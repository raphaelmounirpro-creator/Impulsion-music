package be.raph.pulse.data.repository

import be.raph.pulse.core.model.UNKNOWN_ALBUM
import be.raph.pulse.core.model.UNKNOWN_ARTIST
import be.raph.pulse.data.database.Track
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.UUID

internal const val M3U_SOURCE = "local:m3u8"
private const val MAX_FILE_BYTES = 2 * 1024 * 1024
private const val MAX_ENTRIES = 5_000

data class M3uEntry(val path: String, val label: String?, val durationMs: Long) {
    val displayName: String get() = label ?: path.substringAfterLast('/').substringAfterLast('\\').ifBlank { path }

    internal fun asUnavailableTrack(): Track {
        val id = UUID.randomUUID().toString()
        val artist = label?.substringBefore(" - ", "")?.takeIf { it.isNotBlank() } ?: UNKNOWN_ARTIST
        val title = label?.substringAfter(" - ")?.takeIf { it.isNotBlank() } ?: displayName
        return Track(id, M3U_SOURCE, id, "", title.take(2048), artist, UNKNOWN_ALBUM,
            durationMs, null, "m3u8:$id", available = false, mediaPath = path)
    }
}

data class M3uMatch(val entry: M3uEntry, val candidates: List<Track>, val automatic: Track?)

fun readM3u(input: InputStream): List<M3uEntry> {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        require(bytes.size() + count <= MAX_FILE_BYTES) { "Le fichier M3U8 dépasse 2 Mo." }
        bytes.write(buffer, 0, count)
    }
    val content = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString().removePrefix("\uFEFF")
    } catch (_: CharacterCodingException) {
        throw IllegalArgumentException("Le fichier doit être encodé en UTF-8.")
    }
    val entries = mutableListOf<M3uEntry>()
    var label: String? = null
    var durationMs = 0L
    for (raw in content.lineSequence()) {
        val line = raw.trim()
        require(line.length <= 4096 && '\u0000' !in line) { "Une ligne M3U8 est invalide ou trop longue." }
        when {
            line.startsWith("#EXT-X-") -> throw IllegalArgumentException("Ce fichier est un manifeste de streaming HLS.")
            line.startsWith("#EXTINF:") -> {
                val metadata = line.substringAfter(':')
                label = metadata.substringAfter(',', "").take(2000).takeIf(String::isNotBlank)
                durationMs = (metadata.substringBefore(',').toDoubleOrNull() ?: 0.0)
                    .coerceIn(0.0, 86_400.0).times(1000).toLong()
            }
            line.isNotEmpty() && !line.startsWith('#') -> {
                require(entries.size < MAX_ENTRIES) { "La playlist dépasse 5 000 entrées." }
                entries += M3uEntry(line, label, durationMs)
                label = null
                durationMs = 0
            }
        }
    }
    require(entries.isNotEmpty()) { "Le fichier M3U8 ne contient aucun titre." }
    return entries
}

private fun normalizedPath(value: String): String? {
    val path = if (value.startsWith("file:", ignoreCase = true)) {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        if (!uri.authority.isNullOrEmpty()) return null
        uri.path ?: return null
    } else value.replace('\\', '/')
    if (path.contains("://") || path.split('/').any { it == ".." }) return null
    val parts = path.split('/').filter { it.isNotEmpty() && it != "." }
    return if (parts.isEmpty()) null else (if (path.startsWith('/')) "/" else "") + parts.joinToString("/")
}

internal fun matchM3u(entries: List<M3uEntry>, tracks: List<Track>): List<M3uMatch> {
    val present = tracks.filter(Track::available)
    val byId = present.associateBy { it.trackId }
    val duplicates = DuplicateTracks.plan(present)
    val addressed = present.filter { it.mediaPath.isNotBlank() }
    val byPath = addressed.groupBy { normalizedPath(it.mediaPath) }
    val byUri = present.filter { it.contentUri.isNotBlank() }.groupBy { it.contentUri }
    val byName = addressed.groupBy { it.mediaPath.substringAfterLast('/') }
    fun canonical(rows: List<Track>) = rows.map { byId[duplicates[it.trackId]] ?: it }.distinctBy { it.trackId }
    val namedCandidates = byName.mapValues { (_, rows) -> canonical(rows) }
    return entries.map { entry ->
        val path = normalizedPath(entry.path)
        val name = path?.substringAfterLast('/')
        val named = byName[name].orEmpty()
        val relative = path != null && '/' in path && !path.startsWith('/') && ':' !in path
        val exact = byPath[path].orEmpty().ifEmpty {
            if (relative) named.filter { it.mediaPath.endsWith("/$path") } else emptyList()
        }
        val candidates = when {
            exact.isNotEmpty() -> canonical(exact)
            entry.path in byUri -> canonical(byUri.getValue(entry.path))
            else -> namedCandidates[name].orEmpty()
        }
        M3uMatch(entry, candidates, candidates.singleOrNull().takeIf { exact.isNotEmpty() })
    }
}

fun writeM3u(output: OutputStream, tracks: List<Track>) {
    fun clean(value: String) = value.replace('\r', ' ').replace('\n', ' ')
    output.bufferedWriter(Charsets.UTF_8).use { writer ->
        writer.appendLine("#EXTM3U")
        tracks.forEach { track ->
            val path = track.mediaPath.ifBlank { track.contentUri }.ifBlank { track.title }
            val seconds = if (track.durationMs > 0) track.durationMs / 1000 else -1L
            writer.appendLine("#EXTINF:$seconds," + clean(track.artist) + " - " + clean(track.title))
            writer.appendLine(clean(path).let { if (it.startsWith('#')) "./$it" else it })
        }
    }
}
