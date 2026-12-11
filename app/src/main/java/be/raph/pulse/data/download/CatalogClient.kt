package be.raph.pulse.data.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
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
            is ImportLink.Media -> null
        }
    }

    private suspend fun resolveShort(url: String): ImportLink? {
        val (finalUrl, body) = get(url)
        return listOf(finalUrl, body).firstNotNullOfOrNull { text ->
            parseImportLink(text)?.takeIf { it is ImportLink.Deezer || it is ImportLink.Spotify }
        }
    }

    private suspend fun deezer(link: ImportLink.Deezer): ImportSource {
        val base = "https://api.deezer.com"
        return when (link.kind) {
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
        val partial = tracks.size >= 100 && link.kind == CatalogKind.PLAYLIST
        val notice = if (tracks.size >= 100 && !partial) "La page publique Spotify ne montre que les 100 premiers titres." else null
        return ImportSource(name, tracks, notice, spotifyPlaylist = if (partial) "https://open.spotify.com/playlist/${link.id}" else null)
    }

    private suspend fun json(url: String) = JSONObject(get(url).second)

    /** Returns the final URL (after redirects) and the body. */
    private suspend fun get(url: String): Pair<String, String> {
        coroutineContext.ensureActive()
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", userAgent)
            connection.setRequestProperty("Accept-Language", "fr,en;q=0.8")
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("Réponse $code de ${connection.url.host}")
            return connection.url.toString() to connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private companion object { const val DEEZER_LIMIT = 2000 }
}

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
