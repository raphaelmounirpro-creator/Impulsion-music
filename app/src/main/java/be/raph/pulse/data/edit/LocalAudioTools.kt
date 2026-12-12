package be.raph.pulse.data.edit

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.net.toUri
import be.raph.pulse.data.download.AudioFormat
import be.raph.pulse.data.download.EngineException
import be.raph.pulse.data.download.MediaEngine
import be.raph.pulse.data.download.MusicFolder
import be.raph.pulse.data.source.FileFingerprint
import be.raph.pulse.data.download.copyBounded
import be.raph.pulse.data.source.ArtworkStore
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.abs

/** Values written into the file. Blank title or artist is refused by [AudioEditRules]. */
data class FileTags(val title: String, val artist: String, val album: String)

sealed interface WriteResult {
    /** The file now holds the new content, whose quick fingerprint ([FileFingerprint]) is [fingerprint]. */
    data class Written(val fingerprint: String) : WriteResult
    data class NeedsConsent(val sender: IntentSender) : WriteResult
    data object NeedsStoragePermission : WriteResult
}

/** Pure rules of the local tools, kept apart for unit tests. */
object AudioEditRules {
    const val MAX_BYTES = 256L * 1024 * 1024
    val EDITABLE = setOf("mp3", "flac", "m4a", "opus", "ogg", "wav")
    private val WITH_COVER = setOf("mp3", "m4a", "flac")

    fun canEdit(extension: String) = extension.lowercase() in EDITABLE
    fun acceptsCover(extension: String) = extension.lowercase() in WITH_COVER

    /**
     * FFmpeg arguments that copy the audio unchanged and replace title, artist, album, optionally the ISRC and the
     * cover. With [knownOnly], blank values keep what the file already holds instead of clearing it (downloads).
     * Values are separate arguments: any character, ":" included, is written as is.
     */
    fun tagArguments(input: String, cover: String?, output: String, extension: String, tags: FileTags, isrc: String = "", knownOnly: Boolean = false): List<String> {
        val ext = extension.lowercase()
        val args = mutableListOf("-y", "-i", input)
        if (cover != null) args += listOf("-i", cover)
        args += listOf("-map", "0:a")
        if (cover != null) args += listOf("-map", "1:0") else if (acceptsCover(ext)) args += listOf("-map", "0:v?")
        args += listOf("-c", "copy", "-map_metadata", "0")
        listOf("title" to tags.title, "artist" to tags.artist, "album" to tags.album, "isrc" to isrc).forEach { (key, value) ->
            if (!(value.isBlank() && (knownOnly || key == "isrc"))) args += listOf("-metadata", "$key=${value.trim()}")
        }
        if (cover != null) args += listOf("-disposition:v:0", "attached_pic")
        if (ext == "mp3") args += listOf("-id3v2_version", "3")
        return args + output
    }

    /** FFmpeg arguments that re-encode the first audio stream to [format], keeping tags and (MP3/M4A) the cover. */
    fun convertArguments(input: String, output: String, format: AudioFormat): List<String> {
        val args = mutableListOf("-y", "-i", input, "-map", "0:a:0")
        if (format.embedsCover) args += listOf("-map", "0:v?", "-c:v", "copy", "-disposition:v", "attached_pic")
        args += listOf("-map_metadata", "0")
        args += when (format) {
            AudioFormat.MP3 -> listOf("-c:a", "libmp3lame", "-q:a", "0", "-id3v2_version", "3")
            AudioFormat.M4A -> listOf("-c:a", "aac", "-b:a", "256k")
            AudioFormat.OPUS -> listOf("-c:a", "libopus", "-b:a", "160k")
            AudioFormat.FLAC -> listOf("-c:a", "flac")
        }
        return args + output
    }

    /** A rewrite must keep the length of the audio: ±2 s, as AudioForge checks. */
    fun sameDuration(beforeMs: Long, afterMs: Long) = beforeMs > 0 && afterMs > 0 && abs(beforeMs - afterMs) <= 2_000
}

