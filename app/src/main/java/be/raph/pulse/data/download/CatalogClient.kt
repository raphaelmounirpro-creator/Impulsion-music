package be.raph.pulse.data.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.coroutineContext

/**
 * Reads public Deezer and Spotify catalogs without an account: the Deezer public API and the public Spotify
 * embed page. Only titles, artists, albums and durations are kept; audio comes from the source chosen later.
 */
class CatalogClient(private val userAgent: String) {

    suspend fun read(link: ImportLink): ImportSource? = withContext(Dispatchers.IO) {
        when (link) {
            is ImportLink.Deezer -> deezer(link)
            is ImportLink.Spotify -> spotify(link)
            is ImportLink.Short -> resolveShort(link.url)?.let { read(it) }
            ImportLink.UnsupportedCatalog -> throw IOException("Collez le lien Spotify ou Deezer d’un artiste, d’un titre, d’un album ou d’une playlist.")
            is ImportLink.Media -> null
        }
    }

    private suspend fun resolveShort(url: String): ImportLink? {
        val (finalUrl, body) = get(url)
        return resolveCatalogTarget(finalUrl, body)
    }

    private suspend fun deezer(link: ImportLink.Deezer): ImportSource {
        val base = "https://api.deezer.com"
        return when (link.kind) {
            CatalogKind.ARTIST -> {
                val artist = json("$base/artist/${link.id}")
                val top = json("$base/artist/${link.id}/top?limit=10")
                val tracks = top.optJSONArray("data")?.objects().orEmpty().map { deezerTrack(it) }
                artistSelection("Deezer", artist.optString("name"), tracks)
            }
            CatalogKind.TRACK -> {
                val track = json("$base/track/${link.id}")
                ImportSource(track.optString("title"), listOf(deezerTrack(track)))
            }
            CatalogKind.ALBUM -> {
                val album = json("$base/album/${link.id}")
                val tracks = deezerPages("$base/album/${link.id}/tracks").map { deezerTrack(it, album.optString("title")) }
                ImportSource(album.optString("title"), tracks)
            }
            CatalogKind.PLAYLIST -> {
                val playlist = json("$base/playlist/${link.id}")
                val tracks = deezerPages("$base/playlist/${link.id}/tracks").map { deezerTrack(it) }
                ImportSource(playlist.optString("title"), tracks, if (tracks.size >= DEEZER_LIMIT) "Liste limitée aux $DEEZER_LIMIT premiers titres." else null)
            }
        }
    }

    private suspend fun deezerPages(first: String): List<JSONObject> {
        val all = mutableListOf<JSONObject>()
        var next: String? = "$first?limit=100&index=0"
        while (next != null && all.size < DEEZER_LIMIT) {
            coroutineContext.ensureActive()
            val page = json(next)
            page.optJSONArray("data")?.objects()?.let(all::addAll)
            next = page.optString("next").takeIf { it.startsWith("https://") }
        }
        return all.take(DEEZER_LIMIT)
    }

    private fun deezerTrack(track: JSONObject, albumTitle: String? = null): ImportItem {
        if (track.has("error")) throw IOException("Deezer : ${track.optJSONObject("error")?.optString("message")}")
        return ImportItem(
            key = "deezer:${track.optLong("id")}",
            title = track.optString("title"),
            artist = track.optJSONObject("artist")?.optString("name").orEmpty(),
            album = albumTitle ?: track.optJSONObject("album")?.optString("title").orEmpty(),
            durationMs = track.optLong("duration") * 1000,
            isrc = track.optString("isrc").uppercase(),
        )
    }

    private suspend fun spotify(link: ImportLink.Spotify): ImportSource {
        val type = link.kind.name.lowercase()
        val (_, html) = get("https://open.spotify.com/embed/$type/${link.id}")
        return parseSpotifyEmbed(link, html)
    }

    internal fun parseSpotifyEmbed(link: ImportLink.Spotify, html: String): ImportSource {
        val data = Regex("""<script id="__NEXT_DATA__" type="application/json">(.+?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.get(1) ?: throw IOException("Page Spotify illisible")
        val entity = JSONObject(data).optJSONObject("props")?.optJSONObject("pageProps")?.optJSONObject("state")
            ?.optJSONObject("data")?.optJSONObject("entity") ?: throw IOException("Contenu Spotify indisponible")
        val name = entity.optString("name").ifBlank { entity.optString("title") }
        if (link.kind == CatalogKind.TRACK) {
            val artists = entity.optJSONArray("artists")?.objects()?.joinToString(", ") { it.optString("name") }.orEmpty()
            return ImportSource(name, listOf(ImportItem("spotify:${link.id}", name, artists, durationMs = entity.optLong("duration"))))
        }
        val tracks = entity.optJSONArray("trackList")?.objects().orEmpty().mapIndexed { index, track ->
            ImportItem(
                key = track.optString("uri").ifBlank { "spotify:${link.id}:$index" },
                title = track.optString("title"),
                artist = track.optString("subtitle").replace(' ', ' '),
                album = if (link.kind == CatalogKind.ALBUM) name else "",
                durationMs = track.optLong("duration"),
            )
        }
        if (link.kind == CatalogKind.ARTIST) return artistSelection("Spotify", name, tracks)
        val partial = tracks.size >= 100 && link.kind == CatalogKind.PLAYLIST
        val notice = if (tracks.size >= 100 && !partial) "La page publique Spotify ne montre que les 100 premiers titres." else null
        return ImportSource(name, tracks, notice, spotifyPlaylist = if (partial) "https://open.spotify.com/playlist/${link.id}" else null)
    }

    private fun artistSelection(service: String, name: String, tracks: List<ImportItem>): ImportSource {
        val songs = tracks.filter { it.title.isNotBlank() && it.artist.isNotBlank() && it.durationMs > 0 }.distinctBy { it.key }
        if (songs.isEmpty()) throw IOException("Aucun titre public disponible pour cet artiste sur $service. Essayez le lien d’un album ou d’un titre.")
        return ImportSource(name, songs, "Titres populaires proposés par $service. Pour les autres titres, collez le lien d’un album ou d’une playlist.")
    }

    private suspend fun json(url: String) = JSONObject(get(url).second)

    /** Returns the final URL (after redirects) and the body, which may not exceed [MAX_BODY]. */
    private suspend fun get(url: String): Pair<String, String> {
        coroutineContext.ensureActive()
        val answer = httpsGet(url, userAgent, MAX_BODY)
        return answer.finalUrl to String(answer.body, Charsets.UTF_8)
    }

    private companion object {
        const val DEEZER_LIMIT = 2000
        /** A Spotify embed page weighs a few hundred kilobytes; Deezer pages much less. */
        const val MAX_BODY = 8 * 1024 * 1024
    }
}

/** Shared pages can contain unrelated links before the catalog link. */
internal fun resolveCatalogTarget(finalUrl: String, body: String): ImportLink? {
    fun catalog(text: String) = parseImportLink(text)?.takeIf { it is ImportLink.Deezer || it is ImportLink.Spotify }
    catalog(finalUrl)?.let { return it }
    return Regex("""https://(?:open\.spotify\.com|(?:www\.)?deezer\.com)/[^\s"'<>]+""", RegexOption.IGNORE_CASE)
        .findAll(body.replace("\\/", "/")).firstNotNullOfOrNull { catalog(it.value) }
}

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
