package be.raph.pulse.data.download

import java.text.Normalizer
import kotlin.math.abs

/** One title to fetch: either a direct media link, or a catalog entry (Spotify/Deezer) resolved by a search. */
data class ImportItem(
    val key: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0,
    /** Direct page understood by yt-dlp; null for catalog entries, which are searched before download. */
    val url: String? = null,
    /** International Standard Recording Code from the catalog, when it gives one (Deezer). */
    val isrc: String = "",
)

/** [spotifyPlaylist] is set when the public embed page stopped at 100 titles and the full list must be read. */
data class ImportSource(val name: String, val items: List<ImportItem>, val notice: String? = null, val spotifyPlaylist: String? = null)

enum class CatalogKind { TRACK, ALBUM, PLAYLIST }

sealed interface ImportLink {
    data class Deezer(val kind: CatalogKind, val id: String) : ImportLink
    data class Spotify(val kind: CatalogKind, val id: String) : ImportLink
    /** Short links (link.deezer.com, spotify.link) that must be followed before they can be read. */
    data class Short(val url: String) : ImportLink
    data class Media(val url: String) : ImportLink
}

private val deezerPattern = Regex("""https?://(?:www\.)?deezer\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?(track|album|playlist)/(\d+)""", RegexOption.IGNORE_CASE)
private val spotifyPattern = Regex("""https?://open\.spotify\.com/(?:intl-[a-z-]+/)?(?:embed/)?(track|album|playlist)/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
private val shortPattern = Regex("""https?://(?:link\.deezer\.com|deezer\.page\.link|spotify\.link|spoti\.fi)/\S+""", RegexOption.IGNORE_CASE)
/** Only HTTPS links are accepted: downloads never travel unencrypted. */
private val urlPattern = Regex("""https://\S+""", RegexOption.IGNORE_CASE)

/** Finds the first link in shared text ("Écoute ça : https://…") and classifies it. */
fun parseImportLink(text: String): ImportLink? {
    val url = urlPattern.find(text)?.value?.trimEnd('.', ',', ')', '»', '"') ?: return null
    deezerPattern.find(url)?.let { return ImportLink.Deezer(kind(it.groupValues[1]), it.groupValues[2]) }
    spotifyPattern.find(url)?.let { return ImportLink.Spotify(kind(it.groupValues[1]), it.groupValues[2]) }
    if (shortPattern.matches(url)) return ImportLink.Short(url)
    return ImportLink.Media(url)
}

private fun kind(value: String) = CatalogKind.valueOf(value.uppercase())

fun normalizeWords(text: String): List<String> =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .replace('œ', 'o').replace('æ', 'a')
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.isNotBlank() }

/** Same title and artist as a library file, ignoring accents, case and punctuation. */
fun sameSong(title: String, artist: String, otherTitle: String, otherArtist: String): Boolean =
    normalizeWords(stripDecorations(title)) == normalizeWords(stripDecorations(otherTitle)) &&
        normalizeWords(artist).firstOrNull() == normalizeWords(otherArtist).firstOrNull()

private fun stripDecorations(title: String) = title.replace(Regex("""\s*[(\[](?:feat|ft|with|avec)\.?[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")

/** One search result proposed by yt-dlp for a catalog entry. */
data class SourceCandidate(val url: String, val title: String, val channel: String, val durationS: Double?)

private val unwanted = listOf("live", "cover", "karaoke", "instrumental", "remix", "nightcore", "sped", "slowed", "reverb", "8d", "reaction", "lyrics video", "tutorial", "extended")

/**
 * Score of a search result (higher is better), or null when it must not be used.
 * Duration, title and artist decide first; official channels (" - Topic", artist's own channel) win ties.
 */
fun scoreCandidate(item: ImportItem, candidate: SourceCandidate): Double? {
    val wanted = item.durationMs / 1000.0
    val delta = candidate.durationS?.let { abs(it - wanted) }
    if (wanted > 0 && delta != null && delta > 20) return null
    val haystack = normalizeWords(candidate.title + " " + candidate.channel).toSet()
    val titleWords = normalizeWords(stripDecorations(item.title))
    if (titleWords.isEmpty()) return null
    val titleHit = titleWords.count { it in haystack }.toDouble() / titleWords.size
    if (titleHit < 0.6) return null
    val artistWords = normalizeWords(item.artist.substringBefore(","))
    val artistHit = if (artistWords.isEmpty()) 1.0 else artistWords.count { it in haystack }.toDouble() / artistWords.size
    val original = normalizeWords(item.title).toSet()
    val candidateWords = normalizeWords(candidate.title).toSet()
    val penalty = unwanted.count { word -> word !in original && normalizeWords(word).all { it in candidateWords } } * 25
    val channel = candidate.channel.lowercase()
    val official = when {
        channel.endsWith(" - topic") -> 15
        artistWords.isNotEmpty() && normalizeWords(candidate.channel).containsAll(artistWords) -> 10
        "official audio" in candidate.title.lowercase() || "audio officiel" in candidate.title.lowercase() -> 6
        else -> 0
    }
    val timing = when {
        wanted <= 0 || delta == null -> 0.0
        else -> 30 - delta * 1.5
    }
    return titleHit * 40 + artistHit * 30 + timing + official - penalty
}

fun bestCandidate(item: ImportItem, candidates: List<SourceCandidate>): SourceCandidate? =
    candidates.mapNotNull { c -> scoreCandidate(item, c)?.let { c to it } }.maxByOrNull { it.second }?.first

/** File name "Artiste - Titre", safe on every Android file system. */
fun fileName(item: ImportItem): String {
    val base = if (item.artist.isBlank()) item.title else "${item.artist} - ${item.title}"
    return base.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trim().trimEnd('.').take(120).ifBlank { "audio" }
}
