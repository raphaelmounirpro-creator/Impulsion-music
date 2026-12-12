package be.raph.pulse.data.download

import android.content.Context
import be.raph.pulse.BuildConfig
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException

enum class AudioFormat(val label: String, val extension: String, val embedsCover: Boolean) {
    MP3("MP3", "mp3", true),
    M4A("M4A (AAC)", "m4a", true),
    OPUS("Opus", "opus", false),
    FLAC("FLAC", "flac", false),
}


class EngineException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** yt-dlp and FFmpeg embedded in the APK (youtubedl-android). One instance for the whole application. */
class MediaEngine(private val context: Context) {
    private val initLock = Mutex()
    @Volatile private var ready = false

    /** True once yt-dlp and FFmpeg were unpacked and started in this process. */
    internal val started get() = ready

    suspend fun ensureReady() = initLock.withLock { initLocked() }

    /** Must be called with [initLock] held. */
    private suspend fun initLocked() {
        if (ready) return
        withContext(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(context)
                FFmpeg.getInstance().init(context)
            } catch (failure: YoutubeDLException) {
                throw EngineException("Le moteur de téléchargement n’a pas pu démarrer.", failure)
            }
        }
        ready = true
    }

    /**
     * Version recorded by the last verified update, or "intégré" for the copy shipped in the APK. Read from the
     * preferences only: showing it does not start the engine (unpacking Python and FFmpeg), which waits for a real use.
     */
    suspend fun version(): String = withContext(Dispatchers.IO) {
        runCatching { YoutubeDL.getInstance().version(context) }.getOrNull() ?: "intégré"
    }

    /**
     * Downloads the latest stable yt-dlp, only when the user asks: sites change often and an old extractor stops
     * working. The file is installed only if its SHA-256 matches the release's SHA2-256SUMS (see [EngineUpdater]).
     */
    suspend fun update(): String = initLock.withLock {
        initLocked()
        withContext(Dispatchers.IO) { EngineUpdater(context).update() }
    }

    /** Lists a page: one item for a video or track, every entry for a playlist or channel. */
    suspend fun analyze(url: String): ImportSource = withContext(Dispatchers.IO) {
        val root = dumpJson(YoutubeDLRequest(url).apply {
            addOption("--flat-playlist")
            addOption("--playlist-end", 2000)
        })
        val entries = root.optJSONArray("entries")?.objects()
        if (entries == null) ImportSource(root.optString("title"), listOf(mediaItem(root, url)))
        else ImportSource(root.optString("title"), entries.mapNotNull { entry ->
            val link = entry.optString("webpage_url").ifBlank { entry.optString("url") }
            if (!link.startsWith("https://")) null else mediaItem(entry, link)
        })
    }

    private fun mediaItem(info: JSONObject, url: String) = ImportItem(
        key = url,
        title = info.optString("track").ifBlank { info.optString("title") },
        artist = info.optString("artist").ifBlank { info.optString("uploader").ifBlank { info.optString("channel") } }.removeSuffix(" - Topic"),
        album = info.optString("album"),
        durationMs = (info.optDouble("duration", 0.0) * 1000).toLong(),
        url = url,
    )

    /** Search results for a catalog entry, best first. [processId] lets [cancel] stop the search. */
    suspend fun findSources(item: ImportItem, processId: String): List<SourceCandidate> = withContext(Dispatchers.IO) {
        val query = "${item.artist.substringBefore(",")} ${item.title}".trim()
        val root = dumpJson(YoutubeDLRequest("ytsearch12:$query").apply { addOption("--flat-playlist") }, processId)
        val candidates = root.optJSONArray("entries")?.objects().orEmpty().mapNotNull { entry ->
            val id = entry.optString("id").ifBlank { return@mapNotNull null }
            SourceCandidate(
                url = "https://www.youtube.com/watch?v=$id",
                title = entry.optString("title"),
                channel = entry.optString("channel").ifBlank { entry.optString("uploader") },
                durationS = entry.optDouble("duration").takeUnless { it.isNaN() },
            )
        }
        candidates.mapNotNull { c -> scoreCandidate(item, c)?.let { c to it } }.sortedByDescending { it.second }.map { it.first }
    }

    /**
     * Downloads the best audio stream of [url] into [folder], converted to [format], with the page's tags and
     * (MP3/M4A) a square cover. Catalog values are written afterwards by FFmpeg (see DownloadQueue).
     */
    suspend fun download(url: String, item: ImportItem, format: AudioFormat, folder: File, processId: String, progress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            ensureReady()
            folder.mkdirs()
            val request = YoutubeDLRequest(url).apply {
                addOption("--no-playlist")
                addOption("-f", "bestaudio/best")
                addOption("-x")
                addOption("--audio-format", format.extension)
                addOption("--audio-quality", "0")
                addOption("--embed-metadata")
                addOption("--no-mtime")
                addOption("--retries", 3)
                if (format.embedsCover) {
                    addOption("--embed-thumbnail")
                    addOption("--convert-thumbnails", "jpg")
                    // Centered square cover instead of a 16:9 video frame.
                    addOption("--ppa", "ThumbnailsConvertor+FFmpeg_o:-c:v mjpeg -vf crop=\"'if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'\"")
                }
                addOption("-o", File(folder, "${fileName(item)}.%(ext)s").absolutePath)
            }
            try {
                YoutubeDL.getInstance().execute(request, processId) { percent, _, _ -> progress((percent / 100f).coerceIn(0f, 1f)) }
            } catch (failure: YoutubeDLException) {
                throw EngineException(readableError(failure.message), failure)
            }
            folder.listFiles()?.firstOrNull { it.extension.equals(format.extension, true) }
                ?: throw EngineException("Le fichier ${format.label} n’a pas été produit.")
        }

    fun cancel(processId: String) { YoutubeDL.getInstance().destroyProcessById(processId) }

    private suspend fun dumpJson(request: YoutubeDLRequest, processId: String? = null): JSONObject {
        ensureReady()
        // No silent update: new code is downloaded only through update(), when the user asks.
        request.addOption("-J")
        request.addOption("--no-warnings")
        return try {
            JSONObject(YoutubeDL.getInstance().execute(request, processId).out)
        } catch (failure: YoutubeDLException) {
            throw EngineException(readableError(failure.message), failure)
        } catch (failure: org.json.JSONException) {
            throw EngineException("Réponse illisible du moteur.", failure)
        }
    }
}

internal fun readableError(raw: String?): String {
    // Raw output may hold links and paths: kept out of logcat in published builds.
    if (BuildConfig.DEBUG) android.util.Log.w("MediaEngine", raw.orEmpty().takeLast(1500))
    val line = raw.orEmpty().lines().lastOrNull { it.startsWith("ERROR:") }?.removePrefix("ERROR:")?.trim()
    return when {
        line == null -> "Le téléchargement a échoué."
        "Unsupported URL" in line -> "Ce lien n’est pas pris en charge."
        "Private video" in line || "Sign in" in line -> "Contenu privé ou réservé à un compte connecté."
        "not available" in line || "unavailable" in line -> "Contenu indisponible dans votre pays ou supprimé."
        Regex("""HTTP Error (\d{3})""").find(line) != null -> "Le site a refusé la demande (HTTP ${Regex("""HTTP Error (\d{3})""").find(line)!!.groupValues[1]}). Mettez à jour le moteur ou réessayez plus tard."
        "timed out" in line || "resolve" in line || "unreachable" in line || "urlopen error" in line -> "Connexion impossible. Vérifiez Internet et réessayez."
        else -> line.replace(Regex("""^\[[^]]+]\s*"""), "").take(200)
    }
}
