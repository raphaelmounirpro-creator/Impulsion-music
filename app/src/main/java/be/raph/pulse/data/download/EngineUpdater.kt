package be.raph.pulse.data.download

import android.content.Context
import be.raph.pulse.BuildConfig
import com.yausername.youtubedl_common.SharedPrefsHelper
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** The two assets of a yt-dlp release that a verified update needs. */
internal data class EngineRelease(val tag: String, val name: String, val binaryUrl: String, val sumsUrl: String)

private const val RELEASE_API = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"
private const val DOWNLOAD_PREFIX = "https://github.com/yt-dlp/yt-dlp/releases/download/"
private const val BINARY = "yt-dlp"
private const val SUMS = "SHA2-256SUMS"
private val TAG = Regex("[0-9A-Za-z._-]{1,40}")
private val SHA256 = Regex("[0-9a-f]{64}")

/** Reads the GitHub "latest release" answer; assets must come from the yt-dlp release downloads. */
internal fun parseEngineRelease(json: String): EngineRelease {
    val root = JSONObject(json)
    val tag = root.getString("tag_name").takeIf(TAG::matches) ?: throw EngineException("Version du moteur illisible.")
    val assets = root.getJSONArray("assets").objects().associate { it.optString("name") to it.optString("browser_download_url") }
    fun asset(name: String) = assets[name]?.takeIf { it.startsWith(DOWNLOAD_PREFIX) }
        ?: throw EngineException("Version du moteur incomplète ($name absent) ; mise à jour refusée.")
    return EngineRelease(tag, root.optString("name").ifBlank { tag }, asset(BINARY), asset(SUMS))
}

/** SHA-256 announced for [fileName] in a SHA2-256SUMS listing ("<hex>  <name>" per line), or null. */
internal fun expectedSha256(sums: String, fileName: String): String? = sums.lineSequence()
    .map { it.trim().split(Regex("\\s+"), limit = 2) }
    .firstOrNull { it.size == 2 && it[1].removePrefix("*") == fileName }
    ?.get(0)?.lowercase()?.takeIf(SHA256::matches)

/**
 * Replaces the yt-dlp of youtubedl-android by the latest stable release, only after its SHA-256 matches the
 * SHA2-256SUMS file published with it. Limit: both files come from the same GitHub release, so this detects a
 * damaged or swapped download, not a release published by someone who took over the yt-dlp project.
 */
internal class EngineUpdater(private val context: Context) {
    private val userAgent = "ImpulsionMusic/${BuildConfig.VERSION_NAME}"

    fun update(): String = try {
        install(parseEngineRelease(String(httpsGet(RELEASE_API, userAgent, MAX_JSON, "application/vnd.github+json").body, Charsets.UTF_8)))
    } catch (failure: EngineException) {
        throw failure
    } catch (failure: IOException) {
        throw EngineException("Mise à jour impossible. Vérifiez la connexion.", failure)
    } catch (failure: JSONException) {
        throw EngineException("Réponse illisible du service de mise à jour.", failure)
    }

    private fun install(release: EngineRelease): String {
        if (SharedPrefsHelper.get(context, VERSION_KEY) == release.tag) return "Le moteur est déjà à jour (${release.tag})."
        val sums = String(httpsGet(release.sumsUrl, userAgent, MAX_SUMS).body, Charsets.UTF_8)
        val expected = expectedSha256(sums, BINARY) ?: throw EngineException("Somme de contrôle du moteur introuvable ; mise à jour refusée.")
        // Same folder as youtubedl-android's own updater: YoutubeDL.init keeps a yt-dlp found there.
        val folder = File(context.noBackupFilesDir, "youtubedl-android/yt-dlp").apply { mkdirs() }
        val candidate = File(folder, "$BINARY.new")
        try {
            val actual = download(release.binaryUrl, candidate)
            if (actual != expected) throw EngineException("Le fichier téléchargé ne correspond pas à la somme de contrôle publiée ; mise à jour refusée.")
            Files.move(candidate.toPath(), File(folder, BINARY).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            candidate.delete()
        }
        SharedPrefsHelper.update(context, VERSION_KEY, release.tag)
        SharedPrefsHelper.update(context, VERSION_NAME_KEY, release.name)
        return "Moteur mis à jour : ${release.tag} (somme de contrôle vérifiée)."
    }

    /** Writes [url] into [target] and returns the SHA-256 of what was written. */
    private fun download(url: String, target: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        httpsStream(url, userAgent) { _, input ->
            target.outputStream().use { output -> input.copyBounded(output, MAX_BINARY) { block, size -> digest.update(block, 0, size) } }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        /** Keys of youtubedl-android's preferences, read by YoutubeDL.version(). */
        const val VERSION_KEY = "dlpVersion"
        const val VERSION_NAME_KEY = "dlpVersionName"
        const val MAX_JSON = 1024 * 1024
        const val MAX_SUMS = 64 * 1024
        const val MAX_BINARY = 64L * 1024 * 1024
    }
}