/**
 * Local file tools taken from AudioForge: tag and cover editing without re-encoding, and conversion to another
 * format published in Music/Impulsion. Uses the FFmpeg already embedded for downloads; nothing leaves the phone.
 */
class LocalAudioTools(private val context: Context, private val engine: MediaEngine) {
    private val work = File(context.cacheDir, "edit")
    /** Originals kept while a file is rewritten, until the new content is fully written. */
    private val guards = File(context.filesDir, "edit-pending")

    /** Copies [source] in the app cache; refuses files above [AudioEditRules.MAX_BYTES]. */
    suspend fun stage(source: Uri, extension: String): File = withContext(Dispatchers.IO) {
        val folder = File(work, UUID.randomUUID().toString()).apply { mkdirs() }
        val copy = File(folder, "original.${extension.lowercase()}")
        try {
            context.contentResolver.openInputStream(source)?.use { input ->
                copy.outputStream().use { out -> input.copyBounded(out, AudioEditRules.MAX_BYTES) }
            } ?: throw EngineException("Fichier inaccessible.")
            copy
        } catch (failure: Exception) {
            folder.deleteRecursively()
            throw failure
        }
    }

    /** Writes [tags] (and [cover], a JPEG or PNG) into a copy of [original]; the audio stream is not re-encoded. */
    suspend fun retag(original: File, tags: FileTags, cover: Uri?, isrc: String = "", knownOnly: Boolean = false): File = withContext(Dispatchers.IO) {
        val ext = original.extension
        val coverFile = cover?.let { uri ->
            File(original.parentFile, "cover").also { file ->
                context.contentResolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { input.copyBounded(it, ArtworkStore.MAX_INPUT.toLong()) }
                }
                    ?: throw EngineException("Image inaccessible.")
            }
        }
        val output = File(original.parentFile, "edited.$ext")
        ffmpeg(AudioEditRules.tagArguments(original.absolutePath, coverFile?.absolutePath, output.absolutePath, ext, tags, isrc, knownOnly))
        if (!AudioEditRules.sameDuration(durationMs(original), durationMs(output))) throw EngineException("Le fichier modifié n’a pas la même durée ; l’original est conservé.")
        output
    }

    /** Converts [original] to [format] and publishes it in Music/Impulsion under [baseName]; returns its visible path. */
    suspend fun convert(original: File, baseName: String, format: AudioFormat): String = withContext(Dispatchers.IO) {
        val name = baseName.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifBlank { "Titre" }.take(120)
        val output = File(original.parentFile, "$name.${format.extension}")
        ffmpeg(AudioEditRules.convertArguments(original.absolutePath, output.absolutePath, format))
        if (!AudioEditRules.sameDuration(durationMs(original), durationMs(output))) throw EngineException("La conversion a produit un fichier incomplet.")
        MusicFolder.publish(context, output)
    }

    /**
     * Replaces the content of [target] by [edited]. Android asks the user once for files Impulsion did not create.
     * The original is first saved in private storage (never cleared by Android): if copying fails it is written back
     * at once, and if the app is killed meanwhile, [recoverInterrupted] writes it back at the next launch.
     */
    suspend fun writeBack(
        target: Uri, mediaPath: String, edited: File, original: File, consentGiven: Boolean,
        trackId: String = "", oldFingerprint: String = "", coverChanged: Boolean = false,
        adopt: suspend (String) -> Unit = {},
    ): WriteResult = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < 29 && context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            return@withContext WriteResult.NeedsStoragePermission
        }
        // Android 11+ grants write access on the URI of the file's own volume: write through that same URI.
        val uri = if (Build.VERSION.SDK_INT >= 30) concrete(target) else target
        val originalHash = FileFingerprint.full(original)
        val editedHash = FileFingerprint.full(edited)
        val quick = FileFingerprint.quick(edited)
        val journal = JSONObject().put("track", trackId).put("old", oldFingerprint).put("new", quick)
            .put("edited", editedHash).put("cover", coverChanged)
        val guard = guard(uri, mediaPath, original, journal)
        var started = false
        try {
            if (!sameLocation(uri, mediaPath) || hash(uri) != originalHash) {
                throw EngineException("Le fichier a changé. Actualisez la bibliothèque avant de réessayer.")
            }
            copyInto(uri, edited) { started = true }
            if (hash(uri) != editedHash) throw IOException("Écriture incomplète")
        } catch (denied: SecurityException) {
            if (started) throw EngineException("Vérification refusée. L’original est conservé en sécurité.", denied)
            guard.deleteRecursively()
            if (consentGiven) throw denied
            return@withContext when {
                Build.VERSION.SDK_INT >= 30 -> WriteResult.NeedsConsent(MediaStore.createWriteRequest(context.contentResolver, listOf(uri)).intentSender)
                Build.VERSION.SDK_INT == 29 && denied is RecoverableSecurityException -> WriteResult.NeedsConsent(denied.userAction.actionIntent.intentSender)
                else -> throw denied
            }
        } catch (failure: IOException) {
            if (!started) {
                guard.deleteRecursively()
                throw failure
            }
            if (runCatching {
                    check(sameLocation(uri, mediaPath) && isPrefix(uri, edited))
                    copyInto(uri, File(guard, GUARD_ORIGINAL))
                    check(hash(uri) == originalHash)
                }.isFailure) throw EngineException("Écriture interrompue. L’original reste en sécurité pour la récupération.", failure)
            guard.deleteRecursively()
            throw EngineException("Écriture interrompue ; le fichier d’origine a été rétabli.", failure)
        }
        adopt(quick)
        guard.deleteRecursively()
        if (mediaPath.isNotBlank()) MediaScannerConnection.scanFile(context, arrayOf(mediaPath), null, null)
        WriteResult.Written(quick)
    }

    /**
     * Writes back the originals of rewrites interrupted by the app being killed. A file that cannot be reached any
     * more gets its original published in Music/Impulsion instead, so it is never lost. Returns how many were saved.
     */
    suspend fun recoverInterrupted(adopt: suspend (String, String, String, Boolean) -> Unit = { _, _, _, _ -> }): Int = withContext(Dispatchers.IO) {
        guards.listFiles().orEmpty().count { guard ->
            val original = File(guard, GUARD_ORIGINAL)
            val target = File(guard, GUARD_TARGET).takeIf(File::exists)?.readLines()
            if (!original.exists() || target.isNullOrEmpty()) {
                guard.deleteRecursively()
                return@count false
            }
            val uri = target[0].toUri()
            val mediaPath = target.getOrElse(1) { "" }
            val saved = runCatching {
                check(sameLocation(uri, mediaPath))
                val journal = File(guard, "edit.json").takeIf { it.exists() }?.let { JSONObject(it.readText()) }
                val actual = hash(uri)
                when {
                    actual == FileFingerprint.full(original) -> Unit
                    journal != null && actual == journal.getString("edited") -> {
                        val id = journal.getString("track")
                        if (id.isNotBlank()) adopt(id, journal.getString("old"), journal.getString("new"), journal.getBoolean("cover"))
                    }
                    storedLength(uri) == 0L -> {
                        copyInto(uri, original)
                        check(hash(uri) == FileFingerprint.full(original))
                    }
                    else -> error("Fichier différent, ne pas l’écraser")
                }
                if (mediaPath.isNotBlank()) MediaScannerConnection.scanFile(context, arrayOf(mediaPath), null, null)
            }.isSuccess || runCatching {
                val name = mediaPath.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Titre" }
                val extension = mediaPath.substringAfterLast('.', "mp3")
                MusicFolder.publish(context, original.copyTo(File(guard, "$name (original).$extension"), overwrite = true))
            }.isSuccess
            if (saved) guard.deleteRecursively()
            saved
        }
    }

    private fun guard(uri: Uri, mediaPath: String, original: File, journal: JSONObject): File =
        File(guards, UUID.randomUUID().toString()).apply {
            mkdirs()
            try {
                original.inputStream().use { input ->
                    File(this, GUARD_ORIGINAL).outputStream().use { out -> input.copyTo(out); out.fd.sync() }
                }
                File(this, "edit.json").writeText(journal.toString())
                File(this, GUARD_TARGET).writeText("$uri\n$mediaPath")
            } catch (failure: Exception) {
                deleteRecursively()
                throw failure
            }
        }

    private fun sameLocation(uri: Uri, path: String): Boolean = path.isEmpty() ||
        context.contentResolver.query(uri, arrayOf("_data"), null, null, null)?.use {
            it.moveToFirst() && it.getString(0) == path
        } == true

    private fun hash(uri: Uri) = context.contentResolver.openInputStream(uri)?.use { FileFingerprint.full(it) }
        ?: throw IOException("Fichier inaccessible")

    private fun isPrefix(uri: Uri, edited: File): Boolean =
        context.contentResolver.openInputStream(uri)?.use { current ->
            edited.inputStream().use { expected ->
                val block = ByteArray(64 * 1024)
                val reference = ByteArray(block.size)
                while (true) {
                    val n = current.read(block)
                    if (n < 0) break
                    if (expected.read(reference, 0, n) != n) return false
                    for (i in 0 until n) if (reference[i] != block[i]) return false
                }
                true
            }
        } ?: false

    /** Size Android reports for the written file, or -1 when it cannot tell. */
    private fun storedLength(uri: Uri): Long =
        runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull() ?: -1

    fun discard(file: File) { file.parentFile?.takeIf { it.parentFile == work }?.deleteRecursively() }

    private fun copyInto(target: Uri, file: File, started: () -> Unit = {}) {
        file.inputStream().use { input ->
            context.contentResolver.openOutputStream(target, "wt")?.use { out -> started(); input.copyTo(out) }
                ?: throw IOException("Écriture impossible")
        }
    }

    /** createWriteRequest needs the URI of the file's own volume, not the generic "external" collection. */
    @androidx.annotation.RequiresApi(30)
    private fun concrete(uri: Uri): Uri {
        val volume = context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.VOLUME_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: return uri
        return ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume), ContentUris.parseId(uri))
    }

    internal fun durationMs(file: File): Long = MediaMetadataRetriever().run {
        try {
            setDataSource(file.absolutePath)
            if (extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != "yes") return@run 0L
            extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        } catch (_: RuntimeException) {
            0
        } finally {
            release()
        }
    }

    /** Runs the FFmpeg of youtubedl-android: binary in the native library folder, libraries extracted by its init. */
    internal suspend fun ffmpeg(arguments: List<String>) = withContext(Dispatchers.IO) {
        engine.ensureReady()
        val packages = File(context.noBackupFilesDir, "youtubedl-android/packages")
        val binary = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        val process = ProcessBuilder(listOf(binary.absolutePath, "-hide_banner", "-nostdin", "-loglevel", "error") + arguments)
            .redirectErrorStream(true)
            .apply { environment()["LD_LIBRARY_PATH"] = "${File(packages, "python/usr/lib")}:${File(packages, "ffmpeg/usr/lib")}" }
            .start()
        val log = process.inputStream.bufferedReader().use { it.readText() }
        if (process.waitFor() != 0) {
            // FFmpeg's output holds file paths: kept out of logcat in published builds.
            throw EngineException("FFmpeg n’a pas pu traiter ce fichier." + log.lines().lastOrNull(String::isNotBlank)?.let { " ($it)" }.orEmpty().take(160))
        }
    }

    private companion object {
        const val GUARD_ORIGINAL = "original"
        const val GUARD_TARGET = "target.txt"
    }
}
