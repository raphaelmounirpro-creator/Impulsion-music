package be.raph.pulse.data.metadata

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** The remote service answered with an error or could not be reached. */
class RemoteServiceException(message: String, val retryable: Boolean) : IOException(message)

/**
 * Free MusicBrainz and Cover Art Archive web services, without account or key. Only text metadata (title, artist,
 * album) is sent; never an audio file. Requests are spaced by at least [MIN_INTERVAL_MS] for the whole app, as the
 * MusicBrainz rules require (one request per second), and carry an identifying User-Agent.
 */
/** A MusicBrainz release and its release group, whose cover serves when the release has none. */
data class RemoteRelease(val releaseId: String, val releaseGroupId: String?)

class MusicBrainzClient(private val userAgent: String, private val open: suspend (URL) -> HttpURLConnection = { throw MetadataNetworkUnavailable() }) {
    private val gate = Mutex()
    private var lastRequestAt = 0L

    suspend fun searchRecordings(query: String, limit: Int = 5): List<RemoteRecording> {
        val url = "https://musicbrainz.org/ws/2/recording?fmt=json&limit=$limit&query=" + URLEncoder.encode(query, "UTF-8")
        val body = get(url, MAX_JSON) ?: return emptyList()
        return MetadataMatching.parseRecordings(String(body, Charsets.UTF_8))
    }

    /** Releases matching an album, for choosing another cover. */
    suspend fun searchReleases(album: String, artist: String?, limit: Int = 12): List<RemoteRelease> {
        val query = buildList {
            add("release:\"${album.replace("\"", "")}\"")
            artist?.let { add("artist:\"${it.replace("\"", "")}\"") }
        }.joinToString(" AND ")
        val body = get("https://musicbrainz.org/ws/2/release?fmt=json&limit=$limit&query=" + URLEncoder.encode(query, "UTF-8"), MAX_JSON) ?: return emptyList()
        val releases = org.json.JSONObject(String(body, Charsets.UTF_8)).optJSONArray("releases") ?: return emptyList()
        return (0 until releases.length()).mapNotNull(releases::optJSONObject).mapNotNull { item ->
            val id = item.optString("id").ifBlank { return@mapNotNull null }
            RemoteRelease(id, item.optJSONObject("release-group")?.optString("id")?.ifBlank { null })
        }
    }

    /** Front cover (500 px) of a release, or of its release group; null when the archive has none. */
    suspend fun frontCover(releaseId: String?, releaseGroupId: String?): ByteArray? {
        releaseId?.let { id -> get("https://coverartarchive.org/release/$id/front-500", MAX_IMAGE)?.let { return it } }
        releaseGroupId?.let { id -> get("https://coverartarchive.org/release-group/$id/front-500", MAX_IMAGE)?.let { return it } }
        return null
    }

    /**
     * Body of a successful answer, null for "not found"; [RemoteServiceException] otherwise. MusicBrainz often
     * answers 503 when busy, so a retryable failure is tried again after a growing pause before giving up.
     */
    private suspend fun get(address: String, maxBytes: Int): ByteArray? = gate.withLock {
        var attempt = 0
        while (true) {
            val wait = lastRequestAt + (MIN_INTERVAL_MS shl attempt) - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            try {
                return@withLock withContext(Dispatchers.IO) { fetch(address, maxBytes, redirects = 0) }
            } catch (failure: RemoteServiceException) {
                if (!failure.retryable || ++attempt >= MAX_ATTEMPTS) throw failure
            } finally {
                lastRequestAt = System.currentTimeMillis()
            }
        }
        @Suppress("UNREACHABLE_CODE")
        null
    }

    private suspend fun fetch(address: String, maxBytes: Int, redirects: Int): ByteArray? {
        val connection = open(URL(address))
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", userAgent)
            connection.setRequestProperty("Accept", "application/json, image/*")
            val code = try { connection.responseCode } catch (failure: IOException) { throw RemoteServiceException("Service injoignable", retryable = true) }
            return when {
                code in 300..399 && redirects < 5 -> {
                    val location = connection.getHeaderField("Location") ?: throw RemoteServiceException("Redirection invalide", false)
                    val next = URL(URL(address), location)
                    if (next.protocol != "https") throw RemoteServiceException("Redirection non sécurisée refusée", false)
                    fetch(next.toString(), maxBytes, redirects + 1)
                }
                code == 404 -> null
                code == 503 || code == 429 || code >= 500 -> throw RemoteServiceException("Service momentanément indisponible ($code)", retryable = true)
                code != 200 -> throw RemoteServiceException("Réponse inattendue ($code)", retryable = false)
                else -> connection.inputStream.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (output.size() + read > maxBytes) throw RemoteServiceException("Réponse trop volumineuse", false)
                        output.write(buffer, 0, read)
                    }
                    output.toByteArray()
                }
            }
        } catch (failure: MetadataNetworkUnavailable) {
            throw failure
        } catch (failure: RemoteServiceException) {
            throw failure
        } catch (failure: IOException) {
            throw RemoteServiceException("Service injoignable", retryable = true)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val MIN_INTERVAL_MS = 1_100L
        const val MAX_ATTEMPTS = 3
        const val MAX_JSON = 2 * 1024 * 1024
        const val MAX_IMAGE = 8 * 1024 * 1024
    }
}
